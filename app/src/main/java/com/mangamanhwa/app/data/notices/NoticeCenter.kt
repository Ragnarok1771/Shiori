package com.mangamanhwa.app.data.notices

import com.mangamanhwa.app.data.calendar.Origin
import com.mangamanhwa.app.data.calendar.PubStatus
import com.mangamanhwa.app.data.local.AppDatabase
import com.mangamanhwa.app.data.update.PublicationEventEntity
import com.mangamanhwa.app.data.update.PublicationLog

/**
 * M8: el historial de avisos (centro de notificaciones). Todo lo que avisa (capítulos, cambios editoriales, de
 * programación, fuentes encontradas, objetivos) entra aquí como [Delivery.NEW] y un único repartidor
 * ([com.mangamanhwa.app.data.update.PublicationNotifier]) decide si sale en Android, espera o no sale. Borrar un
 * aviso no cambia nada más: la protección contra repetidos está en el origen de cada aviso, no aquí.
 */
class NoticeCenter(private val db: AppDatabase) {
    private val dao get() = db.noticeDao()

    fun observe() = dao.observe()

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

    /** M8 §2.10: leíste todos los capítulos avisados de la obra: sus avisos de capítulos pasan a leídos. */
    suspend fun markChaptersRead(workId: String, now: Long = System.currentTimeMillis()) = dao.markChaptersRead(workId, now)

    suspend fun markAllRead(now: Long = System.currentTimeMillis()) = dao.markAllRead(now)

    suspend fun delete(ids: List<String>) {
        if (ids.isNotEmpty()) dao.delete(ids)
    }

    /** M8 §2.10: lo más antiguo que la conservación elegida se olvida, y nunca más de [NoticePrefs.MAX_NOTICES]. */
    suspend fun prune(retentionDays: Int, now: Long = System.currentTimeMillis()): Int =
        dao.pruneBefore(now - retentionDays * 86_400_000L) + dao.keepNewest(NoticePrefs.MAX_NOTICES)

    companion object {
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
