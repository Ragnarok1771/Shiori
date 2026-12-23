package com.mangamanhwa.app.data.notices

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.mangamanhwa.app.appContainer
import com.mangamanhwa.app.data.MangaRepository
import com.mangamanhwa.app.data.stats.GoalState
import com.mangamanhwa.app.data.update.PublicationNotifier
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * M8.1 §1.11: «Probar notificaciones» (Ajustes › Calendario y avisos). Crea avisos claramente marcados como prueba, con
 * una obra y un capítulo que ya estás leyendo (el último de tu historial; no se cambia nada de ellos), y los muestra en
 * Android con los mismos canales y acciones que los reales. No consulta servicios, no envía nada a MyAnimeList, no apunta
 * capítulos nuevos (así que no hay descargas automáticas, ni cambios de programación, ni estadísticas), no pide permisos y
 * se borran con un botón. Respeta lo que tengas configurado: si algo impediría un aviso real, lo explica y no lo muestra.
 */
object NoticeTest {
    const val PREFIX = "TEST|"
    private const val NOTE = "Aviso de prueba"

    enum class What { SINGLE, GROUPED, TWO_CHAPTERS, GOAL }

    fun isTest(n: NoticeEntity) = n.id.startsWith(PREFIX)

    /** Lo que impediría el aviso de [kind] ahora (null = saldría). */
    fun blocked(
        context: Context, prefs: NoticePrefs, kind: NoticeKind, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault(),
        work: PublicationNotifier.WorkInfo? = null,
    ): String? {
        if (!PublicationNotifier.permitted(context)) return "Android no deja avisar a Shiori (el permiso de notificaciones está desactivado). Puedes activarlo en los ajustes de Android de la app; Shiori no los cambia."
        // La misma regla que los avisos reales: la excepción de la obra (silenciada, solo capítulos, todos) y luego los tipos.
        NoticePolicy.blockedReason(kind, prefs, work?.mode, work?.mutedUntil, now)?.let { reason ->
            return if (kind !in prefs.kinds && work?.mode == null && (work?.mutedUntil ?: 0L) <= now) {
                "El tipo «${kind.label}» está desactivado aquí, en Tipos de aviso: los avisos reales de este tipo no salen en Android."
            } else {
                "$reason: los avisos reales de esta obra no salen en Android. Se cambia en su ficha › Publicación › Avisos de esta obra."
            }
        }
        PublicationNotifier.channelBlocked(context, PublicationNotifier.channelOf(kind))?.let { return it }
        if (NoticePolicy.quietNow(prefs, now, zone)) {
            return "Ahora son horas de silencio: los avisos reales esperan hasta las %02d:%02d. Prueba fuera de ese horario o desactívalas un momento.".format(prefs.quietEnd / 60, prefs.quietEnd % 60)
        }
        if (prefs.mode == DeliveryMode.DAILY && kind != NoticeKind.GOAL) {
            return "Tienes el resumen diario: los avisos reales esperan y salen juntos a partir de las %02d:%02d. Para probarlo ahora, elige «Al momento» en Cuándo avisar.".format(prefs.digestMinute / 60, prefs.digestMinute % 60)
        }
        return null
    }

    /**
     * Crea los avisos de prueba de [what], los apunta en el historial (marcados) y, si nada lo impide, los muestra.
     * Devuelve el mensaje para la pantalla.
     */
    suspend fun send(context: Context, repository: MangaRepository, prefs: NoticePrefs, what: What, now: Long = System.currentTimeMillis()): String {
        val items = build(repository, what, now) ?: return emptyMessage(what)
        return show(context, repository, prefs, items, grouped = what == What.GROUPED, now)
    }

    private fun emptyMessage(what: What) = if (what == What.TWO_CHAPTERS) {
        "Para esta prueba abre antes dos capítulos de una obra de tu Biblioteca: el aviso usa esos dos (no se cambia nada de ellos)."
    } else {
        "Añade alguna obra a tu Biblioteca para probar los avisos de capítulos."
    }

