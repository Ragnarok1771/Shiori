package com.mangamanhwa.app.data.notices

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** M8 §2.3: los tipos de aviso. [defaultOn]: activado de serie (los que pueden avisar mucho, no). */
enum class NoticeKind(val label: String, val short: String, val defaultOn: Boolean) {
    CHAPTERS("Capítulos nuevos", "Capítulos", true),
    TRANSLATION("Capítulos traducidos pendientes", "Traducción", true),
    RETURN("Regresos de hiatus", "Regreso", true),
    SEASON("Nuevas temporadas", "Temporada", true),
    ENDED("Finalizaciones y cancelaciones", "Fin", true),
    SCHEDULE("Cambios de programación", "Programación", false),
    SOURCE("Nuevas fuentes encontradas", "Fuente", false),
    GOAL("Recordatorios de objetivos", "Objetivo", false),
    ;

    /** Avisa de capítulos (va a la ficha y puede abrir el lector). */
    val chapters: Boolean get() = this == CHAPTERS || this == TRANSLATION

    /** Un cambio del estado o del ritmo de la obra (va a ficha › Publicación). */
    val editorial: Boolean get() = this == RETURN || this == SEASON || this == ENDED || this == SCHEDULE

    companion object {
        fun from(name: String?): NoticeKind? = entries.firstOrNull { it.name == name }
    }
}

/** De qué tipo es lo que se sabe (M8 §2.3: no se mezclan). */
enum class Evidence(val label: String) {
    CONFIRMED("Confirmado por un catálogo"),
    OBSERVED("Observado en las publicaciones"),
    ESTIMATED("Estimado con el historial"),
    ;

    companion object {
        fun from(name: String?): Evidence? = entries.firstOrNull { it.name == name }
    }
}

/** Qué pasó con el aviso de Android. */
enum class Delivery(val label: String) {
    /** Recién apuntado: el repartidor aún no ha decidido (dura lo que tarda en pasar). */
    NEW("Pendiente de avisar"),
    /** Se mostró en Android. */
    POSTED("Avisado"),
    /** Espera al final de las horas de silencio o al resumen diario. */
    WAITING("En espera"),
    /** No se mostró en Android ([NoticeEntity.note] dice por qué); sigue en el historial. */
    NOT_POSTED("Sin aviso de Android"),
    /** Ya no hacía falta cuando le tocaba salir (p. ej. ya leíste el capítulo). */
    OBSOLETE("Ya no hacía falta"),
    ;

    companion object {
        fun from(name: String?): Delivery = entries.firstOrNull { it.name == name } ?: NOT_POSTED
    }
}

/**
 * M8 §2.6: un aviso del historial (centro de notificaciones). [id] identifica el acontecimiento (no se repite);
 * [workId] es la obra de la Biblioteca (null en los de objetivos, que llevan el suyo en [goalId]).
 * [chapters]: las claves de capítulo (`NarrativeKey`) separadas por comas, en orden.
 */
@Entity(tableName = "notices", indices = [Index("createdAt"), Index("workId")])
data class NoticeEntity(
    @PrimaryKey val id: String,
    val kind: String,
    val workId: String?,
    val title: String,
    val body: String,
    val chapters: String? = null,
    /** Fuente o procedencia («MangaDex», «MyAnimeList», el nombre de la extensión…). */
    val origin: String? = null,
    val evidence: String? = null,
    val createdAt: Long,
    val readAt: Long? = null,
    val delivery: String,
    val deliveredAt: Long? = null,
    val note: String? = null,
    val goalId: String? = null,
) {
    val kindOf: NoticeKind? get() = NoticeKind.from(kind)
    val chapterKeys: List<String> get() = chapters?.split(',')?.filter { it.isNotBlank() }.orEmpty()

    /**
     * M8.1 §1.8: avisa de capítulos concretos (se pueden leer y se resuelven al leerlos). «Traducción completada» es de
     * tipo traducción pero no lleva capítulos: abre la ficha, no tiene «Leer» y nunca queda obsoleto por lo leído.
     */
    val hasChapters: Boolean get() = kindOf?.chapters == true && chapterKeys.isNotEmpty()
}

