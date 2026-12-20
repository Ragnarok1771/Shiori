package com.mangamanhwa.app.data.mal

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import com.mangamanhwa.app.data.covers.CoverCompat
import com.mangamanhwa.app.ui.explore.normalizeTitle
import kotlinx.coroutines.flow.Flow
import java.text.Normalizer

// ---------------------------------------------------------------------------------------------
// M4 (complemento): identificar cada obra en MyAnimeList con todos sus títulos conocidos.
// Investigación del caso que lo motivó: docs/m4-vinculacion-myanimelist.md.
// ---------------------------------------------------------------------------------------------

/**
 * Los nombres alternativos que las webs ponen dentro de la descripción de la obra (las extensiones no tienen
 * un campo propio para ellos): «Nombres alternativos: A, B», «Alternative Name: A / B», «Otros nombres:»…
 * Solo se leen; la descripción y el título de la obra no se cambian.
 */
object AltTitleParser {
    private val LABEL = Regex(
        "^\\s*[*•·\\-–>]*\\s*\\**\\s*(?:nombres?\\s+alternativos?|t[ií]tulos?\\s+alternativos?|otros?\\s+(?:nombres?|t[ií]tulos?)|" +
            "tambi[eé]n\\s+conocid[oa]s?\\s+como|conocid[oa]\\s+como|alternative\\s+(?:names?|titles?)|alternate\\s+(?:names?|titles?)|" +
            "associated\\s+names?|alt\\.?\\s+(?:names?|titles?)|other\\s+(?:names?|titles?)|also\\s+known\\s+as|a\\.?k\\.?a\\.?|alias(?:es)?|" +
            "t[ií]tulo\\s+original|nombre\\s+original|original\\s+title|sin[oó]nimos?|synonyms?)\\s*\\**\\s*[:：]\\s*(.*)$",
        RegexOption.IGNORE_CASE,
    )
    private val STRONG_SEPARATORS = Regex("\\s*(?:;|\\||/|•|、|，|\\n)\\s*")
    private const val MAX = 15

    fun fromDescription(description: String?): List<String> {
        if (description.isNullOrBlank()) return emptyList()
        val lines = description.lines()
        val found = mutableListOf<String>()
        var i = 0
        while (i < lines.size) {
            val m = LABEL.find(lines[i])
            if (m != null) {
                var content = m.groupValues[1].trim()
                // La etiqueta sola en una línea y los nombres en la siguiente.
                if (content.isEmpty() && i + 1 < lines.size) {
                    content = lines[i + 1].trim()
                    i++
                }
                found += split(content)
            }
            i++
        }
        return found.distinctBy(::normalizeTitle).take(MAX)
    }

    internal fun split(content: String): List<String> {
        var parts = content.split(STRONG_SEPARATORS)
        // Sin otros separadores, la coma separa nombres («A, B, C»).
        if (parts.size == 1 && content.contains(", ")) parts = content.split(", ")
        return parts.map { it.trim().trim('"', '“', '”', '«', '»', '\'', '.', '*').trim() }
            .filter { p -> p.length in 2..150 && p.count { it.isLetterOrDigit() } >= 2 && "://" !in p }
    }
}

/**
 * Formas de comparar títulos (sin cambiar los originales):
 * - [exact]: sin mayúsculas, tildes, signos ni espacios («All-Master Necromancer» = «All Master Necromancer»).
 * - [loose]: además, sin artículos, con las palabras ordenadas y romanizaciones simplificadas
 *   («Maou» = «Maō» = «Mao»), para variaciones menores de escritura.
 * - [markers]: números, temporadas, partes, remakes y novelas: dos títulos con marcas distintas nunca son la
 *   misma obra aunque el resto coincida (así no se confunde una obra con su secuela o su remake).
 */
object TitleKeys {
    private val ARTICLES = setOf("the", "a", "an", "el", "la", "los", "las", "le", "les", "il", "lo", "der", "die", "das", "un", "una")
    private val ROMAN = mapOf("ii" to "2", "iii" to "3", "iv" to "4", "v" to "5", "vi" to "6", "vii" to "7", "viii" to "8", "ix" to "9", "x" to "10")
    private val ORDINALS = mapOf("second" to "2", "2nd" to "2", "third" to "3", "3rd" to "3", "fourth" to "4", "4th" to "4", "segunda" to "2", "tercera" to "3")
    private val MARK_WORDS = mapOf(
        "season" to "season", "temporada" to "season", "part" to "part", "parte" to "part",
        "remake" to "remake", "reboot" to "remake", "rebirth" to "rebirth",
        "gaiden" to "side", "side" to "side", "spinoff" to "side", "spin" to "side",
        "novel" to "novel", "novela" to "novel", "ln" to "novel", "wn" to "novel",
        "sequel" to "sequel", "prequel" to "prequel", "returns" to "returns", "zero" to "zero",
    )

    fun exact(title: String): String = normalizeTitle(title)

