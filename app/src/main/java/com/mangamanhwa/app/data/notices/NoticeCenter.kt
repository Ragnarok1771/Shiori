package com.mangamanhwa.app.data.notices

import com.mangamanhwa.app.data.calendar.Origin
import com.mangamanhwa.app.data.calendar.PubStatus
import com.mangamanhwa.app.data.local.AppDatabase
import com.mangamanhwa.app.data.update.PublicationEventEntity
import com.mangamanhwa.app.data.update.PublicationLog
import com.mangamanhwa.app.data.update.PublicationNotifier
import androidx.room.withTransaction
import kotlinx.coroutines.sync.withLock

/**
 * M8: el historial de avisos (centro de notificaciones). Todo lo que avisa (capítulos, cambios editoriales, de
 * programación, fuentes encontradas, objetivos) entra aquí como [Delivery.NEW] y un único repartidor
 * ([com.mangamanhwa.app.data.update.PublicationNotifier]) decide si sale en Android, espera o no sale. Borrar un
 * aviso no cambia nada más: la protección contra repetidos está en el origen de cada aviso, no aquí.
 */
class NoticeCenter(private val db: AppDatabase) {
    private val dao get() = db.noticeDao()

    fun observePage(kind: String?, unread: Boolean, limit: Int) = dao.observePage(kind, unread, limit)

    fun observeCount(kind: String?, unread: Boolean) = dao.observeCount(kind, unread)

    fun observeKinds() = dao.observeKinds()

    fun observeUnread() = dao.observeUnread()

    suspend fun get(id: String) = dao.get(id)

    /** Apunta avisos nuevos (los que ya estaban no cambian). */
    suspend fun add(items: List<NoticeEntity>) {
        if (items.isNotEmpty()) dao.insert(items)
    }

    suspend fun markRead(ids: List<String>, now: Long = System.currentTimeMillis()) {
        if (ids.isNotEmpty()) dao.markRead(ids, now)
    }

    suspend fun markUnread(id: String) = dao.markUnread(id)

    /**
     * M8.1 §1.1: los avisos de capítulos de [workId] cuyos capítulos ya leíste todos pasan a leídos; los que aún tienen
     * alguno sin leer se quedan (y dicen cuáles, ver [pendingKeys]). Devuelve los que pasaron a leídos.
     */
    suspend fun resolveChapters(workId: String, now: Long = System.currentTimeMillis()): List<String> {
        val open = dao.unreadChapterNotices(workId)
        if (open.isEmpty()) return emptyList()
        val pending = pendingKeys(open)
        val done = open.filter { pending[it.id].isNullOrEmpty() }.map { it.id }
        markRead(done, now)
        return done
    }

    /**
     * M8.1 §1.1: de cada aviso de capítulos de [notices], las claves que aún no has leído (en orden). Un capítulo cuyo
     * registro ya no existe (resuelto y olvidado hace más de [PublicationLog.KEEP_DAYS] días) no cuenta como pendiente.
     */
    suspend fun pendingKeys(notices: List<NoticeEntity>): Map<String, List<String>> {
        val ofChapters = notices.filter { it.hasChapters && it.workId != null && !NoticeTest.isTest(it) }
        // M9.1 §2.3: los de prueba no tocan el registro de capítulos. En la de dos capítulos, uno cuenta cuando lo abres en el
        // lector después de crear la prueba (es lo que hace el lector; no se cambia nada para ello). Las de un capítulo no
        // se resuelven solas (M8.1 §1.11).
        val tests = notices.filter { it.hasChapters && NoticeTest.isTest(it) }.associate { n ->
            if (n.chapterKeys.size < 2) return@associate n.id to n.chapterKeys
            val opened = n.workId?.let { w -> db.historyDao().openedSince(w, n.createdAt).mapNotNullTo(HashSet()) { h -> h.chapterNumber?.toDoubleOrNull()?.let(PublicationLog::keyOf) } }.orEmpty()
            n.id to n.chapterKeys.filter { it !in opened }
        }
        if (ofChapters.isEmpty()) return tests
        val ids = ofChapters.flatMap { n -> n.chapterKeys.map { "${n.workId}|$it" } }.distinct()
        val events = ids.chunked(500).flatMap { db.publicationEventDao().byIds(it) }.associateBy { it.id }
        return tests + ofChapters.associate { n ->
            n.id to n.chapterKeys.filter { k -> events["${n.workId}|$k"]?.let { it.state != PublicationLog.SEEN } == true }
        }
    }