/** Avisos de capítulos que aún no han salido (sus capítulos esperan en el registro de publicaciones). */
private const val UNSENT_CHAPTERS = "delivery IN ('NEW','WAITING') AND kind IN ('CHAPTERS','TRANSLATION') AND chapters IS NOT NULL"

/** Avisos reales (no de prueba) con capítulos. */
private const val REAL_CHAPTERS = "kind IN ('CHAPTERS','TRANSLATION') AND chapters IS NOT NULL AND id NOT LIKE 'TEST|%'"

@Dao
interface NoticeDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(items: List<NoticeEntity>): List<Long>

    /**
     * M8.1 §1.3: una página del historial con los filtros aplicados en la base de datos ([kind] null = todos; [unread] =
     * solo sin leer): el filtro mira todo el historial, no solo lo cargado. [limit] crece al bajar por la lista.
     */
    @Query("SELECT * FROM notices WHERE (:kind IS NULL OR kind = :kind) AND (:unread = 0 OR readAt IS NULL) ORDER BY createdAt DESC LIMIT :limit")
    fun observePage(kind: String?, unread: Boolean, limit: Int): Flow<List<NoticeEntity>>

    /** Cuántos avisos cumplen los filtros (todo el historial). */
    @Query("SELECT COUNT(*) FROM notices WHERE (:kind IS NULL OR kind = :kind) AND (:unread = 0 OR readAt IS NULL)")
    fun observeCount(kind: String?, unread: Boolean): Flow<Int>

    /** Los tipos que hay en el historial (para los filtros). */
    @Query("SELECT DISTINCT kind FROM notices")
    fun observeKinds(): Flow<List<String>>

    /** M9.1: los avisos que cumplen los filtros (los que va a borrar [deleteWhere]). */
    @Query("SELECT * FROM notices WHERE (:kind IS NULL OR kind = :kind) AND (:unread = 0 OR readAt IS NULL)")
    suspend fun where(kind: String?, unread: Boolean): List<NoticeEntity>

    @Query("SELECT * FROM notices WHERE id IN (:ids)")
    suspend fun byIds(ids: List<String>): List<NoticeEntity>

    /** M9.1: los avisos reales (no de prueba) con capítulos, de una obra o de todas ([workId] null). */
    @Query("SELECT * FROM notices WHERE (:workId IS NULL OR workId = :workId) AND $REAL_CHAPTERS")
    suspend fun chapterNotices(workId: String?): List<NoticeEntity>

    /** M9.1: los avisos reales que salieron en Android y siguen sin leer (lo que dicen los resúmenes). */
    @Query("SELECT * FROM notices WHERE delivery = 'POSTED' AND readAt IS NULL AND id NOT LIKE 'TEST|%' ORDER BY createdAt")
    suspend fun unreadPosted(): List<NoticeEntity>

    /** M9.1: los avisos de prueba con capítulos de una obra ya leídos. */
    @Query("SELECT * FROM notices WHERE workId = :workId AND id LIKE 'TEST|%' AND chapters IS NOT NULL AND readAt IS NOT NULL")
    suspend fun chapterTestsRead(workId: String): List<NoticeEntity>

    /** M9.1: los avisos de prueba con capítulos de una obra, sin leer. */
    @Query("SELECT * FROM notices WHERE workId = :workId AND id LIKE 'TEST|%' AND chapters IS NOT NULL AND readAt IS NULL")
    suspend fun unreadTests(workId: String): List<NoticeEntity>

    @Query("DELETE FROM notices WHERE (:kind IS NULL OR kind = :kind) AND (:unread = 0 OR readAt IS NULL)")
    suspend fun deleteWhere(kind: String?, unread: Boolean): Int

    /** M8.1 §1.13: los avisos de una obra (para «Borrar todos tus datos de una obra»). */
    @Query("SELECT id FROM notices WHERE workId = :workId")
    suspend fun idsOf(workId: String): List<String>

    /** M8.1 §1.11: los avisos de prueba. */
    @Query("SELECT id FROM notices WHERE id LIKE 'TEST|%'")
    suspend fun testIds(): List<String>

    @Query("SELECT COUNT(*) FROM notices WHERE readAt IS NULL")
    fun observeUnread(): Flow<Int>

    @Query("SELECT * FROM notices WHERE id = :id")
    suspend fun get(id: String): NoticeEntity?

    @Query("SELECT * FROM notices WHERE delivery = 'WAITING' AND id NOT LIKE 'TEST|%' ORDER BY createdAt")
    suspend fun waiting(): List<NoticeEntity>

    @Query("SELECT * FROM notices WHERE delivery = 'NEW' AND id NOT LIKE 'TEST|%' ORDER BY createdAt")
    suspend fun fresh(): List<NoticeEntity>

    /** M8.1: avisos de capítulos que salieron en Android y siguen sin leer. */
    @Query("SELECT COUNT(*) FROM notices WHERE delivery = 'POSTED' AND readAt IS NULL AND kind IN ('CHAPTERS','TRANSLATION') AND chapters IS NOT NULL AND id NOT LIKE 'TEST|%'")
    suspend fun unreadPostedChapters(): Int

    @Query("SELECT COUNT(*) FROM notices WHERE delivery = 'WAITING'")
    suspend fun waitingCount(): Int

    @Query("SELECT * FROM notices ORDER BY createdAt DESC")
    suspend fun all(): List<NoticeEntity>

    @Query("UPDATE notices SET readAt = :at WHERE id IN (:ids) AND readAt IS NULL")
    suspend fun markRead(ids: List<String>, at: Long)

    @Query("UPDATE notices SET readAt = NULL WHERE id = :id")
    suspend fun markUnread(id: String)

    @Query("UPDATE notices SET readAt = :at WHERE readAt IS NULL")
    suspend fun markAllRead(at: Long)

    @Query("UPDATE notices SET delivery = :delivery, deliveredAt = :at, note = :note WHERE id IN (:ids)")
    suspend fun setDelivery(ids: List<String>, delivery: String, at: Long?, note: String?)

    @Query("UPDATE notices SET chapters = :chapters, body = :body WHERE id = :id")
    suspend fun setChapters(id: String, chapters: String, body: String)

    /** M8.1: los avisos de capítulos (con capítulos) de la obra aún sin leer. */
    @Query("SELECT * FROM notices WHERE workId = :workId AND kind IN ('CHAPTERS','TRANSLATION') AND chapters IS NOT NULL AND readAt IS NULL")
    suspend fun unreadChapterNotices(workId: String): List<NoticeEntity>

    @Query("DELETE FROM notices WHERE id IN (:ids)")
    suspend fun delete(ids: List<String>)

    /** Los de capítulos que aún no han salido (nuevos o en espera) no se olvidan: si no, sus capítulos se quedarían esperando. */
    @Query("DELETE FROM notices WHERE createdAt < :before AND NOT ($UNSENT_CHAPTERS)")
    suspend fun pruneBefore(before: Long): Int

    /** Deja como mucho [keep] avisos (los más recientes), sin quitar los de capítulos que aún no han salido. */
    @Query("DELETE FROM notices WHERE NOT ($UNSENT_CHAPTERS) AND id NOT IN (SELECT id FROM notices ORDER BY createdAt DESC LIMIT :keep)")
    suspend fun keepNewest(keep: Int): Int
}

