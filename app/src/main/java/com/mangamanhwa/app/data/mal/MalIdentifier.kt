package com.mangamanhwa.app.data.mal

import com.mangamanhwa.app.data.extensions.ExtIds
import com.mangamanhwa.app.data.MalIds
import com.mangamanhwa.app.data.MangaRepository
import com.mangamanhwa.app.data.local.AppDatabase
import com.mangamanhwa.app.data.works.TitleQueries
import com.mangamanhwa.app.data.works.WorkTitleEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * M4 (complemento): identifica una obra de la Biblioteca en el catálogo de MyAnimeList usando todos sus
 * títulos conocidos (el de la Biblioteca, los nombres alternativos de la fuente activa y de las fuentes
 * vinculadas, los de MangaDex y MangaUpdates, los guardados de MyAnimeList y tus alias).
 *
 * Identificar no es añadir a tu lista: aquí solo se guarda el número de MyAnimeList como parte de la
 * identidad de la obra (para sus metadatos, portada y estado de publicación). Lo que se envíe a tu lista
 * sigue las reglas de siempre de la sincronización (Ajustes › MyAnimeList). Nunca cambia la fuente de lectura,
 * el progreso, las descargas, las valoraciones, las reseñas, las colecciones ni tu estado de lectura.
 *
 * Una obra cada vez, con pausa entre peticiones, sin repetir búsquedas equivalentes y recordando el resultado
 * (una obra «no encontrada» no se vuelve a buscar en [RETRY_NOT_FOUND_MS] salvo que aparezcan títulos nuevos o
 * se pida a mano).
 */
