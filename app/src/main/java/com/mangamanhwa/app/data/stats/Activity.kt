package com.mangamanhwa.app.data.stats

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * M7: tiempo de lectura por obra y día (desde M7; lo anterior solo existe como total del día en `reading_time`).
 * [day] = días desde 1970 en la zona del teléfono.
 */
@Serializable
@Entity(tableName = "reading_time_work", primaryKeys = ["day", "mangaId"], indices = [Index("mangaId")])
data class ReadingTimeWorkEntity(val day: Long, val mangaId: String, val millis: Long)

/**
 * M7: lo que pasó con un capítulo u obra y de dónde vino (ver [ActivityKind]). La clave entera evita duplicados al
 * reabrir, cambiar de fuente o restaurar dos veces. [chapterId] vacío en los de obra ([ActivityKind.WORK_DONE]).
 */
@Serializable
@Entity(
    tableName = "activity_events",
    primaryKeys = ["kind", "mangaId", "chapterId", "at"],
    indices = [Index("mangaId"), Index("chapterId"), Index("at")],
)
data class ActivityEventEntity(
    val kind: String,
    val mangaId: String,
    val chapterId: String,
    val at: Long,
    /** Leído desde una descarga (solo en relecturas; null = no aplica o no se sabe). */
    val offline: Boolean? = null,
)

/** De dónde viene un capítulo leído o una obra terminada (M7 §9). */
enum class ActivityKind {
    /** Releído en el lector hasta el final sin saltos (ya constaba leído). Es actividad. */
    REREAD,
    /** Marcado como leído a mano. No es actividad de lectura. */
    MANUAL,
    /** Marcado al importar o sincronizar con MyAnimeList. No es actividad. */
    MAL,
    /** Terminado por una copia de seguridad que no traía su origen. No es actividad. */
    RESTORE,
    /** Pasaste la obra a «Completado» en Shiori. */
    WORK_DONE,
}

/** Un capítulo leído en el lector (o releído), con su obra y su momento. */
data class ReadMoment(val mangaId: String, val at: Long, val offline: Boolean = false)

/** Un capítulo que consta como terminado, y si se terminó en el lector. */
data class CompletedRow(val mangaId: String, val chapterId: String, val chapterNumber: String?, val reader: Boolean)

/** De dónde vino un capítulo marcado sin leerlo en el lector (a mano, MyAnimeList, copia). */
data class OriginEvent(val chapterId: String, val kind: String, val at: Long)

@Dao
interface ActivityDao {
    @Query("INSERT OR IGNORE INTO reading_time_work (day, mangaId, millis) VALUES (:day, :mangaId, 0)")
    suspend fun ensureWorkDay(day: Long, mangaId: String)

    @Query("UPDATE reading_time_work SET millis = millis + :millis WHERE day = :day AND mangaId = :mangaId")
    suspend fun addToWorkDay(day: Long, mangaId: String, millis: Long)

    @Query("SELECT * FROM reading_time_work")
    suspend fun allWorkTime(): List<ReadingTimeWorkEntity>

    @Query("SELECT * FROM reading_time_work")
    fun observeWorkTime(): Flow<List<ReadingTimeWorkEntity>>

    @Query("SELECT * FROM reading_time_work WHERE mangaId = :mangaId")
    suspend fun workTime(mangaId: String): List<ReadingTimeWorkEntity>

    @Upsert
    suspend fun upsertWorkTime(entity: ReadingTimeWorkEntity)

    @Query("DELETE FROM reading_time_work WHERE mangaId = :mangaId")
    suspend fun deleteWorkTime(mangaId: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertEvents(events: List<ActivityEventEntity>)

    @Query("SELECT * FROM activity_events")
    suspend fun allEvents(): List<ActivityEventEntity>

    @Query("SELECT * FROM activity_events WHERE mangaId = :mangaId")
    suspend fun eventsFor(mangaId: String): List<ActivityEventEntity>

    @Query("SELECT COUNT(*) FROM activity_events WHERE chapterId = :chapterId AND kind = :kind")
    suspend fun countFor(chapterId: String, kind: String): Int

    @Query("SELECT mangaId, at, COALESCE(offline, 0) AS offline FROM activity_events WHERE kind = :kind")
    fun observeMoments(kind: String): Flow<List<ReadMoment>>

    @Query("DELETE FROM activity_events WHERE mangaId = :mangaId")
    suspend fun deleteEventsFor(mangaId: String)

    /** Quitar una obra terminada por error: solo lo apuntado desde [since] (hoy). */
    @Query("SELECT DISTINCT mangaId FROM activity_events WHERE kind = 'WORK_DONE' AND at >= :since")
    suspend fun workDoneSince(since: Long): List<String>

    @Query("DELETE FROM activity_events WHERE kind = 'WORK_DONE' AND mangaId IN (:ids) AND at >= :since")
    suspend fun undoWorkDone(ids: List<String>, since: Long)

    @Query(
        "SELECT p.mangaId, p.chapterId, p.chapterNumber, (r.chapterId IS NOT NULL) AS reader FROM chapter_progress p " +
            "LEFT JOIN chapter_reads r ON r.chapterId = p.chapterId WHERE p.completed = 1",
    )
    fun observeCompleted(): Flow<List<CompletedRow>>

    @Query("SELECT chapterId, kind, at FROM activity_events WHERE kind IN ('MANUAL', 'MAL', 'RESTORE')")
    fun observeOrigins(): Flow<List<OriginEvent>>

    @Query("SELECT mangaId, readAt AS at, COALESCE(offline, 0) AS offline FROM chapter_reads")
    fun observeReads(): Flow<List<ReadMoment>>

    @Query("SELECT workId FROM work_reviews")
    fun observeReviewed(): Flow<List<String>>

    @Query("SELECT DISTINCT workId FROM bookmarks UNION SELECT DISTINCT workId FROM chapter_notes")
    fun observeBookmarked(): Flow<List<String>>

    // ---- Objetivos ----

    @Query("SELECT * FROM reading_goals ORDER BY createdAt")
    fun observeGoals(): Flow<List<ReadingGoalEntity>>

    @Query("SELECT * FROM reading_goals")
    suspend fun allGoals(): List<ReadingGoalEntity>

    @Query("SELECT * FROM reading_goals WHERE id = :id")
    suspend fun goal(id: String): ReadingGoalEntity?

    @Upsert
    suspend fun upsertGoal(goal: ReadingGoalEntity)

    @Query("DELETE FROM reading_goals WHERE id = :id")
    suspend fun deleteGoal(id: String)
}

/**
 * Reparte un tramo de lectura [start, end) entre los días locales que cruza. Usa el inicio real de cada día
 * (`atStartOfDay`): en Chile, el día del cambio de hora de septiembre empieza a la 1:00 porque las 0:00 no existen.
 */
fun splitByDay(start: Long, end: Long, zone: ZoneId): List<Pair<Long, Long>> {
    if (end <= start) return emptyList()
    val out = ArrayList<Pair<Long, Long>>(1)
    var from = start
    var day = Instant.ofEpochMilli(start).atZone(zone).toLocalDate()
    while (from < end) {
        val next = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val to = minOf(end, next)
        out += day.toEpochDay() to (to - from)
        from = to
        day = day.plusDays(1)
    }
    return out
}

/** Día local (días desde 1970) de un momento. */
fun dayOf(at: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