    private suspend fun build(repository: MangaRepository, what: What, now: Long): List<NoticeEntity>? = when (what) {
        What.GOAL -> listOf(goal(repository, now))
        What.SINGLE -> listOfNotNull(chapters(repository, now, 0))
        // Solo avisos de capítulos (el resumen va en ese canal); con una sola obra, dos capítulos de la misma.
        What.GROUPED -> chapters(repository, now, 0)?.let { first ->
            listOf(first, chapters(repository, now, 1) ?: first.copy(id = first.id + "|2", body = "Así se ve un segundo aviso del grupo. No ha salido nada nuevo."))
        }
        What.TWO_CHAPTERS -> repository.testPair()?.let { (workId, title, keys) ->
            listOf(
                NoticeEntity(
                    id = "$PREFIX${NoticeKind.CHAPTERS.name}|$workId|2|$now", kind = NoticeKind.CHAPTERS.name, workId = workId,
                    title = "[Prueba] $title",
                    body = "Hay 2 capítulos nuevos disponibles: ${keys.joinToString(", ")}. Es una prueba: abre uno y el aviso dirá cuál queda.",
                    chapters = keys.joinToString(","), createdAt = now, delivery = Delivery.NEW.name,
                ),
            )
        }
    }?.takeIf { it.isNotEmpty() }

    /** Comprueba lo que impediría un aviso real de [items], y los muestra o explica por qué no (queda en el historial). */
    private suspend fun show(context: Context, repository: MangaRepository, prefs: NoticePrefs, items: List<NoticeEntity>, grouped: Boolean, now: Long, scheduled: Boolean = false): String {
        val kind = items.first().kindOf ?: NoticeKind.CHAPTERS
        val infos = if (kind == NoticeKind.GOAL) emptyMap() else repository.noticeInfos()
        // Si alguna obra del grupo no avisaría de verdad, la prueba tampoco sale.
        val reason = items.firstNotNullOfOrNull { blocked(context, prefs, kind, now, work = it.workId?.let(infos::get)) }
        val shown = reason == null && PublicationNotifier.postTest(context, items, grouped)
        val delivery = if (shown) Delivery.POSTED else Delivery.NOT_POSTED
        val note = if (shown) NOTE else "$NOTE: ${reason ?: PublicationLog.NOTE_SECURITY}"
        // Una prueba programada ya estaba en el historial (en espera): solo se apunta cómo salió; si se borró mientras
        // salía, no vuelve.
        if (!scheduled) repository.notices.add(items.map { it.copy(delivery = delivery.name, deliveredAt = now.takeIf { shown }, note = note) })
        else repository.publications.database.noticeDao().setDelivery(items.map { it.id }, delivery.name, now.takeIf { shown }, note)
        return when {
            shown -> "Aviso de prueba enviado. Tócalo para abrir la ficha" + (if (kind == NoticeKind.CHAPTERS) " o pulsa «Leer» para abrir el capítulo" else "") + "; también está en el historial (campana del Calendario)."
            reason != null -> "No se ha mostrado: $reason Queda en el historial, marcado como prueba."
            else -> "Android rechazó el aviso de prueba."
        }
    }

    /** Borra los avisos de prueba (historial y Android) y la prueba programada que aún no ha salido. Devuelve cuántos. */
    suspend fun clear(context: Context, repository: MangaRepository): Int {
        runCatching { WorkManager.getInstance(context).cancelUniqueWork(WORK) }
        val ids = repository.publications.database.noticeDao().testIds()
        PublicationNotifier.cancelTest(context, ids)
        repository.notices.delete(ids)
        return ids.size
    }

    /** Un aviso de capítulos de prueba con la obra que estás leyendo ([index]: la 1.ª o la 2.ª más reciente). */
    private suspend fun chapters(repository: MangaRepository, now: Long, index: Int): NoticeEntity? {
        val (workId, title, chapter) = repository.testSubjects().getOrNull(index) ?: return null
        val key = chapter ?: "1"
        return NoticeEntity(
            id = "$PREFIX${NoticeKind.CHAPTERS.name}|$workId|$now", kind = NoticeKind.CHAPTERS.name, workId = workId,
            title = "[Prueba] $title", body = "Así se ve un aviso de capítulo nuevo (capítulo $key). No ha salido nada nuevo.",
            chapters = key, createdAt = now, delivery = Delivery.NEW.name,
        )
    }