/** Cómo se entregan los avisos de Android (M8 §2.4). */
enum class DeliveryMode(val label: String, val detail: String) {
    INDIVIDUAL("Individuales", "Un aviso por obra y tipo; los capítulos de una obra van juntos (de serie)."),
    GROUPED("Agrupados", "Un solo aviso con todo lo encontrado en cada revisión."),
    DAILY("Resumen diario", "Esperan y sale un único aviso a partir de la hora elegida."),
    ;

    companion object {
        fun from(name: String?): DeliveryMode = entries.firstOrNull { it.name == name } ?: INDIVIDUAL
    }
}

/** Frecuencia de los recordatorios de objetivos (M8 §2.8). */
enum class ReminderFrequency(val label: String) {
    DAILY("Una vez al día"),
    WEEKLY("Una vez a la semana (los lunes)"),
    ;

    companion object {
        fun from(name: String?): ReminderFrequency = entries.firstOrNull { it.name == name } ?: DAILY
    }
}

/**
 * Preferencias de avisos (Ajustes › Calendario y avisos). Las horas son minutos desde medianoche, en la hora
 * local del teléfono. [kinds]: tipos que avisan en Android (el historial los apunta todos).
 */
data class NoticePrefs(
    val kinds: Set<NoticeKind> = NoticeKind.entries.filterTo(LinkedHashSet()) { it.defaultOn },
    val mode: DeliveryMode = DeliveryMode.INDIVIDUAL,
    val digestMinute: Int = 20 * 60,
    val quiet: Boolean = false,
    val quietStart: Int = 23 * 60,
    val quietEnd: Int = 8 * 60,
    val reminderFrequency: ReminderFrequency = ReminderFrequency.DAILY,
    val reminderMinute: Int = 19 * 60,
    val retentionDays: Int = 90,
    /** M8 §2.7: buscar fuente, poco a poco, para las obras «Sin fuente». */
    val trackUnsourced: Boolean = false,
) {
    companion object {
        val RETENTION_OPTIONS = listOf(30, 90, 180, 365)
        const val MAX_NOTICES = 5_000
    }
}