    private fun words(title: String): List<String> =
        Normalizer.normalize(title.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
            .split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

    private fun fold(word: String): String =
        if (word.all { it in 'a'..'z' }) word.replace("ou", "o").replace("oo", "o").replace("uu", "u").replace("aa", "a") else word

    fun loose(title: String): String =
        words(title).filter { it !in ARTICLES && it != "wo" && it != "o" }.map(::fold).sorted().joinToString("")

    fun markers(title: String): Set<String> {
        val out = HashSet<String>()
        words(title).forEach { w ->
            when {
                w.all(Char::isDigit) -> out += w.trimStart('0').ifEmpty { "0" }
                w in ROMAN && title.contains(Regex("(?i)\\b$w\\b")) && w != "v" && w != "x" -> out += ROMAN.getValue(w)
                w in ORDINALS -> out += ORDINALS.getValue(w)
                w in MARK_WORDS -> out += MARK_WORDS.getValue(w)
            }
        }
        return out
    }

    /** Títulos escritos en alfabeto latino (los que entiende la búsqueda por palabras de MyAnimeList). */
    fun isLatin(title: String): Boolean = title.any { it.isLetter() } && title.all { !it.isLetter() || it.code < 0x250 }
}

/** Qué se sabe de la obra de la Biblioteca para compararla con cada candidata. */
data class WorkFacts(
    val titles: List<String>,
    /** ko, ja, zh… (país de origen) si se sabe. */
    val origin: String? = null,
    val authors: List<String> = emptyList(),
    val year: Int? = null,
    /** Números de MyAnimeList que dan otros catálogos para esta obra (p. ej. MangaDex). */
    val externalIds: Set<Int> = emptySet(),
    /** Candidatas que el usuario ya dijo que no son esta obra: nunca se vuelven a proponer. */
    val rejected: Set<Int> = emptySet(),
)

enum class IdConfidence(val label: String) {
    /** Suficientemente fiable: se vincula sola. */
    HIGH("Coincidencia fiable"),
    /** Hay algo parecido pero dudoso (varias, datos que no cuadran): se pide confirmación. */
    MEDIUM("Hay que confirmarla"),
    /** Nada fiable: se deja sin vincular. */
    NONE("Sin coincidencias"),
}

data class IdCandidate(
    val entry: MalEntry,
    val score: Int,
    /** Por qué se cree que es (o no) la obra, en palabras. */
    val reasons: List<String>,
    val exactTitle: Boolean,
    val byExternalId: Boolean,
    val conflict: Boolean,
)

data class IdVerdict(
    val confidence: IdConfidence,
    val best: IdCandidate?,
    val candidates: List<IdCandidate>,
    val reason: String,
)

/**
 * Decide si alguna entrada de MyAnimeList es la obra, y con qué confianza. Coincidir en un nombre parecido
 * no basta: se miran también el formato (nunca una novela para un cómic), el país, los autores, el año,
 * los números que dan otros catálogos y las marcas de secuela o remake. Es preferible dejar una obra sin
 * vincular que vincularla mal.
 */
object IdentityScorer {
    fun evaluate(facts: WorkFacts, results: List<MalEntry>): IdVerdict {
        val exactKeys = facts.titles.map(TitleKeys::exact).filter { it.length >= 2 }.toSet()
        val looseByKey = facts.titles.filter { TitleKeys.loose(it).length >= 6 }.groupBy(TitleKeys::loose)
        var novelsOnly = false
        // Rechazadas por el usuario con el mismo título: no se proponen, pero la duda sigue (no se vincula sola otra).
        var rejectedExact = 0
        val candidates = results.distinctBy { it.id }.mapNotNull { entry ->
            val names = (listOf(entry.title) + entry.altTitles).filter { it.isNotBlank() }
            val exact = names.any { TitleKeys.exact(it) in exactKeys }
            if (entry.id in facts.rejected) {
                if (exact && !entry.isNovel) rejectedExact++
                return@mapNotNull null
            }
            val loose = !exact && names.any { n ->
                looseByKey[TitleKeys.loose(n)]?.any { mine -> TitleKeys.markers(mine) == TitleKeys.markers(n) } == true
            }
            val external = entry.id in facts.externalIds
            if (!exact && !loose && !external) return@mapNotNull null
            // Una novela (o algo que no es un cómic) nunca es la obra que se lee en Shiori.
            if (entry.isNovel || !CoverCompat.malAccepts(entry.mediaType)) {
                novelsOnly = true
                return@mapNotNull null
            }
            val reasons = mutableListOf<String>()
            var score = 0
            var conflict = false
            if (external) { score += 100; reasons += "Otro catálogo (MangaDex) la identifica con este número" }
            if (exact) { score += 40; reasons += "Coincide un título" } else if (loose) { score += 20; reasons += "Título casi igual" }
            when (WorkMatcher.authorsAgree(facts.authors, entry.authors)) {
                true -> { score += 30; reasons += "Mismos autores" }
                false -> { score -= 60; conflict = true; reasons += "Autores distintos" }
                null -> Unit
            }
            val origin = entry.originalLanguage
            if (facts.origin != null && origin != null) {
                if (key(facts.origin) == key(origin)) { score += 10; reasons += "Mismo formato" } else { score -= 40; conflict = true; reasons += "Otro formato (${entry.mediaType})" }
            }
            val year = entry.startYear
            if (facts.year != null && year != null) {
                if (kotlin.math.abs(facts.year - year) <= 2) { score += 5 } else { score -= 20; conflict = true; reasons += "Otro año ($year)" }
            }
            IdCandidate(entry, score, reasons, exact, external, conflict)
        }.sortedByDescending { it.score }

        if (candidates.isEmpty()) {
            return IdVerdict(
                IdConfidence.NONE, null, emptyList(),
                if (novelsOnly) "En MyAnimeList solo aparece una novela con ese título (no es la obra que lees)." else "No se encontró en MyAnimeList con ninguno de sus títulos.",
            )
        }
        // 1. Otro catálogo da su número y nada lo contradice.
        candidates.filter { it.byExternalId && !it.conflict }.singleOrNull()?.let {
            return IdVerdict(IdConfidence.HIGH, it, candidates, "MangaDex da su número de MyAnimeList y el título coincide.")
        }
        val clean = candidates.filter { it.exactTitle && !it.conflict }
        val otherExact = candidates.count { it.exactTitle } - clean.size
        // 2. Un único título exacto sin contradicciones (y ninguna otra con el mismo título).
        if (clean.size == 1 && otherExact == 0 && rejectedExact == 0) {
            return IdVerdict(IdConfidence.HIGH, clean.single(), candidates, "Coincide un título y nada lo contradice.")
        }
        // 3. Varias con el mismo título: si solo una tiene además los mismos autores, es esa.
        if (clean.size > 1) {
            clean.filter { "Mismos autores" in it.reasons }.singleOrNull()?.let {
                return IdVerdict(IdConfidence.HIGH, it, candidates, "Hay varias con el mismo título; solo esta tiene los mismos autores.")
            }
        }
        // 4. Título casi igual respaldado por los autores (y sin otras candidatas).
        val looseOk = candidates.filter { !it.exactTitle && !it.conflict && "Mismos autores" in it.reasons }
        if (clean.isEmpty() && otherExact == 0 && looseOk.size == 1 && candidates.size == 1) {
            return IdVerdict(IdConfidence.HIGH, looseOk.single(), candidates, "Título casi igual y mismos autores.")
        }
        val why = when {
            rejectedExact > 0 && clean.size == 1 -> "Descartaste otra con el mismo título: confirma si es esta."
            clean.size > 1 -> "Hay ${clean.size} obras con el mismo título en MyAnimeList."
            candidates.any { it.conflict } -> "El título coincide, pero hay datos que no cuadran (${candidates.first().reasons.filter { it.startsWith("Autores") || it.startsWith("Otro") }.joinToString(", ").ifEmpty { "otra candidata" }})."
            else -> "El título se parece, pero no es igual: confírmalo tú."
        }
        return IdVerdict(IdConfidence.MEDIUM, candidates.first(), candidates, why)
    }

