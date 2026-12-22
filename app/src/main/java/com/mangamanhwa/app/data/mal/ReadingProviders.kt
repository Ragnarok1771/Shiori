package com.mangamanhwa.app.data.mal

import com.mangamanhwa.app.data.Chapter
import com.mangamanhwa.app.data.ComicKind
import com.mangamanhwa.app.data.ContentPrefs
import com.mangamanhwa.app.data.Manga
import com.mangamanhwa.app.data.MangaRepository
import com.mangamanhwa.app.data.MdLookup
import com.mangamanhwa.app.data.SortOrder
import com.mangamanhwa.app.data.extensions.ExtIds
import com.mangamanhwa.app.data.extensions.SourceInfo
import com.mangamanhwa.app.ui.explore.normalizeTitle
import kotlinx.coroutines.CancellationException
import java.text.Normalizer

/**
 * Dónde se puede leer una obra (MangaDex y las extensiones instaladas), visto desde MyAnimeList.
 * MyAnimeList solo dice qué obra es y cómo va el usuario; estos proveedores dan los capítulos.
 */
interface ReadingProviders {
    /** Obras de MangaDex con capítulos en español que encajan con el título. */
    suspend fun mangaDexSearch(title: String): List<Manga>

    /**
     * ¿Tienen capítulos en español que se puedan leer? Las que no se pudieron comprobar no salen
     * (se guarda unos días, así que repetirlo no vuelve a preguntar).
     */
    suspend fun mangaDexReadable(ids: List<String>): Map<String, Boolean>

    /** La obra en todo MangaDex (aunque no tenga capítulos en español), con sus títulos en español. */
    suspend fun mangaDexLookup(titles: List<String>): MdLookup?

    /**
     * Obras de todo MangaDex cuyo título (en cualquier idioma, también en español) se parece al
     * texto, por relevancia; vacío si falló. Sirve para pasar de un título en español a su número de
     * MyAnimeList o a su título en inglés.
     */
    suspend fun mangaDexTitles(query: String): List<MdLookup> = emptyList()

    /** M4.1: como [mangaDexTitles], pero un fallo de MangaDex se avisa (la identificación queda incompleta, no «sin coincidencias»). */
    suspend fun mangaDexTitlesOrFail(query: String): List<MdLookup> = mangaDexTitles(query)

    /** Fuentes de las extensiones, primero las más usadas (sin las +18 si no están permitidas). */
    suspend fun extensionSources(): List<SourceInfo>

    /** Busca en varias fuentes a la vez; null en las que fallaron o tardaron demasiado. */
    suspend fun searchSources(sources: List<SourceInfo>, query: String): List<Pair<SourceInfo, List<Manga>?>>

    /** Ficha completa de una obra de extensión (para comparar autores); null si falló. */
    suspend fun details(manga: Manga): Manga?

    /** Los capítulos que se pueden leer de verdad (en español); null si no se pudo comprobar. */
    suspend fun chapters(manga: Manga): List<Chapter>?
}

/** Los proveedores reales, a través del repositorio. */
class RepositoryProviders(private val repository: MangaRepository) : ReadingProviders {
    override suspend fun mangaDexSearch(title: String): List<Manga> =
        // Es la lista del propio usuario: se busca en todas las clasificaciones (el filtro +18 es para descubrir).
        repository.search(title, emptySet(), ComicKind.ALL, SortOrder.POPULAR, offset = 0, ratings = ContentPrefs.ALL_RATINGS).items

    override suspend fun mangaDexReadable(ids: List<String>): Map<String, Boolean> =
        quiet { repository.readability(ids).mapValues { it.value.hasChapters } }.orEmpty()

    override suspend fun mangaDexLookup(titles: List<String>): MdLookup? = quiet { repository.findOnMangaDexByTitle(titles) }

    override suspend fun mangaDexTitles(query: String): List<MdLookup> = quiet { repository.lookupOnMangaDex(query) }.orEmpty()

    override suspend fun mangaDexTitlesOrFail(query: String): List<MdLookup> = repository.lookupOnMangaDex(query, limit = 10)

    override suspend fun extensionSources(): List<SourceInfo> = quiet { repository.extensionSourcesByUse() }.orEmpty()

    override suspend fun searchSources(sources: List<SourceInfo>, query: String) =
        repository.searchSources(sources, query, perSourceMs = 10_000)

    override suspend fun details(manga: Manga): Manga? = quiet {
        if (ExtIds.isExt(manga.id)) repository.extensions.remember(manga)
        repository.manga(manga.id)
    }