/** Excepción de avisos de una obra (`work_tracking.noticeMode`). */
enum class WorkNoticeMode(val label: String) {
    /** Todos los tipos, aunque estén desactivados en general. */
    ALL("Todos los avisos de esta obra"),
    /** Solo capítulos (nuevos y traducidos). */
    CHAPTERS_ONLY("Solo capítulos"),
    ;

    companion object {
        fun from(name: String?): WorkNoticeMode? = entries.firstOrNull { it.name == name }
    }
}

/** Qué hacer con un aviso nuevo, según las preferencias y el momento (sin efectos: se prueba sola). */
object NoticePolicy {
    /** Silenciada hasta que la reactives. */
    const val MUTED_FOREVER = Long.MAX_VALUE

    sealed interface Decision {
        data object PostNow : Decision
        data object Wait : Decision
        data class Skip(val reason: String) : Decision
    }

    /** Si el minuto [minute] del día cae en el silencio de [start] a [end] (puede cruzar la medianoche). */
    fun inQuiet(minute: Int, start: Int, end: Int): Boolean = when {
        start == end -> false
        start < end -> minute in start until end
        else -> minute >= start || minute < end
    }

    fun minuteOf(now: Long, zone: ZoneId): Int = Instant.ofEpochMilli(now).atZone(zone).let { it.hour * 60 + it.minute }

    fun quietNow(prefs: NoticePrefs, now: Long, zone: ZoneId): Boolean =
        prefs.quiet && inQuiet(minuteOf(now, zone), prefs.quietStart, prefs.quietEnd)

