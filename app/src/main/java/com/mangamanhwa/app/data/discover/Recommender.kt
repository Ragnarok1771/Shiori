package com.mangamanhwa.app.data.discover

import com.mangamanhwa.app.data.ComicKind
import com.mangamanhwa.app.data.Manga
import com.mangamanhwa.app.data.ReadingStatus
import com.mangamanhwa.app.data.local.LibraryEntity

/**
 * M5 §4.3: Descubrir. Todo se calcula en el móvil con lo que ya hay en tu Biblioteca (géneros, notas, formatos, lo
 * último que leíste): sin servidores, cuentas ni inteligencia artificial externa. Con eso se hacen unas pocas búsquedas
 * en MangaDex (como mucho [MAX_QUERIES] por actualización) y se reparten en grupos, cada uno con el motivo a la vista.
 */
enum class RecKind { LIKED, RECENT, GENRES, FORMAT, START }

/** Un grupo de recomendaciones con su motivo («Porque te gustó…»). */
data class RecGroup(val kind: RecKind, val reason: String, val items: List<Manga>)

/** Lo que tu Biblioteca dice de tus gustos. Los géneros van como los escribe la fuente (se comparan sin tildes). */
data class Taste(
    /** De más a menos peso. */
    val genres: List<String>,
    /** Las obras que mejor valoraste (o terminaste): título y géneros. */
    val liked: List<Pair<String, List<String>>>,
    /** Géneros de lo último que leíste, de más a menos repetidos. */
    val recentGenres: List<String>,
    /** Formatos, de más a menos (los que elegiste primero). */
    val formats: List<ComicKind>,
    /** Biblioteca vacía: se empieza por lo que elegiste (o por lo más valorado). */
    val isNew: Boolean,
)

object Recommender {
    const val MAX_QUERIES = 4
    /** Cuántas obras como mucho en cada grupo (para que haya variedad). */
    const val PER_GROUP = 12
    /** Desde esta nota (de 10) una obra cuenta como «te gustó». */
    const val LIKED_SCORE = 7.5

    /**
     * [scores]: tu nota de cada obra (por su número en Shiori); [recent]: obras leídas, de la más reciente a la más
     * antigua; [chosenFormats] y [chosenGenres]: lo que elegiste en «Tus gustos» (cuentan más que lo deducido).
     */
    fun taste(
        library: List<LibraryEntity>,
        scores: Map<String, Double>,
        recent: List<String>,
        chosenFormats: Set<ComicKind> = emptySet(),
        chosenGenres: List<String> = emptyList(),
    ): Taste {
        val weights = HashMap<String, Double>()
        val names = HashMap<String, String>()
        fun add(genre: String, w: Double) {
            val k = key(genre)
            if (k.isEmpty()) return
            names.putIfAbsent(k, genre.trim())
            weights[k] = (weights[k] ?: 0.0) + w
        }
        library.forEach { e ->
            val status = ReadingStatus.from(e.status)
            val score = scores[e.mangaId]
            // Lo que abandonaste cuenta en contra; lo que valoraste bien o terminaste, a favor.
            val w = when {
                status == ReadingStatus.DROPPED -> -0.5
                score != null && score >= LIKED_SCORE -> 3.0
                score != null && score < 5.0 -> 0.0
                status == ReadingStatus.COMPLETED || status == ReadingStatus.READING -> 1.5
                else -> 1.0
            }
            e.genreList.distinctBy(::key).forEach { add(it, w) }
        }
        chosenGenres.forEach { add(it, 4.0) }
        val genres = weights.entries.filter { it.value > 0 }.sortedWith(compareByDescending<Map.Entry<String, Double>> { it.value }.thenBy { it.key })
            .map { names.getValue(it.key) }
        val liked = library.filter { (scores[it.mangaId] ?: 0.0) >= LIKED_SCORE && it.genreList.isNotEmpty() }
            .sortedWith(compareByDescending<LibraryEntity> { scores[it.mangaId] ?: 0.0 }.thenByDescending { it.updatedAt })
            .ifEmpty {
                library.filter { ReadingStatus.from(it.status) == ReadingStatus.COMPLETED && it.genreList.isNotEmpty() && (scores[it.mangaId] ?: 10.0) >= 5.0 }
                    .sortedByDescending { it.updatedAt }
            }
            .take(2).map { it.title to it.genreList }
        val byId = library.associateBy { it.mangaId }
        val recentGenres = recent.mapNotNull { byId[it] }.take(3).flatMap { e -> e.genreList.distinctBy(::key) }
            .groupingBy(::key).eachCount().entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .map { names[it.key] ?: it.key }
        val origin = library.mapNotNull { kindOf(it.originalLanguage) }.groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }.map { it.key }
        val formats = (chosenFormats.sortedBy { it.ordinal } + origin).distinct()
        return Taste(genres, liked, recentGenres, formats, library.isEmpty())
    }

    /**
     * Junta los grupos sin repetir obras (ni entre grupos), sin las que no deben salir ([excluded]: las que ya tienes,
     * las que ocultaste…) y con [PER_GROUP] como mucho en cada uno. Los grupos que se quedan vacíos no se muestran.
     */
    fun mix(groups: List<RecGroup>, excluded: (Manga) -> Boolean): List<RecGroup> {
        val seen = HashSet<String>()
        val titles = HashSet<String>()
        return groups.map { g ->
            g.copy(items = g.items.filter { m ->
                !excluded(m) && seen.add(m.id) && titles.add(key(m.title))
            }.take(PER_GROUP))
        }.filter { it.items.isNotEmpty() }
    }

    fun formatLabel(kind: ComicKind): String = when (kind) {
        ComicKind.MANGA -> "mangas"
        ComicKind.MANHWA -> "manhwas"
        ComicKind.MANHUA -> "manhuas"
        ComicKind.ALL -> "obras"
    }

    fun kindOf(language: String?): ComicKind? = when {
        language == null -> null
        language.startsWith("ja") -> ComicKind.MANGA
        language.startsWith("ko") -> ComicKind.MANHWA
        language.startsWith("zh") -> ComicKind.MANHUA
        else -> null
    }

    /** Nombre comparable: minúsculas y sin tildes («Acción» = «accion»). */
    fun key(name: String): String =
        java.text.Normalizer.normalize(name.trim().lowercase(), java.text.Normalizer.Form.NFD).replace(ACCENTS, "")

    private val ACCENTS = Regex("\\p{Mn}+")
}