    private fun key(lang: String) = if (lang.startsWith("zh")) "zh" else lang.substringBefore('-')
}

/** Resultado guardado de identificar una obra (para no repetir búsquedas y para la revisión). */
@Entity(tableName = "mal_identify")
data class MalIdentifyEntity(
    @PrimaryKey val workId: String,
    /** [IdStatus]. */
    val status: String,
    /** La vinculada (LINKED) o la mejor candidata (TO_CONFIRM). */
    val malId: Int = 0,
    val malTitle: String = "",
    /** Las candidatas razonables (números separados por «|»), la mejor primero. */
    val candidates: String = "",
    val reason: String = "",
    /** Los títulos con los que se buscó (normalizados y ordenados): si aparecen títulos nuevos, se vuelve a buscar. */
    val titlesKey: String = "",
    val checkedAt: Long,
    /** Números de MyAnimeList que el usuario rechazó para esta obra (separados por «|»). */
    val rejected: String = "",
) {
    val statusOf: IdStatus get() = IdStatus.entries.firstOrNull { it.name == status } ?: IdStatus.NOT_FOUND
    val candidateIds: List<Int> get() = candidates.split('|').mapNotNull { it.toIntOrNull() }
    val rejectedIds: Set<Int> get() = rejected.split('|').mapNotNull { it.toIntOrNull() }.toSet()
}

enum class IdStatus(val label: String) {
    LINKED("Vinculada"),
    TO_CONFIRM("Pendiente de confirmar"),
    NOT_FOUND("No encontrada"),
    ERROR("Error al buscar"),
}

@Dao
interface MalIdentifyDao {
    @Query("SELECT * FROM mal_identify WHERE workId = :workId")
    suspend fun get(workId: String): MalIdentifyEntity?

    @Query("SELECT * FROM mal_identify WHERE workId = :workId")
    fun observe(workId: String): Flow<MalIdentifyEntity?>

    @Query("SELECT * FROM mal_identify")
    suspend fun all(): List<MalIdentifyEntity>

    @Query("SELECT * FROM mal_identify")
    fun observeAll(): Flow<List<MalIdentifyEntity>>

    @Upsert
    suspend fun upsert(entity: MalIdentifyEntity)

    @Query("DELETE FROM mal_identify WHERE workId = :workId")
    suspend fun delete(workId: String)
}