    /**
     * El próximo momento (después de [now]) en que el reloj local marca [minute]. Con los cambios de horario,
     * una hora que no existe ese día (se adelanta el reloj) pasa a la primera que sí existe; una que existe
     * dos veces (se atrasa) es la primera.
     */
    fun nextAt(minute: Int, now: Long, zone: ZoneId): Long {
        val local = Instant.ofEpochMilli(now).atZone(zone)
        val time = LocalTime.of(minute / 60, minute % 60)
        var day: LocalDate = local.toLocalDate()
        repeat(3) {
            val at = ZonedDateTime.ofLocal(day.atTime(time), zone, null).toInstant().toEpochMilli()
            if (at > now) return at
            day = day.plusDays(1)
        }
        return now + 24 * 3_600_000L
    }

    /**
     * El tipo [kind] de la obra avisa en Android: [workMode] y [mutedUntil] son su excepción (null = la general).
     * null = sí; si no, el motivo.
     */
    fun blockedReason(kind: NoticeKind, prefs: NoticePrefs, workMode: WorkNoticeMode?, mutedUntil: Long?, now: Long): String? = when {
        mutedUntil != null && mutedUntil > now ->
            if (mutedUntil == MUTED_FOREVER) "Obra silenciada" else "Obra silenciada hasta el ${dayMonth(mutedUntil)}"
        workMode == WorkNoticeMode.ALL -> null
        workMode == WorkNoticeMode.CHAPTERS_ONLY && !kind.chapters -> "Esta obra solo avisa de capítulos"
        workMode == WorkNoticeMode.CHAPTERS_ONLY -> null
        kind !in prefs.kinds -> if (kind.chapters) "Avisos de capítulos desactivados en Ajustes" else "Tipo de aviso desactivado en Ajustes"
        else -> null
    }

    /** Qué hacer con un aviso nuevo de [kind]: [permitted] = Android deja avisar. */
    fun decide(kind: NoticeKind, prefs: NoticePrefs, permitted: Boolean, blocked: String?, now: Long, zone: ZoneId): Decision = when {
        blocked != null -> Decision.Skip(blocked)
        !permitted -> Decision.Skip(NOTE_NO_PERMISSION)
        // Lo demás espera al final del silencio (un recordatorio que cae en silencio no sale: lo decide quien llama).
        quietNow(prefs, now, zone) -> Decision.Wait
        prefs.mode == DeliveryMode.DAILY && kind != NoticeKind.GOAL -> Decision.Wait
        else -> Decision.PostNow
    }

    /** La última vez (no después de [now]) que el reloj local marcó [minute]. */
    fun lastSlot(minute: Int, now: Long, zone: ZoneId): Long {
        val local = Instant.ofEpochMilli(now).atZone(zone)
        val time = LocalTime.of(minute / 60, minute % 60)
        var day: LocalDate = local.toLocalDate()
        repeat(3) {
            val at = ZonedDateTime.ofLocal(day.atTime(time), zone, null).toInstant().toEpochMilli()
            if (at <= now) return at
            day = day.minusDays(1)
        }
        return now - 24 * 3_600_000L
    }

    /**
     * Cuándo hay que volver a mirar lo que espera o los recordatorios (null = nada que hacer). [hasWaiting]: hay
     * avisos en espera; [reminders]: recordatorios activados.
     */
    fun nextWake(prefs: NoticePrefs, now: Long, zone: ZoneId, hasWaiting: Boolean, reminders: Boolean): Long? {
        val candidates = ArrayList<Long>()
        if (hasWaiting) {
            if (quietNow(prefs, now, zone)) candidates += nextAt(prefs.quietEnd, now, zone)
            else if (prefs.mode == DeliveryMode.DAILY) candidates += nextAt(prefs.digestMinute, now, zone)
            else candidates += now + 60_000L
        }
        if (reminders) candidates += nextAt(prefs.reminderMinute, now, zone)
        return candidates.minOrNull()
    }

    private fun dayMonth(at: Long): String =
        java.time.format.DateTimeFormatter.ofPattern("dd/MM").format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()))

    const val NOTE_NO_PERMISSION = "Android no deja avisar (permiso o canal desactivado)"
}