    suspend fun markAllRead(now: Long = System.currentTimeMillis()) = dao.markAllRead(now)

    /**
     * Quita avisos del historial. M8.1 §1.4 y M9.1 §2.1: sus capítulos aún sin leer dejan de estar pendientes o «avisados
     * sin ver»: no salen después, no vuelven a aparecer dentro de otro aviso de la obra ni como destino de «Leer», y no
     * se quedan esperando para siempre. No cuentan como leídos (el progreso no cambia) ni se vuelven a avisar. Lo que
     * sigue en otro aviso del historial no se toca. Después, lo que se ve en Android se quita o se actualiza ([onDeleted]).
     */
    suspend fun delete(ids: List<String>) {
        if (ids.isEmpty()) return
        // Con el cerrojo del reparto: si una pasada ya había leído este aviso en espera, no llega a mostrarlo.
        // En una transacción: los capítulos se descartan y sus avisos se borran a la vez (o nada, si se corta a mitad).
        val gone = PublicationNotifier.lock.withLock {
            db.withTransaction {
                val gone = ids.distinct().chunked(500).flatMap { dao.byIds(it) }
                dismiss(gone)
                ids.chunked(500).forEach { dao.delete(it) }
                gone
            }
        }
        afterDelete(gone)
    }

    /** M8.1 §1.3: borra todos los que cumplen los filtros (todo el historial, no solo lo cargado). */
    suspend fun deleteWhere(kind: String?, unread: Boolean): Int {
        val (gone, count) = PublicationNotifier.lock.withLock {
            db.withTransaction {
                val gone = dao.where(kind, unread)
                dismiss(gone)
                gone to dao.deleteWhere(kind, unread)
            }
        }
        afterDelete(gone)
        return count
    }

    private suspend fun afterDelete(gone: List<NoticeEntity>) {
        if (gone.isNotEmpty()) runCatching { onDeleted?.invoke(gone) }
    }

    /** Los capítulos de [gone] que no están en ningún otro aviso del historial (los avisos de prueba no tienen). */
    private suspend fun dismiss(gone: List<NoticeEntity>) {
        val real = gone.filter { it.hasChapters && it.workId != null && !NoticeTest.isTest(it) }
        if (real.isEmpty()) return
        val goneIds = gone.mapTo(HashSet()) { it.id }
        val works = real.mapNotNullTo(HashSet()) { it.workId }
        // Pocas obras: sus avisos; muchas (borrar todo el historial): una sola consulta, no una por obra.
        val others = if (works.size <= 20) works.flatMap { dao.chapterNotices(it) } else dao.chapterNotices(null).filter { it.workId in works }
        val kept = others.filter { it.id !in goneIds }.flatMapTo(HashSet(), ::eventIds)
        PublicationLog(db).dismissIds(real.flatMap(::eventIds).filter { it !in kept })
    }

    /**
     * M8.1 §1.4 y M9.1 §2.1: repara capítulos sin un aviso que los represente, como los que dejó borrar avisos en versiones
     * anteriores o el olvido de avisos antiguos: los que esperan (QUEUED) sin un aviso que los vaya a sacar quedan como no
     * avisados, y los avisados (DELIVERED) cuyo aviso ya no está en el historial dejan de contar como «avisados sin ver»
     * (si no, volverían a salir dentro del siguiente aviso de la obra o en «Leer»). Ninguno cuenta como leído. Un
     * capítulo con su aviso en el historial no se toca. La llama el repartidor, con su cerrojo. Devuelve cuántos reparó.
     */
    suspend fun repairOrphans(): Int {
        val events = db.publicationEventDao()
        val queued = events.inState(PublicationLog.QUEUED)
        val delivered = events.inState(PublicationLog.DELIVERED)
        if (queued.isEmpty() && delivered.isEmpty()) return 0
        val notices = dao.chapterNotices(null)
        val log = PublicationLog(db)
        var repaired = 0
        if (queued.isNotEmpty()) {
            val covered = notices.filter { it.delivery == Delivery.NEW.name || it.delivery == Delivery.WAITING.name }.flatMapTo(HashSet(), ::eventIds)
            val orphans = queued.map { it.id }.filter { it !in covered }
            if (orphans.isNotEmpty()) log.markSkippedIds(orphans, PublicationLog.NOTE_DELETED)
            repaired += orphans.size
        }
        if (delivered.isNotEmpty()) {
            val covered = notices.flatMapTo(HashSet(), ::eventIds)
            repaired += log.dismissIds(delivered.map { it.id }.filter { it !in covered }, PublicationLog.NOTE_ORPHAN)
        }
        return repaired
    }

