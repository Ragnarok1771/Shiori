package com.mangamanhwa.app.data.mal

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction

/**
 * M4.4 §10: historial técnico de MyAnimeList de cada obra, solo en el móvil y acotado ([KEEP] por obra): identificaciones
 * automáticas, búsquedas manuales, vinculaciones, correcciones y rechazos, con los números evaluados y la regla o el motivo.
 * Sin respuestas completas del servicio ni datos de la cuenta. No va en las copias de seguridad.
 */
@Entity(tableName = "mal_history", indices = [Index("workId")])
data class MalHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val workId: String,
    val at: Long,
    /** [AUTO], [SEARCH], [LINK], [CORRECTION] o [REJECT]. */
    val kind: String,
    val malId: Int,
    val detail: String,
) {
    companion object {
        const val AUTO = "AUTO"
        const val SEARCH = "SEARCH"
        const val LINK = "LINK"
        const val CORRECTION = "CORRECTION"
        const val REJECT = "REJECT"
        const val KEEP = 12
        private const val MAX_DETAIL = 600

        fun label(kind: String) = when (kind) {
            AUTO -> "Identificación automática"
            SEARCH -> "Búsqueda que pediste"
            LINK -> "Vinculación"
            CORRECTION -> "Corrección manual"
            REJECT -> "Rechazo"
            else -> kind
        }

        fun of(workId: String, kind: String, malId: Int, detail: String, at: Long = System.currentTimeMillis()) =
            MalHistoryEntity(0, workId, at, kind, malId, com.mangamanhwa.app.data.extensions.ExtensionHealth.sanitize(detail).take(MAX_DETAIL))
    }
}

@Dao
interface MalHistoryDao {
    @Query("SELECT * FROM mal_history WHERE workId = :workId ORDER BY at DESC, id DESC")
    suspend fun of(workId: String): List<MalHistoryEntity>

    @Insert
    suspend fun insert(row: MalHistoryEntity)

    @Query("DELETE FROM mal_history WHERE workId = :workId AND id NOT IN (SELECT id FROM mal_history WHERE workId = :workId ORDER BY at DESC, id DESC LIMIT :keep)")
    suspend fun trim(workId: String, keep: Int)

    @Transaction
    suspend fun add(row: MalHistoryEntity) {
        insert(row)
        trim(row.workId, MalHistoryEntity.KEEP)
    }
}
