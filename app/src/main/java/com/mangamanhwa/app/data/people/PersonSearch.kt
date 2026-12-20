package com.mangamanhwa.app.data.people

import com.mangamanhwa.app.data.Manga
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.text.Normalizer

/**
 * M4: obras de una persona (autor o artista) fuera de la Biblioteca.
 *
 * Solo se pregunta a quien sabe buscar por persona: MangaDex (sus autores), MangaUpdates (sus fichas de
 * autor; solo datos, sin capítulos) y las fuentes de extensión que tienen un filtro de texto de autor o
 * artista. Ninguna es obligatoria: si una no está disponible, se buscan las demás y se dice. Nunca se
 * pregunta a todas las extensiones: solo a las fuentes que ya usa la Biblioteca, como mucho [MAX_SOURCES], de
 * [PARALLEL] en [PARALLEL] y con un tiempo máximo cada una. Lo que no se consultó se cuenta en la cobertura:
 * nunca se presenta como «todas sus obras».
 */
class PersonSearch(
    /** Personas de MangaDex con ese nombre (null: MangaDex no se usa). */
    private val mangaDexPeople: (suspend (String) -> List<Found>)? = null,
    /** Obras de una persona de MangaDex por su número. */
    private val mangaDexWorks: (suspend (String) -> List<Manga>)? = null,
    /** Personas de MangaUpdates con ese nombre. */
    private val muPeople: (suspend (String) -> List<Found>)? = null,
    /** Obras de una persona de MangaUpdates por su número. */
    private val muWorks: (suspend (String) -> List<MuWork>)? = null,
    /** Fuentes de extensión candidatas (las de la Biblioteca, las más usadas primero). */
    private val sources: suspend () -> List<SourceRef> = { emptyList() },
    /** Nombre del filtro de autor de la fuente (null: no tiene). */
    private val authorFilter: suspend (Long) -> String? = { null },
    /** Busca en la fuente con su filtro de autor relleno. */
    private val searchByAuthor: suspend (Long, String) -> List<Manga> = { _, _ -> emptyList() },
    private val timeoutMs: Long = 15_000,
) {
    data class Found(val id: String, val name: String)
    data class MuWork(val title: String, val year: Int?)
    data class SourceRef(val id: Long, val name: String)

    /** Una obra encontrada (agrupando la misma obra vista en varios sitios). */
    data class Work(
        val title: String,
        val coverUrl: String? = null,
        /** Dónde se vio: "MangaDex", "MangaUpdates", el nombre de la fuente... */
        val where: List<String>,
        /** Para abrir su ficha (MangaDex o extensión). Null: solo datos (MangaUpdates). */
        val openId: String? = null,
        val year: Int? = null,
        /** Papel de la persona en esta obra, si la fuente lo dice. */
        val role: CreditRole = CreditRole.UNKNOWN,
        /** De cuál de las personas con el mismo nombre es (solo si hay varias). */
        val who: String? = null,
    )

    data class Result(
        val works: List<Work>,
        /** Sitios donde se buscó y respondieron. */
        val searched: List<String>,
        /** Fuentes de la Biblioteca que no saben buscar por persona. */
        val noAuthorSearch: List<String>,
        /** Sitios que fallaron o no respondieron a tiempo. */
        val failed: List<String>,
        /** Fuentes de la Biblioteca que no se consultaron por el límite. */
        val notTried: Int,
        /** Sitios donde hay varias personas con ese nombre. */
        val homonyms: List<String>,
        /** Sitios que no se consultaron porque no están disponibles (p. ej. MangaUpdates desactivado). */
        val skipped: List<String> = emptyList(),
    )

    /**
     * Busca a la persona [name]. [personId] ("md:…", "mu:…") es su número en una fuente, si se conoce:
     * entonces se usa directamente y no se confunde con otra del mismo nombre. [exclude]: títulos ya
     * mostrados (las obras de la Biblioteca), que no se repiten.
     */
    suspend fun search(name: String, personId: String? = null, exclude: Set<String> = emptySet()): Result = coroutineScope {
        val clean = PersonNames.clean(name)
        val md = async { mangaDex(clean, personId) }
        val mu = async { mangaUpdates(clean, personId) }
        val ext = async { extensions(clean) }
        val parts = listOf(md.await(), mu.await()) + ext.await()
        val seen = exclude.map(::norm).toMutableSet()
        val merged = LinkedHashMap<String, Work>()
        parts.forEach { part ->
            part.works.forEach { w ->
                val key = norm(w.title)
                if (key.isEmpty() || key in seen) return@forEach
                val prev = merged[key]
                merged[key] = if (prev == null) w else prev.copy(
                    where = (prev.where + w.where).distinct(),
                    openId = prev.openId ?: w.openId,
                    coverUrl = prev.coverUrl ?: w.coverUrl,
                    year = prev.year ?: w.year,
                    role = if (prev.role == CreditRole.UNKNOWN) w.role else prev.role,
                )
            }
        }
        val extPart = parts.drop(2)
        Result(
            works = merged.values.toList(),
            searched = parts.filter { it.ok }.map { it.label },
            noAuthorSearch = extPart.filter { it.unsupported }.map { it.label },
            failed = parts.filter { it.failed }.map { it.label },
            notTried = extPart.firstOrNull()?.notTried ?: 0,
            homonyms = parts.filter { it.homonyms }.map { it.label },
            skipped = parts.filter { it.skipped }.map { it.label },
        )
    }

    private data class Part(
        val label: String,
        val works: List<Work> = emptyList(),
        val ok: Boolean = false,
        val failed: Boolean = false,
        val unsupported: Boolean = false,
        val homonyms: Boolean = false,
        val notTried: Int = 0,
        val skipped: Boolean = false,
    )

    private suspend fun mangaDex(name: String, personId: String?): Part {
        val people = mangaDexPeople ?: return Part("MangaDex", skipped = true)
        val works = mangaDexWorks ?: return Part("MangaDex", skipped = true)
        return guarded("MangaDex") {
            val ids = personId?.takeIf { it.startsWith("md:") }?.let { listOf(Found(it.removePrefix("md:"), name)) }
                ?: chosen(people(name), name)
            val homonyms = ids.size > 1
            val list = ids.flatMapIndexed { i, p ->
                works(p.id).map { m ->
                    Work(
                        title = m.title,
                        coverUrl = m.coverUrl,
                        where = listOf("MangaDex"),
                        openId = m.id,
                        year = m.year,
                        role = m.credits.firstOrNull { it.personId == "md:${p.id}" }?.role ?: CreditRole.UNKNOWN,
                        who = if (homonyms) "${p.name} (${i + 1} de ${ids.size})" else null,
                    )
                }
            }
            Part("MangaDex", list, ok = true, homonyms = homonyms)
        }
    }

    private suspend fun mangaUpdates(name: String, personId: String?): Part {
        val people = muPeople ?: return Part("MangaUpdates", skipped = true)
        val works = muWorks ?: return Part("MangaUpdates", skipped = true)
        return guarded("MangaUpdates") {
            val ids = personId?.takeIf { it.startsWith("mu:") }?.let { listOf(Found(it.removePrefix("mu:"), name)) }
                ?: chosen(people(name), name)
            val homonyms = ids.size > 1
            val list = ids.flatMapIndexed { i, p ->
                works(p.id).map { w ->
                    Work(w.title, where = listOf("MangaUpdates"), year = w.year, who = if (homonyms) "${p.name} (${i + 1} de ${ids.size})" else null)
                }
            }
            Part("MangaUpdates", list, ok = true, homonyms = homonyms)
        }
    }

    private suspend fun extensions(name: String): List<Part> {
        val all = runCatching { sources() }.getOrElse { if (it is CancellationException) throw it; emptyList() }
        if (all.isEmpty()) return emptyList()
        val tried = all.take(MAX_SOURCES)
        val gate = Semaphore(PARALLEL)
        val parts = coroutineScope {
            tried.map { src ->
                async {
                    gate.withPermit {
                        val filter = runCatching { withTimeoutOrNull(timeoutMs) { authorFilter(src.id) } }
                            .getOrElse { if (it is CancellationException) throw it; null }
                        if (filter == null) return@withPermit Part(src.name, unsupported = true)
                        guarded(src.name) {
                            val found = searchByAuthor(src.id, name)
                            Part(src.name, found.map { Work(it.title, it.coverUrl, listOf(src.name), it.id, it.year) }, ok = true)
                        }
                    }
                }
            }.awaitAll()
        }
        val rest = all.size - tried.size
        return if (rest > 0 && parts.isNotEmpty()) listOf(parts.first().copy(notTried = rest)) + parts.drop(1) else parts
    }

    /** Las personas que se llaman igual que [name] (si alguna coincide del todo, solo esas). */
    private fun chosen(found: List<Found>, name: String): List<Found> {
        val same = found.filter { PersonNames.same(it.name, name) }
        return (same.ifEmpty { found.take(1) }).take(MAX_HOMONYMS)
    }

    private suspend fun guarded(label: String, block: suspend () -> Part): Part = try {
        withTimeoutOrNull(timeoutMs) { block() } ?: Part(label, failed = true)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        Part(label, failed = true)
    }

    companion object {
        const val MAX_SOURCES = 6
        const val PARALLEL = 2
        const val MAX_HOMONYMS = 3
        private val MARKS = Regex("\\p{Mn}+")

        fun norm(title: String): String =
            Normalizer.normalize(title.lowercase(), Normalizer.Form.NFD).replace(MARKS, "").filter { it.isLetterOrDigit() }

        /** Nombre del filtro de texto de autor o artista de una fuente, si tiene. */
        private val AUTHOR_WORDS = Regex("(?i)autor|author|artist|artista|mangaka|escritor|writer")

        fun isAuthorFilterName(name: String): Boolean = AUTHOR_WORDS.containsMatchIn(name)
    }
}