    /** M8 §2.10: lo más antiguo que la conservación elegida se olvida, y nunca más de [NoticePrefs.MAX_NOTICES]. */
    suspend fun prune(retentionDays: Int, now: Long = System.currentTimeMillis()): Int =
        dao.pruneBefore(now - retentionDays * 86_400_000L) + dao.keepNewest(NoticePrefs.MAX_NOTICES)

    companion object {
        /**
         * M9.1 §2.1: qué hacer en Android con los avisos recién borrados (la app lo pone al arrancar: quitar o actualizar
         * su aviso y los resúmenes). Lo usan todas las vías que borran (historial, filtros, pruebas, borrar una obra).
         */
        @Volatile var onDeleted: (suspend (List<NoticeEntity>) -> Unit)? = null

        /** Los eventos de capítulos de un aviso («obra|clave»). */
        fun eventIds(n: NoticeEntity): List<String> = n.workId?.let { w -> n.chapterKeys.map { "$w|$it" } }.orEmpty()

        /** Procedencias que confirman un estado editorial (catálogos con la identidad confirmada). */
        private val CONFIRMING = setOf(Origin.MAL, Origin.MANGAUPDATES, Origin.MANGADEX)

        /** El valor de `work_tracking.lastPub`. */
        fun pubKey(status: PubStatus, origin: Origin) = "${status.name}|${origin.name}"

        private fun dayOf(now: Long) = now / 86_400_000L

        private fun idOf(vararg parts: String): String {
            val raw = parts.joinToString("|")
            return if (raw.length <= 200) raw else parts.first() + "|" + raw.hashCode().toUInt().toString(16)
        }

        /**
         * M8 §2.3: el aviso de un cambio de estado editorial, o null si no hay que avisar. [previous]: el último
         * estado observado («ESTADO|PROCEDENCIA»); null = primera observación (tras actualizar, restaurar o añadir
         * la obra): solo se apunta. Solo avisa un catálogo con la identidad confirmada, nunca lo que diga solo una
         * extensión, catálogos en desacuerdo ni una corrección tuya (ni el cambio al quitar tu corrección).
         */
        fun editorial(workId: String, title: String, previous: String?, status: PubStatus, origin: Origin, now: Long): NoticeEntity? {
            previous ?: return null
            val before = PubStatus.from(previous.substringBefore('|')) ?: return null
            val beforeOrigin = Origin.from(previous.substringAfter('|', ""))
            // Los dos extremos confirmados: lo de antes de un catálogo por primera vez (antes solo lo decía la fuente
            // o no se sabía) solo se apunta; si no, cada obra terminada hace años avisaría al vincularse.
            if (before == status || origin !in CONFIRMING || beforeOrigin !in CONFIRMING) return null
            if (before == PubStatus.UNKNOWN || before == PubStatus.DISPUTED) return null
            val (kind, body) = when {
                status == PubStatus.ONGOING && (before == PubStatus.HIATUS || before == PubStatus.INDEFINITE_PAUSE) ->
                    NoticeKind.RETURN to "Vuelve a estar en publicación (antes: ${before.label.lowercase()})."
                status == PubStatus.ONGOING && before == PubStatus.SEASON_BREAK ->
                    NoticeKind.SEASON to "Empieza una nueva temporada: vuelve a estar en publicación."
                status == PubStatus.FINISHED -> NoticeKind.ENDED to "La obra original ha terminado de publicarse."
                status == PubStatus.CANCELLED -> NoticeKind.ENDED to "La publicación de la obra original se ha cancelado."
                else -> return null
            }
            return NoticeEntity(
                id = idOf(kind.name, workId, status.name, dayOf(now).toString()),
                kind = kind.name,
                workId = workId,
                title = title,
                body = "$body Lo dice ${origin.label}.",
                origin = origin.label,
                evidence = Evidence.CONFIRMED.name,
                createdAt = now,
                delivery = Delivery.NEW.name,
            )
        }

        /** M8 §2.3: cambio fiable del ritmo (estimado). [change]: el texto que ya guarda la ficha. */
        fun schedule(workId: String, title: String, change: String, samples: Int, now: Long) = NoticeEntity(
            id = idOf(NoticeKind.SCHEDULE.name, workId, dayOf(now).toString()),
            kind = NoticeKind.SCHEDULE.name,
            workId = workId,
            title = title,
            body = "$change Es una estimación con $samples publicaciones.",
            origin = Origin.TRANSLATION_DATES.label,
            evidence = Evidence.ESTIMATED.name,
            createdAt = now,
            delivery = Delivery.NEW.name,
        )

        /** M8 §2.4: la traducción de una obra terminada llega al final (comprobado con el número de capítulos). */
        fun translationComplete(workId: String, title: String, detail: String, now: Long) = NoticeEntity(
            id = idOf(NoticeKind.TRANSLATION.name, workId, "complete"),
            kind = NoticeKind.TRANSLATION.name,
            workId = workId,
            title = title,
            body = "Traducción completa: $detail",
            evidence = Evidence.OBSERVED.name,
            createdAt = now,
            delivery = Delivery.NEW.name,
        )

        /** M8 §2.7: una fuente comprobada para una obra «Sin fuente» (se propone; no se asigna). */
        fun sourceFound(workId: String, title: String, sourceName: String, candidateId: String, now: Long) = NoticeEntity(
            id = idOf(NoticeKind.SOURCE.name, workId, candidateId),
            kind = NoticeKind.SOURCE.name,
            workId = workId,
            title = title,
            body = "Se puede leer en $sourceName (comprobado: mismo título, autores y país). Ábrela para revisarla y elegir; no se ha cambiado nada.",
            origin = sourceName,
            evidence = Evidence.OBSERVED.name,
            createdAt = now,
            delivery = Delivery.NEW.name,
        )

        /** M8 §2.8: recordatorio neutro de un objetivo ([periodKey]: el día, para no repetirlo). */
        fun goal(goalId: String, name: String, text: String, periodKey: String, now: Long) = NoticeEntity(
            id = idOf(NoticeKind.GOAL.name, goalId, periodKey),
            kind = NoticeKind.GOAL.name,
            workId = null,
            title = name,
            body = text,
            createdAt = now,
            delivery = Delivery.NEW.name,
            goalId = goalId,
        )

        /**
         * M8 §2.9: los recordatorios que tocan ahora (desactivados de serie: solo si [NoticeKind.GOAL] está activo). Uno
         * por objetivo activo y sin cumplir, a partir de la hora elegida (los lunes, si es semanal), con un texto neutro
         * de lo hecho y lo que queda. Su número lleva el día: no se repite aunque la revisión pase varias veces.
         */
        fun reminders(
            goals: List<com.mangamanhwa.app.data.stats.ReadingGoalEntity>,
            activity: com.mangamanhwa.app.data.stats.DailyActivity,
            prefs: NoticePrefs,
            now: Long,
            zone: java.time.ZoneId,
        ): List<NoticeEntity> {
            if (NoticeKind.GOAL !in prefs.kinds) return emptyList()
            val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            if (prefs.reminderFrequency == ReminderFrequency.WEEKLY && today.dayOfWeek != java.time.DayOfWeek.MONDAY) return emptyList()
            if (NoticePolicy.minuteOf(now, zone) < prefs.reminderMinute) return emptyList()
            return goals.filter { it.state == com.mangamanhwa.app.data.stats.GoalState.ACTIVE.name }.mapNotNull { goal ->
                val p = com.mangamanhwa.app.data.stats.Goals.progress(goal, today, activity) ?: return@mapNotNull null
                if (p.met || today.isBefore(p.from)) return@mapNotNull null
                val type = com.mangamanhwa.app.data.stats.GoalType.entries.firstOrNull { it.name == goal.type } ?: return@mapNotNull null
                val left = if (p.daysLeft == 1) "queda hoy" else "quedan ${p.daysLeft} días"
                goal(goal.id, goal.name, "Llevas ${type.unit(p.value)} de ${type.unit(p.target)}; $left.", today.toString(), now)
            }
        }

        /** Qué se sabe de la obra para clasificar sus capítulos. */
        data class WorkContext(val pub: PubStatus = PubStatus.UNKNOWN, val ended: Boolean = false, val sourceName: String? = null)

        /**
         * M8 §2.4: los avisos de los capítulos pendientes de una obra, agrupados (uno por tipo y revisión): los
         * intermedios que faltaban, los traducidos de una obra cuyo original terminó y los nuevos. Los especiales y
         * decimales conservan su clave (`NarrativeKey`).
         */
        fun chapters(workId: String, title: String, events: List<PublicationEventEntity>, work: WorkContext, now: Long): List<NoticeEntity> {
            if (events.isEmpty()) return emptyList()
            val (gaps, fresh) = events.partition { it.kind == PublicationLog.KIND_GAP }
            val out = ArrayList<NoticeEntity>()
            fun keys(list: List<PublicationEventEntity>) = list.sortedBy { it.chapterNumber ?: Double.MAX_VALUE }.map { it.chapterKey }
            fun elsewhere(list: List<PublicationEventEntity>) = list.mapNotNull { it.foundIn }.distinct()
            fun make(kind: NoticeKind, list: List<PublicationEventEntity>, body: String, note: String? = null): NoticeEntity {
                val k = keys(list)
                val other = elsewhere(list)
                return NoticeEntity(
                    id = idOf(kind.name, workId, k.joinToString(",")),
                    kind = kind.name,
                    workId = workId,
                    title = title,
                    body = body + (if (other.isEmpty()) "" else " (en ${other.joinToString(", ")})") + (note?.let { " $it" } ?: ""),
                    chapters = k.joinToString(","),
                    origin = other.firstOrNull() ?: work.sourceName,
                    evidence = Evidence.OBSERVED.name,
                    createdAt = now,
                    delivery = Delivery.NEW.name,
                )
            }
            if (gaps.isNotEmpty()) {
                val k = keys(gaps)
                out += make(
                    NoticeKind.TRANSLATION, gaps,
                    if (k.size == 1) "Ha llegado el capítulo ${k.single()}, que faltaba." else "Han llegado ${k.size} capítulos que faltaban: ${list(k)}.",
                )
            }
            if (fresh.isNotEmpty()) {
                val k = keys(fresh)
                if (work.ended) {
                    out += make(
                        NoticeKind.TRANSLATION, fresh,
                        (if (k.size == 1) "Capítulo ${k.single()} traducido disponible" else "Hay ${k.size} capítulos traducidos disponibles: ${list(k)}") +
                            ". La obra original ya terminó.",
                    )
                } else {
                    // Capítulos de una obra en pausa: se dice, pero el estado no cambia (puede ser traducción atrasada).
                    val note = if (work.pub.paused) {
                        "El catálogo aún la da como «${work.pub.label.lowercase()}»: no se cambia su estado (puede ser una traducción atrasada)."
                    } else {
                        null
                    }
                    out += make(
                        NoticeKind.CHAPTERS, fresh,
                        if (k.size == 1) "Capítulo ${k.single()} nuevo." else "Hay ${k.size} capítulos nuevos disponibles: ${list(k)}.",
                        note,
                    )
                }
            }
            return out
        }

        /** «12, 13, 14… 20» si son muchos. */
        fun list(keys: List<String>): String =
            if (keys.size <= 5) keys.joinToString(", ") else keys.take(3).joinToString(", ") + "… " + keys.last()
    }
}
