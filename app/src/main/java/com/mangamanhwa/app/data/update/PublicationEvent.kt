package com.mangamanhwa.app.data.update

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.serialization.Serializable

/**
 * Un capítulo nuevo detectado de una obra de la biblioteca (auditoría v1.0.74 §3), venga de donde
 * venga la detección (la revisión periódica, la manual o abrir la ficha). Uno por obra y capítulo de
 * la historia ([chapterKey]: las partes de un capítulo partido y otras traducciones son el mismo).
 * Estados: PENDING (detectado, sin avisar), QUEUED (M8: en el historial, esperando a salir), DELIVERED (avisado), SEEN (el usuario ya lo vio en la
 * ficha: no hace falta avisar), SKIPPED (avisos desactivados o sin permiso).
 */
@Serializable
@Entity(
    tableName = "publication_events",
    indices = [Index("workId"), Index("state")],
)
data class PublicationEventEntity(
    /** "workId|chapterKey". */
    @PrimaryKey val id: String,
    val workId: String,
    val title: String,
    val chapterKey: String,
    val chapterNumber: Double?,
    val publishedAt: Long?,
    val detectedAt: Long,
    /** PERIODIC, MANUAL o DETAIL. */
    val via: String,
    val state: String,
    val deliveredAt: Long?,
    /** Por qué no se avisó (avisos desactivados, sin permiso, obra no seguida, lo estabas leyendo...). */
    val note: String? = null,
    /** Se encontró primero en otra fuente vinculada (su nombre); null = en la fuente activa. */
    val foundIn: String? = null,
    /** M8: null = capítulo nuevo; [com.mangamanhwa.app.data.update.PublicationLog.KIND_GAP] = intermedio que faltaba. */
    val kind: String? = null,
)

@Dao
interface PublicationEventDao {
    @Query("SELECT * FROM publication_events WHERE id IN (:ids)")
    suspend fun byIds(ids: List<String>): List<PublicationEventEntity>

    @Query("SELECT * FROM publication_events WHERE state = :state ORDER BY detectedAt")
    suspend fun inState(state: String): List<PublicationEventEntity>

    @Query("SELECT * FROM publication_events WHERE workId = :workId AND state IN (:states) ORDER BY chapterNumber")
    suspend fun ofWork(workId: String, states: List<String>): List<PublicationEventEntity>

    @Query("SELECT * FROM publication_events ORDER BY detectedAt DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<PublicationEventEntity>

    @Upsert
    suspend fun upsertAll(events: List<PublicationEventEntity>)

    @Query("UPDATE publication_events SET state = :state WHERE workId = :workId AND state IN (:from)")
    suspend fun setStateForWork(workId: String, from: List<String>, state: String): Int

    /**
     * M8.1 §1.1: los capítulos [ids] («obra|clave») se leyeron. Pasa a visto desde cualquier estado sin leer, también si
     * no llegó a avisarse (sin permiso, silenciado o solo en el historial): en ese caso conserva por qué no se avisó.
     */
    @Query(
        "UPDATE publication_events SET state = 'SEEN', note = CASE WHEN state = 'SKIPPED' THEN note ELSE :note END " +
            "WHERE id IN (:ids) AND state IN ('PENDING', 'QUEUED', 'DELIVERED', 'SKIPPED')",
    )
    suspend fun markSeen(ids: List<String>, note: String?): Int

    /**
     * M9.1 §2.1: se borró del historial el aviso de estos capítulos sin leerlos. Dejan de estar «avisados sin ver» (no
     * vuelven a salir en otro aviso ni en «Leer»), pero no cuentan como leídos: el progreso no cambia y, si luego los
     * lees, pasan a vistos como cualquier otro.
     */
    @Query("UPDATE publication_events SET state = 'SKIPPED', note = :note WHERE id IN (:ids) AND state IN ('PENDING', 'QUEUED', 'DELIVERED')")
    suspend fun dismiss(ids: List<String>, note: String): Int

    /** Solo cambia los que siguen en [from]: un capítulo leído mientras se repartía (SEEN) no vuelve atrás. */
    @Query("UPDATE publication_events SET state = :state, deliveredAt = :at, note = :note WHERE id IN (:ids) AND state IN (:from)")
    suspend fun setState(ids: List<String>, from: List<String>, state: String, at: Long?, note: String? = null)

    @Query("SELECT * FROM publication_events WHERE workId = :workId ORDER BY detectedAt DESC LIMIT :limit")
    suspend fun latestOf(workId: String, limit: Int): List<PublicationEventEntity>

    @Query("SELECT * FROM publication_events")
    suspend fun all(): List<PublicationEventEntity>

    /** Limpieza de los ya resueltos y antiguos (no toca los pendientes). */
    @Query("DELETE FROM publication_events WHERE state NOT IN ('PENDING', 'QUEUED') AND detectedAt < :before")
    suspend fun pruneResolved(before: Long): Int
}