class MalIdentifier(
    private val db: AppDatabase,
    private val repository: MangaRepository,
    private val search: suspend (String) -> List<MalEntry>,
    private val byId: suspend (Int) -> MalEntry?,
    private val spacingMs: Long = 350L,
    private val now: () -> Long = System::currentTimeMillis,
    private val online: () -> Boolean = { repository.isOnline() },
) {
    data class Outcome(
        val status: IdStatus,
        val verdict: IdVerdict? = null,
        /** La obra ya tenía su número de MyAnimeList (vinculada a mano o confirmada): no se buscó nada. */
        val alreadyLinked: Boolean = false,
        /** Se usó el resultado guardado (sin consultar MyAnimeList). */
        val cached: Boolean = false,
        val message: String = "",
        /** Peticiones a MyAnimeList hechas para esta obra. */
        val requests: Int = 0,
    )

    private val dao get() = db.malIdentifyDao()
    private val works get() = repository.works
    private val gate = Mutex()
    private val queryCache = LinkedHashMap<String, Pair<Long, List<MalEntry>>>()

    /** Peticiones de búsqueda hechas a MyAnimeList desde que se creó (para pruebas y medidas). */
    @Volatile var searches = 0
        private set

    fun observe(workId: String) = dao.observe(workId)

    /** Todos los títulos conocidos de la obra (sin repetir los equivalentes), el de la Biblioteca primero. */
    suspend fun knownTitles(workId: String, fetchDetails: Boolean = false): List<String> = facts(workId, fetchDetails)?.titles.orEmpty()

    private suspend fun facts(workId: String, fetchDetails: Boolean): WorkFacts? {
        val entry = db.libraryDao().get(workId) ?: return null
        val titles = mutableListOf(entry.title)
        val authors = mutableListOf<String>()
        val external = LinkedHashSet<Int>()
        var year: Int? = null
        titles += db.workTitleDao().of(workId).map { it.title }
        // La fuente activa (si no se tiene su ficha, se pide una vez: una sola petición a esa fuente).
        val source = entry.sourceId
        val active = source?.let { s ->
            repository.cachedManga(s) ?: if (fetchDetails && online()) {
                try {
                    repository.manga(s)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            } else {
                null
            }
        }
        active?.let { m ->
            titles += m.title
            titles += m.altTitles
            authors += m.authors
            year = m.year
            m.malId?.let { external += it }
        }
        if (source != null && ExtIds.isExt(source)) repository.extMeta.saved(source)?.malId?.let { external += it }
        // Las fuentes vinculadas (si ya se tiene su ficha) y los catálogos (MangaUpdates…).
        works.refs(workId).forEach { ref ->
            if (ref.ref == source) return@forEach
            repository.cachedManga(ref.ref)?.let { m -> titles += m.title; titles += m.altTitles; if (authors.isEmpty()) authors += m.authors }
        }
        db.externalMetaDao().of(workId).forEach { meta ->
            meta.title?.let { titles += it }
            titles += meta.altTitles.split('|')
            if (authors.isEmpty()) authors += meta.authors.split('|')
            if (year == null) year = meta.year
        }
        val clean = titles.map { it.trim() }.filter { it.count(Char::isLetterOrDigit) >= 2 }.distinctBy(TitleKeys::exact)
        val previous = dao.get(workId)
        val rejected = previous?.rejectedIds.orEmpty() +
            listOfNotNull(db.malLinkDao().get(workId)?.proposedMalId?.takeIf { it < 0 }?.let { -it })
        return WorkFacts(clean, entry.originalLanguage, authors.filter { it.isNotBlank() }.distinct(), year, external, rejected)
    }

    /** Guarda como títulos de la obra los que se descubrieron (para buscarla en la Biblioteca y la próxima vez). */
    private suspend fun rememberTitles(workId: String, titles: List<String>, kind: String) {
        val entry = db.libraryDao().get(workId) ?: return
        val known = db.workTitleDao().of(workId).map { it.norm }.toSet() + TitleQueries.norm(entry.title)
        val at = now()
        val fresh = titles.filter { it.isNotBlank() }.distinctBy(TitleQueries::norm)
            .filter { TitleQueries.norm(it).isNotEmpty() && TitleQueries.norm(it) !in known }
            .take(MAX_SAVED_TITLES)
            .map { WorkTitleEntity(workId, TitleQueries.norm(it), it, kind, at) }
        if (fresh.isNotEmpty()) db.workTitleDao().upsertAll(fresh)
    }

    private fun titlesKey(titles: List<String>) =
        titles.map(TitleKeys::exact).filter { it.isNotEmpty() }.toSortedSet().joinToString("|").let { "${it.length}:${it.hashCode()}" }

    /**
     * Identifica [workId] (una obra de la Biblioteca). [force]: buscar aunque ya se buscara hace poco con los
     * mismos títulos (botones «Volver a buscar coincidencias» y «Revisar vinculaciones»). Una obra que ya tiene
     * su número de MyAnimeList no se toca nunca.
     */
    suspend fun identify(workId: String, force: Boolean = false, fetchDetails: Boolean = true): Outcome = gate.withLock {
        works.malRef(workId)?.let { return@withLock Outcome(IdStatus.LINKED, alreadyLinked = true, message = "Ya estaba vinculada.") }
        val facts = facts(workId, fetchDetails) ?: return@withLock Outcome(IdStatus.NOT_FOUND, message = "No está en la Biblioteca.")
        rememberTitles(workId, facts.titles.drop(1), WorkTitleEntity.PROVIDER)
        val key = titlesKey(facts.titles)
        val previous = dao.get(workId)
        if (!force && previous != null && previous.titlesKey == key) {
            val age = now() - previous.checkedAt
            val fresh = when (previous.statusOf) {
                IdStatus.NOT_FOUND -> age < RETRY_NOT_FOUND_MS
                IdStatus.TO_CONFIRM -> true
                IdStatus.ERROR -> age < RETRY_ERROR_MS
                IdStatus.LINKED -> false
            }
            if (fresh) return@withLock Outcome(previous.statusOf, cached = true, message = previous.reason)
        }
        if (!online()) {
            return@withLock fail(workId, previous, key, "Error de conexión: no hay internet. Se intentará más tarde.")
        }
        var requests = 0
        var titles = facts.titles
        val external = LinkedHashSet(facts.externalIds)
        // MangaDex: de un título (en cualquier idioma) a su número de MyAnimeList, y más títulos.
        if (external.isEmpty()) {
            val md = try {
                repository.findOnMangaDexByTitle(ordered(titles), maxQueries = MAX_MANGADEX_QUERIES)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            md?.let { found ->
                found.manga.malId?.let { external += it }
                val more = listOf(found.manga.title) + found.manga.altTitles + found.spanishTitles
                rememberTitles(workId, more, WorkTitleEntity.PROVIDER)
                titles = (titles + more).distinctBy(TitleKeys::exact)
            }
        }
        val current = facts.copy(titles = titles, externalIds = external)
        val results = LinkedHashMap<Int, MalEntry>()
        var verdict = IdentityScorer.evaluate(current, emptyList())
        var error: String? = null
        try {
            for (id in external.take(2)) {
                if (id in current.rejected) continue
                // Revisión de código (auditoría M4): un número que MyAnimeList ya no tiene (borrado o fusionado: 404)
                // no debe impedir la búsqueda por títulos; antes la cortaba y la obra quedaba «con error» para siempre.
                try {
                    byId(id)?.let { results[it.id] = it }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
                requests++
                delay(spacingMs)
            }
            verdict = IdentityScorer.evaluate(current, results.values.toList())
            if (verdict.confidence != IdConfidence.HIGH) {
                val queries = TitleQueries.plan(ordered(titles), max = MAX_QUERIES, perTitle = 1).filter { it.trim().length >= 3 }
                for (q in queries) {
                    // Un reintento pedido por el usuario ([force]) pregunta de verdad, aunque la consulta esté en caché.
                    val found = (if (force) null else cachedSearch(q)) ?: try {
                        search(q).also {
                            searches++
                            requests++
                            remember(q, it)
                            delay(spacingMs)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (results.isEmpty()) error = failure(e)
                        break
                    }
                    found.forEach { results.putIfAbsent(it.id, it) }
                    verdict = IdentityScorer.evaluate(current, results.values.toList())
                    if (verdict.confidence == IdConfidence.HIGH) break
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (results.isEmpty()) error = failure(e)
        }
        if (error != null && verdict.confidence == IdConfidence.NONE) {
            return@withLock fail(workId, previous, key, error!!).copy(requests = requests)
        }
        val at = now()
        // La clave con los títulos ya guardados (también los que se acaban de aprender de MangaDex): así la próxima
        // vez coincide y se respeta la espera de 7 días (antes se calculaba con los de antes y nunca coincidía).
        val finalKey = facts(workId, fetchDetails = false)?.titles?.let(::titlesKey) ?: key
        val record = when (verdict.confidence) {
            IdConfidence.HIGH -> {
                val entry = verdict.best!!.entry
                link(workId, entry, prefer = false)
                MalIdentifyEntity(workId, IdStatus.LINKED.name, entry.id, entry.title, entry.id.toString(), verdict.reason, finalKey, at, previous?.rejected.orEmpty())
            }
            IdConfidence.MEDIUM -> MalIdentifyEntity(
                workId, IdStatus.TO_CONFIRM.name, verdict.best!!.entry.id, verdict.best.entry.title,
                verdict.candidates.take(MAX_CANDIDATES).joinToString("|") { it.entry.id.toString() }, verdict.reason, finalKey, at, previous?.rejected.orEmpty(),
            )
            IdConfidence.NONE -> MalIdentifyEntity(workId, IdStatus.NOT_FOUND.name, 0, "", "", verdict.reason, finalKey, at, previous?.rejected.orEmpty())
        }
        dao.upsert(record)
        Outcome(record.statusOf, verdict, message = verdict.reason, requests = requests)
    }

    /** Una consulta fallida (no es «sin coincidencias»): sin conexión o el servicio no responde ahora. */
    private fun failure(e: Exception): String = when (e) {
        is java.net.UnknownHostException, is java.net.ConnectException, is java.net.SocketTimeoutException ->
            "Error de conexión: no se pudo llegar a MyAnimeList. Se intentará más tarde."
        else -> "Servicio temporalmente no disponible: ${e.message ?: "MyAnimeList no respondió."}"
    }

    private suspend fun fail(workId: String, previous: MalIdentifyEntity?, key: String, message: String): Outcome {
        // Un error no borra lo que ya se sabía (p. ej. una candidata por confirmar).
        if (previous == null || previous.statusOf == IdStatus.ERROR || previous.statusOf == IdStatus.NOT_FOUND) {
            dao.upsert(
                MalIdentifyEntity(workId, IdStatus.ERROR.name, 0, "", "", message, key, now(), previous?.rejected.orEmpty()),
            )
        }
        return Outcome(IdStatus.ERROR, message = message)
    }

    /** Los títulos en alfabeto latino primero (MyAnimeList busca por palabras), el de la Biblioteca el primero. */
    private fun ordered(titles: List<String>): List<String> {
        val (latin, other) = titles.partition(TitleKeys::isLatin)
        return latin + other
    }

    private fun cachedSearch(q: String): List<MalEntry>? = synchronized(queryCache) {
        val k = TitleQueries.simple(q)
        queryCache[k]?.takeIf { now() - it.first < QUERY_CACHE_MS }?.second
    }

    private fun remember(q: String, results: List<MalEntry>) = synchronized(queryCache) {
        queryCache[TitleQueries.simple(q)] = now() to results
        while (queryCache.size > 200) queryCache.remove(queryCache.keys.first())
    }

    /**
     * La obra es [entry]: su número pasa a la identidad de la obra (sin tocar tu lista de MyAnimeList) y sus
     * títulos se guardan. Después se aprovechan sus metadatos públicos (estado de publicación, portada si la
     * que tiene no sirve).
     */
    private suspend fun link(workId: String, entry: MalEntry, prefer: Boolean) {
        works.attach(workId, MalIds.of(entry.id), prefer = prefer)
        rememberTitles(workId, listOf(entry.title) + entry.altTitles, WorkTitleEntity.MAL)
        rememberPeople(workId, entry)
        runCatching { repository.malMeta.get(entry.id) }.onFailure { if (it is CancellationException) throw it }
        runCatching { repository.covers.resolve(workId) }.onFailure { if (it is CancellationException) throw it }
    }

    /** El usuario confirma que [entry] es la obra (en la revisión o en la ficha). */
    suspend fun confirm(workId: String, entry: MalEntry) = gate.withLock {
        link(workId, entry, prefer = true)
        val previous = dao.get(workId)
        dao.upsert(
            MalIdentifyEntity(workId, IdStatus.LINKED.name, entry.id, entry.title, entry.id.toString(), "Confirmada por ti.", previous?.titlesKey.orEmpty(), now(), previous?.rejected.orEmpty()),
        )
    }

    /** M4: los autores de MyAnimeList (con su papel) para buscar y filtrar por autor. */
    private suspend fun rememberPeople(workId: String, entry: MalEntry) {
        val credits = entry.credits.ifEmpty { entry.authors.map { com.mangamanhwa.app.data.people.Credit(it) } }
        runCatching { repository.people.save(workId, com.mangamanhwa.app.data.people.WorkPersonEntity.SOURCE_MAL, credits) }
            .onFailure { if (it is CancellationException) throw it }
    }

    /** Vinculada a mano (búsqueda por título, número o enlace): se registra como confirmada, sin consultar nada. */
    suspend fun markLinked(workId: String, entry: MalEntry) = gate.withLock {
        rememberPeople(workId, entry)
        val previous = dao.get(workId)
        dao.upsert(
            MalIdentifyEntity(workId, IdStatus.LINKED.name, entry.id, entry.title, entry.id.toString(), "Vinculada por ti.", previous?.titlesKey.orEmpty(), now(), previous?.rejected.orEmpty()),
        )
    }

    /** No es esta: no se vuelve a proponer (pasa a la siguiente candidata, si la hay). */
    suspend fun reject(workId: String, malId: Int) = gate.withLock {
        val previous = dao.get(workId)
        val rejected = (previous?.rejectedIds.orEmpty() + malId)
        val left = previous?.candidateIds.orEmpty().filter { it !in rejected }
        // El título de la siguiente candidata, para preguntar «¿Es «…»?» (antes quedaba vacío: «¿Es «»?»).
        val nextTitle = left.firstOrNull()?.let { id ->
            try {
                byId(id)?.title
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }.orEmpty()
        dao.upsert(
            MalIdentifyEntity(
                workId,
                if (left.isEmpty()) IdStatus.NOT_FOUND.name else IdStatus.TO_CONFIRM.name,
                left.firstOrNull() ?: 0, nextTitle, left.joinToString("|"),
                if (left.isEmpty()) "Rechazaste la candidata; no hay otras." else "Rechazaste una candidata; quedan otras por revisar.",
                previous?.titlesKey.orEmpty(), now(), rejected.joinToString("|"),
            ),
        )
    }

    companion object {
        const val RETRY_NOT_FOUND_MS = 7 * 24 * 60 * 60 * 1000L
        const val RETRY_ERROR_MS = 60 * 60 * 1000L
        private const val QUERY_CACHE_MS = 30 * 60 * 1000L
        /** Búsquedas de texto en MyAnimeList por obra (títulos distintos, sin repetir equivalentes). */
        const val MAX_QUERIES = 4
        private const val MAX_MANGADEX_QUERIES = 2
        private const val MAX_CANDIDATES = 5
        private const val MAX_SAVED_TITLES = 20
    }
}