    override suspend fun chapters(manga: Manga): List<Chapter>? = quiet {
        if (ExtIds.isExt(manga.id)) repository.extensions.remember(manga)
        repository.chapters(manga.id)
    }

    private inline fun <T> quiet(block: () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}

/** Reglas para decidir si dos fichas son la misma obra (sin confundir obras con nombres parecidos). */
object WorkMatcher {
    /** Títulos normalizados ("Mi Bias, toma el último tren" -> "mibiastomaelultimotren"). */
    fun names(titles: List<String>): Set<String> = titles.map(::normalizeTitle).filter { it.length >= 2 }.toSet()

    /** El título coincide exactamente (sin mayúsculas, tildes ni signos) con alguno conocido. */
    fun sameTitle(manga: Manga, names: Set<String>): Boolean =
        (listOf(manga.title) + manga.altTitles).any { normalizeTitle(it) in names }

    /**
     * Los autores no se contradicen: si las dos fichas los dicen, alguno debe coincidir (basta una
     * parte del nombre, porque se escriben distinto: "Lee Hyun-min" / "Yi Hyeon-min").
     */
    fun sameAuthors(a: List<String>, b: List<String>): Boolean {
        val left = tokens(a)
        val right = tokens(b)
        if (left.isEmpty() || right.isEmpty()) return true
        return left.any { it in right }
    }

    /**
     * M4: true si las dos fichas dan autores y alguno coincide; false si los dan y ninguno coincide; null si
     * alguna no los da (no se sabe). M4.4 §4.2: «coincide» es un nombre completo igual ([authorsStrong]); compartir solo
     * una parte (un apellido frecuente, «Kim», «Lee») ya no vale como «mismos autores»: queda como desconocido (puede ser
     * otra romanización), y sin ninguna parte en común son autores distintos.
     */
    fun authorsAgree(a: List<String>, b: List<String>): Boolean? {
        val left = tokens(a)
        val right = tokens(b)
        if (left.isEmpty() || right.isEmpty()) return null
        if (authorsStrong(a, b)) return true
        return if (left.any { it in right }) null else false
    }

    /**
     * M4.2: coincidencia fuerte de autores: un nombre completo igual, en cualquier orden o junto («Kim Jihoon» =
     * «Jihoon Kim» = «Kim Ji-hoon»). Un apellido compartido («Kim», «Lee») no basta. M4.4 §4.2: se comparan las partes
     * del nombre en orden (antes se ordenaban sus letras y dos nombres distintos con las mismas letras, «Lee Min» y
     * «Mil Nee», contaban como el mismo).
     */
    fun authorsStrong(a: List<String>, b: List<String>): Boolean {
        val left = a.flatMapTo(HashSet(), ::wholeForms)
        return b.any { name -> wholeForms(name).any { it in left } }
    }

    /** El nombre entero junto, con sus partes en cada orden posible (nombre y apellido se escriben en los dos órdenes). */
    private fun wholeForms(name: String): Set<String> {
        val parts = Normalizer.normalize(name.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
            .split(Regex("[^\\p{L}\\p{N}]+")).filter { p -> p.isNotEmpty() && p !in NOT_NAMES }
        val whole = parts.joinToString("")
        if (parts.isEmpty() || parts.size > 4 || whole.length < 5 || !whole.all { it in 'a'..'z' || it in '0'..'9' }) return emptySet()
        fun orders(rest: List<String>): List<List<String>> =
            if (rest.size <= 1) listOf(rest) else rest.indices.flatMap { i -> orders(rest.filterIndexed { j, _ -> j != i }).map { listOf(rest[i]) + it } }
        return orders(parts).mapTo(HashSet()) { it.joinToString("") }
    }

    /**
     * Partes de los nombres en alfabeto latino (un nombre en coreano y su romanización no se pueden
     * comparar), sin palabras que no son nombres ("Studio", "Desconocido"…).
     */
    private fun tokens(names: List<String>): Set<String> = names.flatMap { name ->
        val parts = Normalizer.normalize(name.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
            .split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
        // M4.2: también el nombre junto («Chu-Gong» = «Chugong», «Kim Ji Hoon» = «Kim Jihoon» en otra web).
        parts + parts.joinToString("") + (if (parts.size > 2) listOf(parts.drop(1).joinToString("")) else emptyList())
    }.filter { t -> t.length >= 3 && t.all { it in 'a'..'z' || it in '0'..'9' } && t !in NOT_NAMES }.toSet()

    private val NOT_NAMES = setOf(
        "studio", "studios", "desconocido", "unknown", "autor", "author", "artist", "artista",
        "original", "story", "art", "webtoon", "comics", "comic", "the", "and",
    )
}