    private suspend fun goal(repository: MangaRepository, now: Long): NoticeEntity {
        val active = runCatching { repository.observeGoals().first() }.getOrDefault(emptyList()).firstOrNull { it.state == GoalState.ACTIVE.name }
        return NoticeEntity(
            id = "$PREFIX${NoticeKind.GOAL.name}|$now", kind = NoticeKind.GOAL.name, workId = null,
            title = "[Prueba] " + (active?.name ?: "Recordatorio de objetivo"),
            body = "Así se ve un recordatorio. No cambia tu objetivo ni tu progreso.", createdAt = now, delivery = Delivery.NEW.name,
            goalId = active?.id,
        )
    }

    /**
     * M9.1 §2.3: programa una prueba dentro de [seconds] segundos (para probarla con la app cerrada o en segundo plano). Queda
     * ya en el historial, «en espera», como un aviso real retenido por las horas de silencio: si lo borras antes (o pulsas
     * «Borrar avisos de prueba»), no sale. El repartidor de avisos reales no lo toca. Devuelve el mensaje para la pantalla.
     */
    suspend fun schedule(context: Context, repository: MangaRepository, what: What = What.SINGLE, seconds: Long = 60, now: Long = System.currentTimeMillis()): String {
        val items = build(repository, what, now) ?: return emptyMessage(what)
        // El nuevo trabajo sustituye al anterior: la prueba que esperaba ya no saldría (no se queda «en espera» para siempre).
        val dao = repository.publications.database.noticeDao()
        dao.byIds(dao.testIds()).filter { it.delivery == Delivery.WAITING.name }.map { it.id }.takeIf { it.isNotEmpty() }
            ?.let { dao.setDelivery(it, Delivery.NOT_POSTED.name, null, "$NOTE: sustituido por otra prueba programada") }
        repository.notices.add(items.map { it.copy(delivery = Delivery.WAITING.name, note = "$NOTE programado: sale en un minuto si no lo borras") })
        val request = OneTimeWorkRequestBuilder<Later>().setInitialDelay(seconds, TimeUnit.SECONDS)
            .setInputData(workDataOf("ids" to items.joinToString("\n") { it.id }, "grouped" to (what == What.GROUPED))).build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, request)
        return "Programado: ya está en el historial, «en espera». En un minuto, más o menos, llegará; puedes cerrar Shiori. Si lo borras antes del historial, no llega."
    }

    /**
     * La prueba programada: sale solo lo que sigue en el historial (lo borrado no sale) con las mismas reglas que un aviso
     * real. Devuelve el mensaje, o null si ya no queda nada que mostrar.
     */
    suspend fun runScheduled(context: Context, repository: MangaRepository, prefs: NoticePrefs, ids: List<String>, grouped: Boolean, now: Long = System.currentTimeMillis()): String? {
        val dao = repository.publications.database.noticeDao()
        // Con el cerrojo del reparto, como el borrado: una prueba borrada mientras sale no se muestra ni vuelve.
        return PublicationNotifier.lock.withLock {
            val items = ids.chunked(500).flatMap { dao.byIds(it) }.filter { isTest(it) && it.delivery == Delivery.WAITING.name }
            if (items.isEmpty()) null else show(context, repository, prefs, items, grouped, now, scheduled = true)
        }
    }

    /** Cancela la prueba programada si ya no queda ninguna «en espera» en el historial. */
    suspend fun cancelIfNoneWaiting(context: Context, dao: NoticeDao) {
        if (dao.byIds(dao.testIds()).none { it.delivery == Delivery.WAITING.name }) {
            runCatching { WorkManager.getInstance(context).cancelUniqueWork(WORK) }
        }
    }

    private const val WORK = "notice-test"

    class Later(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            val container = applicationContext.appContainer
            val ids = inputData.getString("ids").orEmpty().split('\n').filter { it.isNotBlank() }
            runCatching { runScheduled(applicationContext, container.repository, container.settings.settings.first().notices, ids, inputData.getBoolean("grouped", false)) }
            return Result.success()
        }
    }
}

private typealias PublicationLog = com.mangamanhwa.app.data.update.PublicationLog
