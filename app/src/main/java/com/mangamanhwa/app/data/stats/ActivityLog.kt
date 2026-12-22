package com.mangamanhwa.app.data.stats

import androidx.room.withTransaction
import com.mangamanhwa.app.data.download.DownloadState
import com.mangamanhwa.app.data.local.AppDatabase
import com.mangamanhwa.app.data.local.ChapterReadEntity
import java.time.ZoneId

/** Un tramo de lectura real en el lector: de [start] a [end] (ms), de la obra [workId] (null = no se sabe cuál). */
data class ReadingSpan(val workId: String?, val start: Long, val end: Long)

/**
 * M7 §9: apunta la actividad de lectura con su origen, sin inventar nada. Solo el lector crea actividad (capítulos y
 * tiempo); lo marcado a mano, por MyAnimeList o por una copia se apunta como tal y no cuenta como leído ese día.
 */
class ActivityLog(private val db: AppDatabase, private val zone: () -> ZoneId = { ZoneId.systemDefault() }) {
    private val dao get() = db.activityDao()

    /** Suma los tramos al total de cada día (como siempre) y, desde M7, a cada obra; cada tramo se reparte entre los días que cruza. */
    suspend fun addSpans(spans: List<ReadingSpan>) {
        if (spans.isEmpty()) return
        val z = zone()
        val total = HashMap<Long, Long>()
        val byWork = HashMap<Pair<Long, String>, Long>()
        spans.forEach { s ->
            splitByDay(s.start, s.end, z).forEach { (day, ms) ->
                total.merge(day, ms, Long::plus)
                s.workId?.let { byWork.merge(day to it, ms, Long::plus) }
            }
        }
        db.withTransaction {
            total.forEach { (day, ms) ->
                db.statsDao().ensureDay(day)
                db.statsDao().addToDay(day, ms)
            }
            byWork.forEach { (key, ms) ->
                dao.ensureWorkDay(key.first, key.second)
                dao.addToWorkDay(key.first, key.second, ms)
            }
        }
    }

    private suspend fun fromDownload(chapterId: String): Boolean =
        db.downloadDao().get(chapterId)?.downloadState == DownloadState.DONE

    /** Ya se terminó en el lector un capítulo con ese número de esa obra (en esta u otra fuente). */
    private suspend fun readBefore(workId: String, chapterId: String, number: Double?): Boolean {
        if (db.statsDao().getRead(chapterId) != null) return true
        number ?: return false
        return db.statsDao().readNumbersFor(workId).any { it?.toDoubleOrNull() == number }
    }

    /**
     * Un capítulo terminado en el lector: la primera vez en esta fuente, o uno que ya constaba leído al abrirlo y se ha
     * leído hasta el final sin saltos (una vez por apertura). Si ese capítulo (mismo número, esta u otra fuente) ya se
     * había terminado en el lector, es una relectura; si solo constaba a mano, por MyAnimeList o por una copia, es su
     * primera lectura real.
     */
    suspend fun finished(chapterId: String, number: Double?, workId: String, sourceId: String?, at: Long) {
        val offline = fromDownload(chapterId)
        if (readBefore(workId, chapterId, number)) {
            dao.insertEvents(listOf(ActivityEventEntity(ActivityKind.REREAD.name, workId, chapterId, at, offline)))
        } else {
            db.statsDao().upsertRead(ChapterReadEntity(chapterId, workId, at, sourceId = sourceId, offline = offline))
        }
    }

    /** Capítulos que acaban de constar como leídos sin leerlos en el lector ([kind]: a mano, MyAnimeList o copia). */
    suspend fun marked(chapters: List<Pair<String, String>>, kind: ActivityKind, at: Long) {
        if (chapters.isEmpty()) return
        dao.insertEvents(chapters.map { (chapterId, workId) -> ActivityEventEntity(kind.name, workId, chapterId, at) })
    }

    /**
     * Cambiaste el estado de [workIds]: a «Completado» se apunta la obra como terminada hoy; a otro estado, se quita lo
     * apuntado hoy (corregir un error no deja una obra terminada de más). Solo cambios tuyos, nunca importaciones.
     */
    suspend fun statusChanged(workIds: Collection<String>, completed: Boolean, at: Long) {
        if (workIds.isEmpty()) return
        val since = dayOf(at, zone()).atStartOfDay(zone()).toInstant().toEpochMilli()
        if (completed) {
            // Una sola consulta para todas: ya apuntadas como terminadas hoy.
            val already = dao.workDoneSince(since).toSet()
            dao.insertEvents((workIds - already).map { ActivityEventEntity(ActivityKind.WORK_DONE.name, it, "", at) })
        } else {
            workIds.chunked(500).forEach { dao.undoWorkDone(it, since) }
        }
    }

    /**
     * «Borrar todos tus datos de la obra»: sus orígenes, relecturas y tiempo por obra. El total de cada día baja en lo
     * que se apuntó de esta obra (desde M7; lo anterior no se puede separar y no se toca).
     */
    suspend fun erase(workId: String) = db.withTransaction {
        val days = db.statsDao().getAllReadingTime().associate { it.day to it.millis }
        // Lo de las otras obras ese día se queda siempre (tras fundir copias, el total puede no ser la suma exacta).
        val others = HashMap<Long, Long>()
        dao.allWorkTime().filter { it.mangaId != workId }.forEach { others.merge(it.day, it.millis, Long::plus) }
        dao.workTime(workId).forEach { t ->
            val left = maxOf((days[t.day] ?: 0) - t.millis, others[t.day] ?: 0, 0)
            db.statsDao().upsertDay(com.mangamanhwa.app.data.local.ReadingTimeEntity(t.day, left))
        }
        dao.deleteWorkTime(workId)
        dao.deleteEventsFor(workId)
    }
}
