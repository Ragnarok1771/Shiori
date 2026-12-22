package com.mangamanhwa.app.data.mal

import com.mangamanhwa.app.data.Manga
import com.mangamanhwa.app.data.MalIds
import com.mangamanhwa.app.data.MangaRepository
import com.mangamanhwa.app.data.WorkFormat
import com.mangamanhwa.app.data.extensions.ExtIds
import com.mangamanhwa.app.data.local.AppDatabase
import com.mangamanhwa.app.data.meta.CatalogMatcher
import com.mangamanhwa.app.data.meta.CatalogQuery
import com.mangamanhwa.app.data.people.WorkPersonEntity
import com.mangamanhwa.app.data.calendar.Confidence
import com.mangamanhwa.app.data.works.RefKind
import com.mangamanhwa.app.data.works.TitleQueries
import com.mangamanhwa.app.data.works.WorkTitleEntity
import com.mangamanhwa.app.data.works.WorkTitleRefEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Identifica una obra de la Biblioteca en el catálogo de MyAnimeList con todos sus títulos conocidos (M4; motor
 * rehecho en M4.1 tras la revisión en el teléfono: 41 obras sin vincular y ninguna encontrada).
 *
 * Por orden (M4.1 §2.3):
 * 1. Reúne los títulos: el de la Biblioteca, los guardados, los de la **ficha completa** de la fuente activa y de
 *    las vinculadas (los nombres alternativos que las webs ponen en la descripción; un resultado de búsqueda en
 *    caché no basta: no trae la descripción), los de MangaDex y MangaUpdates ya guardados y tus alias.
 * 2. Números de MyAnimeList que ya dan otros catálogos (MangaDex, la extensión).
 * 3. Puentes: MangaDex y MangaUpdates buscan en todos los idiomas (también en español) y devuelven los títulos en
 *    inglés, originales y romanizados, y MangaDex además el número de MyAnimeList.
 * 4. MyAnimeList por texto, con los títulos en inglés, romanizados y originales antes que los traducidos al
 *    español (MyAnimeList casi nunca los tiene), y luego sus variantes.
 * 5. Si hay dudas, deja candidatas para que elijas; nunca vincula una dudosa.
 *
 * Con límites por intento ([Budget]) y pausa entre peticiones. Si se acaban antes de probar todos los títulos, la
 * búsqueda queda **incompleta** (no «sin coincidencias») y el siguiente intento sigue por los títulos pendientes.
 * Un error de conexión o del servicio tampoco se da nunca por «sin coincidencias».
 *
 * Identificar no es añadir a tu lista: solo se guarda el número de MyAnimeList como parte de la identidad de la
 * obra. Nunca cambia la fuente de lectura, el progreso, las descargas, las valoraciones, las reseñas, las
 * colecciones ni tu estado de lectura, ni envía nada a MyAnimeList.
 */
class MalIdentifier(
    private val db: AppDatabase,
    private val repository: MangaRepository,
    /** Una página de resultados (desde el desplazamiento dado) y si hay más. */
    private val search: suspend (String, Int) -> Pair<List<MalEntry>, Boolean>,
    private val byId: suspend (Int) -> MalEntry?,
    private val spacingMs: Long = 350L,
    private val now: () -> Long = System::currentTimeMillis,
    private val online: () -> Boolean = { repository.isOnline() },
    /** Búsqueda por título en todo MangaDex (en cualquier idioma); un fallo lanza error. */
    private val mangaDex: suspend (String) -> List<com.mangamanhwa.app.data.MdLookup> = { repository.lookupOnMangaDex(it, limit = 10) },
) {
    data class Outcome(
        val status: IdStatus,
        val verdict: IdVerdict? = null,
        /** La obra ya tenía su número de MyAnimeList (vinculada a mano o confirmada): no se buscó nada. */
        val alreadyLinked: Boolean = false,
        /** Se usó el resultado guardado (sin consultar MyAnimeList). */
        val cached: Boolean = false,
        val message: String = "",
        /** Peticiones hechas para esta obra (MyAnimeList, MangaDex y MangaUpdates). */
        val requests: Int = 0,
        val diagnostic: IdDiagnostic? = null,
    )

    /** Cuántas consultas puede hacer un intento (automático o pedido por ti). */
    data class Budget(val mal: Int, val mangaDex: Int, val mangaUpdates: Int, val pages: Int = 1)

    private val dao get() = db.malIdentifyDao()
    private val works get() = repository.works
    private val gate = Mutex()

    /**
     * M6 §4: cambiar los números de MyAnimeList de una obra (vincular, sustituir) y retirar uno antiguo en la reparación
     * no se cruzan: la reparación comprueba que la vinculación vigente sigue igual y retira el antiguo sin que nadie la
     * cambie entre medias. Nunca se pide [gate] dentro de este (el orden es siempre gate → refsLock).
     */
    internal val refsLock = Mutex()
    private val queryCache = LinkedHashMap<String, Pair<Long, List<MalEntry>>>()

    fun observe(workId: String) = dao.observe(workId)

    /** Lo reunido de la obra antes de buscar. */
    private class Gathered(
        val title: String,
        val titles: List<KnownTitle>,
        val origin: String?,
        val authors: List<String>,
        val year: Int?,
        val external: Set<Int>,
        val rejected: Set<Int>,
        /** No se pudo leer la ficha completa de alguna fuente: pueden faltar nombres (la búsqueda no es completa). */
        val missingDetails: Boolean = false,
        /** M4.3: las referencias de lectura de la obra (para no buscarla otra vez en ellas). */
        val refs: Set<String> = emptySet(),
    ) {
        /** M4.3 §6: los nombres de otras fuentes instaladas solo sirven para buscar (pistas), nunca como prueba. */
        fun facts(extra: List<KnownTitle> = emptyList(), external: Set<Int> = this.external): WorkFacts {
            val (hints, sure) = (titles + extra).partition { it.from.startsWith(HINT_FROM) }
            return WorkFacts(sure.map { it.text }.distinctBy(TitleKeys::exact), origin, authors, year, external, rejected, hints.map { it.text })
        }
    }

    private fun MutableList<KnownTitle>.addTitle(text: String?, from: String, ref: String? = null) {
        val t = text?.trim().orEmpty()
        if (t.count(Char::isLetterOrDigit) < 2) return
        val k = TitleKeys.exact(t)
        if (k.isEmpty() || any { TitleKeys.exact(it.text) == k }) return
        add(KnownTitle(t, from, ref))
    }

    private suspend fun gather(workId: String, fetchDetails: Boolean, notes: MutableList<String>, allLinked: Boolean = false): Gathered? {
        val entry = db.libraryDao().get(workId) ?: return null
        val titles = mutableListOf<KnownTitle>()
        titles.addTitle(entry.title, "Biblioteca")
        evidenceTitles(workId).forEach { titles.addTitle(it.title, kindLabel(it.kind)) }
        val authors = mutableListOf<String>()
        val external = LinkedHashSet<Int>()
        var year: Int? = null
        val source = entry.sourceId
        source?.let { s ->
            details(s, fetchDetails, "la fuente activa", notes)?.let { m ->
                titles.addTitle(m.title, "Ficha de la fuente (${m.sourceName ?: "fuente activa"})", s)
                m.altTitles.forEach { titles.addTitle(it, "Nombres alternativos de la fuente", s) }
                authors += m.authors
                year = m.year
                m.malId?.let { external += it }
            }
            if (ExtIds.isExt(s)) repository.extMeta.saved(s)?.malId?.let { external += it }
        }
        // Las otras fuentes de lectura vinculadas (su ficha completa: a veces son las que traen el nombre original).
        var fetched = 0
        works.refs(workId).filter { it.ref != source && it.kind == RefKind.READ }.forEach { ref ->
            // M4.2: lo que pides tú lee la ficha de todas las fuentes vinculadas; lo automático, de unas pocas.
            val fetch = fetchDetails && (allLinked || fetched < MAX_LINKED_DETAILS)
            details(ref.ref, fetch, "otra fuente vinculada", notes)?.let { m ->
                if (fetch && repository.cachedDetails(ref.ref) != null) fetched++
                titles.addTitle(m.title, "Otra fuente vinculada (${m.sourceName ?: ref.provider})", ref.ref)
                m.altTitles.forEach { titles.addTitle(it, "Nombres alternativos de otra fuente", ref.ref) }
                if (authors.isEmpty()) authors += m.authors
                m.malId?.let { external += it }
            }
        }
        db.externalMetaDao().of(workId).forEach { meta ->
            // Lo que un catálogo encontró con una vinculación ya retirada no es prueba de nada (se volverá a buscar).
            if (meta.matchNote == STALE_NOTE) return@forEach
            val from = serviceLabel(meta.service)
            val ref = "catalog:${meta.service.lowercase()}"
            titles.addTitle(meta.title, from, ref)
            meta.altTitles.split('|').forEach { titles.addTitle(it, from, ref) }
            if (authors.isEmpty()) authors += meta.authors.split('|')
            if (year == null) year = meta.year
        }
        // M4.2: sin ficha a mano (la fuente no responde tras reiniciar), los autores que se guardaron de ella.
        // Sin los de MyAnimeList: un candidato de MyAnimeList no puede confirmarse con sus propios autores.
        if (authors.isEmpty()) authors += db.workPeopleDao().of(workId).filter { it.source != WorkPersonEntity.SOURCE_MAL }.map { it.name }
        val previous = dao.get(workId)
        val rejected = previous?.rejectedIds.orEmpty() +
            listOfNotNull(db.malLinkDao().get(workId)?.proposedMalId?.takeIf { it < 0 }?.let { -it })
        return Gathered(
            entry.title, titles, entry.originalLanguage, authors.filter { it.isNotBlank() }.distinct(), year, external, rejected,
            missingDetails = notes.any { it.startsWith(DETAILS_FAILED) },
            refs = works.refs(workId).map { it.ref }.toSet() + listOfNotNull(source),
        )
    }

    /** Fichas incompletas ya renovadas en esta sesión (se renuevan una vez). */
    private val renewed: MutableSet<String> = java.util.Collections.newSetFromMap(com.mangamanhwa.app.data.boundedCache(2000))

    /**
     * La ficha de [ref] con sus nombres alternativos. Un resultado de búsqueda guardado en caché no basta (no trae
     * la descripción, donde las webs ponen los demás nombres): si [fetch], se pide la ficha completa una vez.
     */
    private suspend fun details(ref: String, fetch: Boolean, what: String, notes: MutableList<String>): Manga? {
        var refresh = false
        repository.cachedDetails(ref)?.let { m ->
            // M4.3: una ficha guardada sin descripción ni nombres (incompleta) se vuelve a pedir; si no, se usa la guardada.
            // Una vez por sesión: una fuente cuya ficha no trae descripción no se vuelve a pedir en cada apertura.
            if (!fetch || !online() || m.description.isNotBlank() || m.altTitles.isNotEmpty() || !renewed.add(ref)) {
                notes += fichaNote(what, m, "ya leída en esta sesión")
                return m
            }
            refresh = true
        }
        if (fetch && online()) {
            try {
                val m = repository.manga(ref, refresh)
                // Sin respuesta de la fuente, el repositorio devuelve lo que sabe la Biblioteca (sin otros nombres).
                if (repository.cachedDetails(ref) == null) {
                    notes += "$DETAILS_FAILED de $what (la fuente no respondió): faltan sus nombres alternativos."
                    return m
                }
                return m.also { notes += fichaNote(what, m, if (refresh) "estaba incompleta: se volvió a leer" else "leída ahora") }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notes += "$DETAILS_FAILED de $what (${safe(e, "error de la fuente")}): faltan sus nombres alternativos."
            }
        }
        return repository.cachedManga(ref)?.also { notes += "De $what solo se tenía el resultado de búsqueda (sin nombres alternativos)." }
    }

    /** M4.3 §12: qué se sacó de la ficha (proveedor, estado, descripción, nombres), para el diagnóstico. */
    private fun fichaNote(what: String, m: Manga, state: String): String {
        val text = m.description
        val names = m.altTitles.size
        val label = if (names == 0 && AltTitleParser.mentionsNames(text)) " (la descripción parece tener un apartado de nombres que no se pudo leer)" else ""
        return "Ficha de $what (${m.sourceName ?: "fuente"}): $state; descripción: " +
            (if (text.isBlank()) "no disponible" else "${text.length} caracteres") + "; nombres alternativos: $names$label."
    }

    /**
     * Guarda como títulos de la obra los que se descubrieron (para buscarla en la Biblioteca y la próxima vez) y, M4.4 §3.1,
     * que [ref] los aporta (también a los que ya estaban: un título de dos fuentes queda con las dos). Un alias tuyo no
     * cambia de tipo; uno retirado ([WorkTitleEntity.FORMER]) vuelve a usarse si una referencia vigente lo trae.
     */
    internal suspend fun rememberTitles(workId: String, titles: List<String>, kind: String, ref: String) {
        val library = db.libraryDao().get(workId)?.title?.let(TitleQueries::norm)
        val existing = db.workTitleDao().ofIncludingFormer(workId).associateBy { it.norm }
        val at = now()
        val given = titles.map { it.trim() }.filter { it.isNotEmpty() && TitleQueries.norm(it).isNotEmpty() }.distinctBy(TitleQueries::norm)
        val fresh = given.filter { TitleQueries.norm(it) !in existing && TitleQueries.norm(it) != library }.take(MAX_SAVED_TITLES)
            .map { WorkTitleEntity(workId, TitleQueries.norm(it), it, kind, at) }
        val revived = given.mapNotNull { existing[TitleQueries.norm(it)]?.takeIf { t -> t.kind == WorkTitleEntity.FORMER }?.copy(kind = kind, addedAt = at) }
        if (fresh.isNotEmpty() || revived.isNotEmpty()) db.workTitleDao().upsertAll(fresh + revived)
        val kept = existing.keys + fresh.map { it.norm }
        db.workTitleRefDao().upsertAll(given.map(TitleQueries::norm).filter { it in kept }.map { WorkTitleRefEntity(workId, it, ref, at) })
    }

    /**
     * M4.4 §3.2: los títulos que valen como prueba al identificar: sin los retirados ni los que solo vienen de MyAnimeList
     * (una vinculación —equivocada o no— no puede confirmarse con sus propios nombres). Los de MyAnimeList que también
     * trae una fuente o un catálogo sí valen.
     */
    internal suspend fun evidenceTitles(workId: String): List<WorkTitleEntity> {
        val refs = db.workTitleRefDao().of(workId).groupBy({ it.norm }, { it.ref })
        return db.workTitleDao().of(workId).filter { t ->
            t.kind != WorkTitleEntity.MAL || refs[t.norm].orEmpty().any { !MalIds.isMal(it) }
        }
    }

    /**
     * M4.4 §3.2: [malId] deja de ser el número de MyAnimeList de [workId] (cambiada a otra, «Esta no es mi obra» o pasada a
     * otra obra). Quita la referencia y lo que solo venía de ella: sus nombres (pasan a [WorkTitleEntity.FORMER]: no se usan
     * pero se pueden recuperar), los autores de MyAnimeList, la portada automática que salió de ella y lo que los catálogos
     * encontraron con esos datos (se vuelve a buscar). No toca alias, títulos de las fuentes, lectura ni la portada elegida a
     * mano. Llamarla antes de guardar lo de la vinculación nueva. [keepLinked]: queda otro número vigente cuyos autores y
     * catálogos son los guardados ([repair] de datos heredados): esos no se tocan.
     */
    suspend fun forget(workId: String, malId: Int, keepLinked: Boolean = false) {
        val ref = MalIds.of(malId)
        works.detachTrack(workId, ref)
        retireTitles(workId, setOf(malId))
        if (!keepLinked) {
            runCatching { db.workPeopleDao().clear(workId, WorkPersonEntity.SOURCE_MAL) }
            db.externalMetaDao().of(workId).filter { it.fetchedAt > 0 }.forEach { meta ->
                db.externalMetaDao().upsert(meta.copy(identity = Confidence.NONE.name, fetchedAt = 0, matchNote = STALE_NOTE))
            }
        }
        val cover = db.coverDao().get(workId)
        if (cover != null && !cover.manual && cover.originRef == ref) {
            runCatching { repository.covers.resolve(workId, force = true) }.onFailure { if (it is CancellationException) throw it }
        }
    }

    /**
     * M4.4 §3.3: arregla lo que dejaron versiones anteriores al cambiar de vinculación: números de MyAnimeList antiguos que
     * siguen junto al vigente (se retiran con lo suyo, como [forget]), nombres de números que rechazaste y los nombres sin
     * procedencia que sí son del número vigente (quedan respaldados por él). No toca la vinculación vigente, alias, lectura
     * ni portada elegida a mano; los nombres dudosos se conservan. Repetirla no cambia nada más. Devuelve cuántos cambió.
     */
    suspend fun repair(workId: String): Int {
        val current = works.malRef(workId)
        // Primero la ficha del vigente: sin ella, un nombre que comparte con el antiguo se retiraría.
        val meta = current?.let { repository.malMeta.cached(it) ?: runCatching { repository.malMeta.get(it) }.onFailure { e -> if (e is CancellationException) throw e }.getOrNull() }
        var changed = 0
        for (old in works.malRefs(workId).filter { it != current }) {
            // La ficha del número antiguo (si no se tenía) dice qué nombres eran suyos.
            runCatching { repository.malMeta.get(old) }.onFailure { if (it is CancellationException) throw it }
            // Sin ficha ni procedencia no se sabría qué nombres eran suyos: se deja para otra vez (sin conexión, p. ej.).
            if (repository.malMeta.cached(old) == null && db.workTitleRefDao().of(workId).none { it.ref == MalIds.of(old) }) {
                repairPending = true
                continue
            }
            // La vinculación pudo cambiar mientras se pedía la ficha (desde la ficha de la obra): se deja para otra vez.
            // M6 §4: se comprueba y se retira en un solo paso, sin que un cambio de vinculación se cuele entre los dos.
            val unchanged = refsLock.withLock {
                (works.malRef(workId) == current).also { if (it) forget(workId, old, keepLinked = current != null) }
            }
            if (!unchanged) { repairPending = true; break }
            changed++
        }
        // M6 §4: lo demás, también solo si la vinculación sigue siendo la misma (en el mismo paso).
        refsLock.withLock {
            if (works.malRef(workId) != current) { repairPending = true; return changed }
            changed += retireTitles(workId, dao.get(workId)?.rejectedIds.orEmpty() - setOfNotNull(current))
            if (current != null) {
                val norms = meta?.let { m -> (listOf(m.title) + m.altTitleList).map(TitleQueries::norm).toSet() }.orEmpty()
                val backed = db.workTitleRefDao().of(workId).mapTo(HashSet()) { it.norm }
                val own = db.workTitleDao().of(workId).filter { it.kind == WorkTitleEntity.MAL && it.norm !in backed && it.norm in norms }
                db.workTitleRefDao().upsertAll(own.map { WorkTitleRefEntity(workId, it.norm, MalIds.of(current), now()) })
                changed += own.size
            }
        }
        return changed
    }

    /** Algún [repair] dejó un número antiguo para otra vez (no se pudo leer su ficha). */
    @Volatile var repairPending = false
        private set

    /** [repair] de todas las obras de la Biblioteca (al actualizar, hasta que no quede nada pendiente, y al restaurar una copia). */
    suspend fun repairAll(): Int = db.libraryDao().getAll().also { repairPending = false }.sumOf { entry ->
        runCatching { repair(entry.mangaId) }.onFailure { if (it is CancellationException) throw it }.getOrDefault(0)
    }

    /**
     * Retira ([WorkTitleEntity.FORMER]) los nombres de MyAnimeList que demostrablemente venían de [oldIds]: los que solo
     * respaldaban esos números o, sin procedencia guardada (versiones anteriores), los que tiene la ficha guardada de uno de
     * ellos y no la del número vigente. Los dudosos se quedan como estaban (y no valen como prueba: [evidenceTitles]).
     * Devuelve cuántos retiró. Repetirla no cambia nada más.
     */
    internal suspend fun retireTitles(workId: String, oldIds: Set<Int>): Int {
        val oldRefs = oldIds.map(MalIds::of).toSet()
        val refDao = db.workTitleRefDao()
        val backers = refDao.of(workId).groupBy({ it.norm }, { it.ref })
        oldRefs.forEach { refDao.deleteRef(workId, it) }
        val current = works.malRef(workId)
        val metas = repository.malMeta.cached(oldIds + listOfNotNull(current))
        fun norms(id: Int?) = metas[id]?.let { m -> (listOf(m.title) + m.altTitleList).map(TitleQueries::norm).toSet() }.orEmpty()
        val oldNorms = oldIds.flatMapTo(HashSet()) { norms(it) }
        val currentNorms = norms(current)
        val retired = db.workTitleDao().ofIncludingFormer(workId).filter { t ->
            t.kind == WorkTitleEntity.MAL && backers[t.norm].orEmpty().let { b ->
                if (b.isNotEmpty()) b.all { it in oldRefs } else t.norm in oldNorms && t.norm !in currentNorms
            }
        }
        if (retired.isNotEmpty()) db.workTitleDao().upsertAll(retired.map { it.copy(kind = WorkTitleEntity.FORMER) })
        return retired.size
    }

    private fun titlesKey(titles: List<String>) =
        titles.map(TitleKeys::exact).filter { it.isNotEmpty() }.toSortedSet().joinToString("|").let { "${it.length}:${it.hashCode()}" }

    /** Un intento de identificación: lo que se va consultando, para decidir y para el diagnóstico. */
    private inner class Run(val budget: Budget, done: Set<String>, val force: Boolean, val mode: String = if (force) "a petición (revisión o «Volver a buscar coincidencias»)" else "automática") {
        val queried = LinkedHashSet(done)
        val queries = mutableListOf<IdDiagnostic.Query>()
        val notes = mutableListOf<String>()
        var requests = 0
        var mal = 0
        var md = 0
        var mu = 0
        /** El primer fallo de MyAnimeList (corta la búsqueda: no es «sin coincidencias»). */
        var failure: IdStatus? = null
        var failureMessage: String? = null
        /** Falló algún catálogo puente (MangaDex o MangaUpdates): pudo faltar algún título. */
        var bridgeFailed = false
        /** M4.2: títulos que MangaDex o MangaUpdates no llegaron a consultar en este intento (límite de consultas). */
        val bridgePending = LinkedHashSet<String>()
    }

    /**
     * Identifica [workId] (una obra de la Biblioteca). [force]: buscar aunque ya se buscara hace poco con los
     * mismos títulos («Volver a buscar coincidencias», la revisión de vinculaciones); tiene más consultas por
     * intento. Una obra que ya tiene su número de MyAnimeList no se toca nunca. [autoLink] = false (búsqueda manual): una
     * coincidencia segura queda como propuesta para confirmar, sin vincular.
     */
    suspend fun identify(workId: String, force: Boolean = false, fetchDetails: Boolean = true, autoLink: Boolean = true): Outcome =
        identifyLocked(workId, force, fetchDetails, autoLink).also { o ->
            // M6.1 §7: los datos públicos y la portada de la obra recién vinculada, fuera del cerrojo (son peticiones de red y
            // no deciden nada: así no retienen la búsqueda manual ni la identificación de las demás obras).
            if (o.status == IdStatus.LINKED && !o.cached && !o.alreadyLinked) o.verdict?.best?.entry?.let { afterLink(workId, it.id) }
            // M4.4 §10: solo lo que de verdad se buscó (no lo guardado ni lo ya vinculado).
            if (!o.cached && !o.alreadyLinked) {
                val ids = o.verdict?.candidates.orEmpty().take(8).joinToString(", ") { "${it.entry.id} (${it.score})" }
                val provenance = evidenceTitles(workId).groupingBy { it.kind }.eachCount().entries.joinToString(", ") { "${it.key.lowercase()} ${it.value}" }
                history(workId, if (force) MalHistoryEntity.SEARCH else MalHistoryEntity.AUTO, o.verdict?.best?.entry?.id ?: 0,
                    "${o.status.label}. ${o.message} Regla: ${o.verdict?.reason.orEmpty()}" + (if (ids.isNotEmpty()) " Evaluadas: $ids." else "") +
                        (if (provenance.isNotEmpty()) " Títulos usados como prueba: $provenance." else ""))
            }
        }

    /** M4.4 §10: apunta un paso en el historial de la obra (nunca impide el paso si falla). */
    suspend fun history(workId: String, kind: String, malId: Int, detail: String) {
        runCatching { db.malHistoryDao().add(MalHistoryEntity.of(workId, kind, malId, detail, now())) }
            .onFailure { if (it is CancellationException) throw it }
    }

    /**
     * M6-1 §3.1: obras cuya búsqueda manual está abierta. Mientras lo estén, ninguna identificación (al abrir la ficha, la
     * revisión, otra fuente) vincula sola: lo seguro queda como propuesta y decide el usuario.
     */
    private val manualHold = java.util.concurrent.ConcurrentHashMap<String, Int>()

    fun holdManual(workId: String) { manualHold.merge(workId, 1, Int::plus) }

    fun releaseManual(workId: String) { manualHold.computeIfPresent(workId) { _, n -> (n - 1).takeIf { it > 0 } } }

    fun isHeld(workId: String): Boolean = manualHold.containsKey(workId)

    private suspend fun identifyLocked(workId: String, force: Boolean, fetchDetails: Boolean, autoLink: Boolean): Outcome = gate.withLock {
        works.malRef(workId)?.let { return@withLock Outcome(IdStatus.LINKED, alreadyLinked = true, message = "Ya estaba vinculada.") }
        val gatherNotes = mutableListOf<String>()
        val g = gather(workId, fetchDetails, gatherNotes, allLinked = force) ?: return@withLock Outcome(IdStatus.ERROR, message = "No está en la Biblioteca.")
        g.titles.filter { it.from.startsWith("Nombres alternativos") || it.from.startsWith("Ficha") || it.from.startsWith("Otra fuente") }
            .groupBy { it.ref ?: PROVIDER_REF }.forEach { (ref, list) -> rememberTitles(workId, list.map { it.text }, WorkTitleEntity.PROVIDER, ref) }
        val key = titlesKey(g.titles.map { it.text })
        val previous = dao.get(workId)
        // Lo guardado por el motor de M4 no vale como resultado (podía darse por buscada sin probar todos los títulos).
        val current = previous?.takeIf { it.engine >= ENGINE }
        // M4.4 §7: una propuesta por confirmar (o un conflicto) solo la cambia lo que pides tú («Volver a buscar», la revisión):
        // antes, la identificación automática al abrir la ficha (a los 3 s) la volvía a calcular con menos consultas y otros
        // títulos y la sustituía (la propuesta desaparecía de la ficha).
        if (!force && current != null && (current.statusOf.needsChoice || current.statusOf == IdStatus.CONFLICT)) {
            return@withLock Outcome(current.statusOf, cached = true, message = current.reason, diagnostic = current.diagnosis)
        }
        if (!force && current != null && current.titlesKey == key && fresh(current)) {
            return@withLock Outcome(current.statusOf, cached = true, message = current.reason, diagnostic = current.diagnosis)
        }
        // Una búsqueda que no terminó sigue por lo que faltaba (no repite las mismas primeras consultas).
        // Solo se saltan las consultas a MyAnimeList: los puentes (MangaDex, MangaUpdates) se repiten porque lo que
        // aprendieron (títulos y número de MyAnimeList) no se guarda.
        // M4.2: de los puentes solo se saltan las consultas que no encontraron nada («mdx:», «mux:»); las que encontraron
        // la obra se repiten porque su número de MyAnimeList no se guarda.
        // Se guarda también la clave «mdx:»/«mux:» original: si no, el siguiente intento la perdería y repetiría la consulta.
        val resume = current?.takeIf { it.statusOf.unfinished }?.queriedKeys.orEmpty().flatMapTo(LinkedHashSet()) { k ->
            when {
                k.startsWith("mal:") -> listOf(k)
                k.startsWith("mdx:") -> listOf(k, "md:" + k.removePrefix("mdx:"))
                k.startsWith("mux:") -> listOf(k, "mu:" + k.removePrefix("mux:"))
                else -> emptyList()
            }
        }
        val run = Run(if (force) MANUAL else AUTOMATIC, resume, force)
        // M4.2 §1.4: lo descartado en los intentos anteriores de esta misma búsqueda (no se repiten esas consultas).
        val earlierDiscarded = if (resume.isEmpty()) emptyList() else current?.diagnosis?.candidates.orEmpty().filter { it.verdict.startsWith("descartada") }
        run.notes += gatherNotes
        if (g.missingDetails) run.bridgeFailed = true
        if (resume.isNotEmpty()) run.notes += "Se continúa una búsqueda anterior incompleta (${resume.count { !it.startsWith("md:") && !it.startsWith("mu:") }} consultas ya hechas)."
        if (!online()) {
            return@withLock fail(workId, previous, key, IdStatus.CONNECTION, "Sin conexión a internet: se intentará más tarde.", g, run, emptyList())
        }

        val found = find(g, run, workId)
        val learned = found.learned
        val external = found.external
        val verdict = found.verdict
        val pending = found.pending

        val at = now()
        val finalKey = titlesKey((g.titles + learned).map { it.text })
        val diagnosticBase = { result: String, pendingList: List<String> ->
            IdDiagnostic(
                at = at,
                titles = (g.titles + learned).map { IdDiagnostic.Item(it.text, it.from, TitleKeys.spanish(it.text).label) },
                queries = run.queries,
                pending = pendingList,
                candidates = verdict.candidates.take(MAX_CANDIDATES).map { c ->
                    IdDiagnostic.Candidate(c.entry.id, c.entry.title, "${c.score} puntos: ${c.reasons.joinToString(", ")}")
                } + (verdict.discarded.map { (e, why) -> IdDiagnostic.Candidate(e.id, e.title, "descartada: $why") } + earlierDiscarded)
                    .distinctBy { it.malId }.take(MAX_DISCARDED),
                notes = run.notes,
                requests = run.requests,
                result = result,
                engine = ENGINE,
                mode = run.mode,
            )
        }
        val queried = run.queried.joinToString("\n")
        val rejected = previous?.rejected.orEmpty()
        val record: MalIdentifyEntity = when {
            // M6: en la búsqueda manual, un número que ya es de otra obra se sigue explicando como conflicto.
            verdict.confidence == IdConfidence.HIGH && (!autoLink || isHeld(workId)) &&
                works.workIdOf(MalIds.of(verdict.best!!.entry.id)).let { it != null && it != workId } -> {
                val entry = verdict.best!!.entry
                val conflict = conflictMessage(entry)
                MalIdentifyEntity(workId, IdStatus.CONFLICT.name, entry.id, entry.title, entry.id.toString(), conflict, finalKey, at, rejected, ENGINE, queried, diagnosticBase(conflict, emptyList()).encode())
            }
            verdict.confidence == IdConfidence.HIGH && (!autoLink || isHeld(workId)) -> MalIdentifyEntity(
                workId, IdStatus.TO_CONFIRM.name, verdict.best!!.entry.id, verdict.best.entry.title,
                verdict.candidates.take(MAX_CANDIDATES).joinToString("|") { it.entry.id.toString() },
                "Coincidencia muy probable (confírmala tú): ${verdict.reason}", finalKey, at, rejected,
                ENGINE, queried, diagnosticBase(verdict.reason, emptyList()).encode(),
            )
            verdict.confidence == IdConfidence.HIGH -> {
                val entry = verdict.best!!.entry
                val conflict = link(workId, entry, prefer = false)
                if (conflict != null) {
                    MalIdentifyEntity(workId, IdStatus.CONFLICT.name, entry.id, entry.title, entry.id.toString(), conflict, finalKey, at, rejected, ENGINE, queried, diagnosticBase(conflict, emptyList()).encode())
                } else {
                    MalIdentifyEntity(workId, IdStatus.LINKED.name, entry.id, entry.title, entry.id.toString(), verdict.reason, finalKey, at, rejected, ENGINE, queried, diagnosticBase(verdict.reason, emptyList()).encode())
                }
            }
            verdict.confidence == IdConfidence.MEDIUM -> MalIdentifyEntity(
                workId, (if (verdict.multiple) IdStatus.MULTIPLE else IdStatus.TO_CONFIRM).name, verdict.best!!.entry.id, verdict.best.entry.title,
                verdict.candidates.take(MAX_CANDIDATES).joinToString("|") { it.entry.id.toString() }, verdict.reason, finalKey, at, rejected,
                ENGINE, queried, diagnosticBase(verdict.reason, pending).encode(),
            )
            run.failure != null -> {
                return@withLock fail(workId, previous, finalKey, run.failure!!, run.failureMessage!!, g, run, pending, learned, verdict)
            }
            pending.isNotEmpty() -> {
                val why = "Búsqueda incompleta: quedan ${pending.size} títulos por consultar; el siguiente intento sigue por ellos."
                MalIdentifyEntity(workId, IdStatus.INCOMPLETE.name, 0, "", "", why, finalKey, at, rejected, ENGINE, queried, diagnosticBase(why, pending).encode())
            }
            run.bridgePending.isNotEmpty() && learned.isEmpty() && external.isEmpty() -> {
                val why = "Búsqueda incompleta: quedan ${run.bridgePending.size} títulos por consultar en MangaDex o MangaUpdates " +
                    "(pueden dar su nombre original); el siguiente intento sigue por ellos."
                MalIdentifyEntity(workId, IdStatus.INCOMPLETE.name, 0, "", "", why, finalKey, at, rejected, ENGINE, queried, diagnosticBase(why, run.bridgePending.toList()).encode())
            }
            run.bridgeFailed -> {
                val why = if (g.missingDetails) "No se pudo leer la ficha completa de la fuente (puede traer otros nombres): se volverá a intentar."
                else "No se pudo consultar MangaDex o MangaUpdates (pueden saber otros títulos): se volverá a intentar."
                MalIdentifyEntity(workId, IdStatus.INCOMPLETE.name, 0, "", "", why, finalKey, at, rejected, ENGINE, queried, diagnosticBase(why, emptyList()).encode())
            }
            external.isEmpty() && verdict.candidates.isEmpty() && (g.titles + learned).none { !TitleKeys.looksSpanish(it.text) && !it.from.startsWith(HINT_FROM) } -> {
                val why = "Solo se conocen títulos en español y ningún catálogo los relaciona con el nombre original. " +
                    "Vincúlala a mano buscando su título en inglés u original, o por su número o enlace de MyAnimeList."
                MalIdentifyEntity(workId, IdStatus.INSUFFICIENT.name, 0, "", "", why, finalKey, at, rejected, ENGINE, queried, diagnosticBase(why, emptyList()).encode())
            }
            else -> {
                val reason = if (verdict.discarded.isEmpty() && earlierDiscarded.isNotEmpty()) {
                    "En los intentos anteriores MyAnimeList devolvió ${if (earlierDiscarded.size == 1) "1 obra" else "${earlierDiscarded.size} obras"}, pero se descartaron (otro título, una novela u otro formato: ver diagnóstico)."
                } else verdict.reason
                MalIdentifyEntity(
                    workId, IdStatus.NOT_FOUND.name, 0, "", "",
                    "$reason Se consultaron todos sus títulos conocidos.", finalKey, at, rejected, ENGINE, queried,
                    diagnosticBase(reason, emptyList()).encode(),
                )
            }
        }
        dao.upsert(record)
        Outcome(record.statusOf, verdict, message = record.reason, requests = run.requests, diagnostic = record.diagnosis)
    }

    /**
     * MangaDex y MangaUpdates buscan en todos los idiomas (también en español): si una obra suya tiene exactamente
     * uno de los títulos conocidos, se aprenden sus demás títulos (inglés, original, romanizado) y, de MangaDex, su
     * número de MyAnimeList. Si hay varias que encajan, no se elige ninguna.
     */
    private suspend fun bridges(g: Gathered, learned: MutableList<KnownTitle>, external: MutableSet<Int>, run: Run) {
        val known = { (g.titles + learned).map { TitleKeys.exact(it.text) }.filter { it.length >= 2 }.toSet() }
        // MangaDex: primero el título de la Biblioteca (MangaDex guarda muchos en español), luego los demás.
        suspend fun mangaDexRound(): Boolean {
            val order = (listOf(g.titles.first()) + rank(g.titles.drop(1) + learned)).map { it.text }.distinctBy(TitleQueries::simple)
            for ((index, t) in order.withIndex()) {
                if (run.md >= run.budget.mangaDex) {
                    run.bridgePending += order.drop(index).filter { "md:${TitleQueries.simple(it)}" !in run.queried && it.trim().length >= 2 }
                    return false
                }
                val k = "md:${TitleQueries.simple(t)}"
                if (k in run.queried || t.trim().length < 2) continue
                val found = try {
                    mangaDex(t).also { run.md++; run.requests++ }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    run.bridgeFailed = true
                    run.md++
                    run.queries += IdDiagnostic.Query("MangaDex", t, "error: ${safe(e, "sin respuesta")}")
                    continue
                }
                run.queried += k
                val names = known()
                val all = { r: com.mangamanhwa.app.data.MdLookup -> listOf(r.manga.title) + r.manga.altTitles + r.spanishTitles }
                val exact = found.filter { r -> all(r).any { TitleKeys.exact(it) in names } }
                // M4.2: sin título idéntico, uno casi igual («The» de más, orden de palabras, romanización) vale solo si
                // los autores coinciden y no es otra temporada, novela o remake. Si no, queda anotado y no se usa.
                val looseKeys = (g.titles + learned).map { it.text }.associateBy(TitleKeys::loose)
                val close = if (exact.isNotEmpty()) emptyList() else found.filter { r ->
                    all(r).any { a -> looseKeys[TitleKeys.loose(a)]?.let { k -> TitleKeys.loose(a).length >= 4 && TitleKeys.markers(a) == TitleKeys.markers(k) } == true }
                }
                val confirmed = close.filter { WorkMatcher.authorsStrong(g.authors, it.manga.authors) }
                val same = exact.ifEmpty { confirmed }
                run.queries += IdDiagnostic.Query(
                    "MangaDex", t,
                    when {
                        same.size == 1 -> "coincide «${same.single().manga.title}»" + (if (exact.isEmpty()) " (título casi igual, mismos autores)" else "") +
                            (same.single().manga.malId?.let { " (MyAnimeList $it)" } ?: "")
                        same.size > 1 -> "${same.size} obras con ese título: no se elige ninguna"
                        close.isNotEmpty() -> "«${close.first().manga.title}» se parece pero no se confirmó (autores distintos o desconocidos): no se usa"
                        else -> "${found.size} resultados, ninguno con el mismo título"
                    },
                )
                val hit = same.singleOrNull() ?: run {
                    // Sin una coincidencia clara: el siguiente intento no la repite.
                    run.queried += "mdx:${TitleQueries.simple(t)}"
                    null
                } ?: continue
                (listOf(hit.manga.title) + hit.manga.altTitles + hit.spanishTitles).forEach { learned.addTitle(it, "MangaDex") }
                hit.manga.malId?.let { external += it }
                return true
            }
            return false
        }
        if (mangaDexRound() && external.isNotEmpty()) return
        // MangaUpdates: guarda nombres asociados en muchos idiomas.
        val mu = repository.mangaUpdates ?: return
        val format = WorkFormat.ofOrigin(g.origin)?.takeIf { it.compatible }
        val before = learned.size
        val muOrder = (listOf(g.titles.first()) + rank(g.titles.drop(1))).map { it.text }.distinctBy(TitleQueries::simple)
        for ((index, t) in muOrder.withIndex()) {
            if (run.mu >= run.budget.mangaUpdates) {
                run.bridgePending += muOrder.drop(index).filter { "mu:${TitleQueries.simple(it)}" !in run.queried && it.trim().length >= 3 }
                break
            }
            val k = "mu:${TitleQueries.simple(t)}"
            if (k in run.queried || t.trim().length < 3) continue
            try {
                val hits = mu.search(t).also { run.mu++; run.requests++ }
                run.queried += k
                val query = CatalogQuery((g.titles + learned).map { it.text }, format, g.authors)
                val pick = CatalogMatcher.pick(query, hits)
                val hit = pick.hit
                if (hit == null) {
                    run.queries += IdDiagnostic.Query("MangaUpdates", t, pick.note)
                    run.queried += "mux:${TitleQueries.simple(t)}"
                    continue
                }
                val series = mu.series(hit.id).also { run.mu++; run.requests++ }
                val verdict = series?.let { CatalogMatcher.verify(query, it) }
                if (series == null || verdict == null || verdict.identity == Confidence.LOW || verdict.identity == Confidence.NONE) {
                    run.queries += IdDiagnostic.Query("MangaUpdates", t, "«${hit.title}» no se confirmó: ${verdict?.note ?: "sin ficha"}")
                    continue
                }
                run.queries += IdDiagnostic.Query("MangaUpdates", t, "coincide «${series.title}» (${verdict.note})")
                (listOf(series.title) + series.associated).forEach { learned.addTitle(it, "MangaUpdates") }
                break
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                run.bridgeFailed = true
                run.mu++
                run.queries += IdDiagnostic.Query("MangaUpdates", t, "error: ${safe(e, "sin respuesta")}")
            }
        }
        // Con los nombres nuevos, otra vuelta por MangaDex (puede dar el número de MyAnimeList).
        if (learned.size > before) mangaDexRound()
    }

    /**
     * M4.3 §6: busca el título de la obra en unas pocas fuentes instaladas (las más usadas, sin las suyas) y, de las
     * que tengan exactamente ese título, lee la ficha: sus nombres alternativos se consultan en MyAnimeList como pistas.
     */
    private suspend fun otherSources(g: Gathered, learned: MutableList<KnownTitle>, run: Run) {
        val own = g.refs.mapNotNull { ExtIds.sourceId(it) }.toSet()
        val sources = try {
            repository.extensionSourcesByUse().filter { it.id !in own }.take(MAX_OTHER_SOURCES)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        if (sources.isEmpty()) return
        val names = WorkMatcher.names(g.titles.map { it.text })
        val answers = repository.searchSources(sources, g.title, perSourceMs = OTHER_SOURCE_MS)
        run.requests += sources.size
        val same = answers.flatMap { (src, items) -> items.orEmpty().map { src to it } }
            .filter { (_, m) -> m.id !in g.refs && WorkMatcher.sameTitle(m, names) }.distinctBy { it.second.id }.take(MAX_OTHER_SOURCES)
        run.queries += IdDiagnostic.Query(
            "Otras fuentes instaladas", g.title,
            "${same.size} con el mismo título en ${answers.count { it.second != null }} de ${sources.size} fuentes",
        )
        for ((src, m) in same) {
            repository.extensions.remember(m)
            val d = details(m.id, true, "otra fuente instalada (${src.name})", run.notes) ?: continue
            run.requests++
            (listOf(d.title) + d.altTitles).filter { t -> (g.titles + learned).none { TitleKeys.exact(it.text) == TitleKeys.exact(t) } }
                .forEach { learned.addTitle(it, "$HINT_FROM (${src.name})") }
        }
    }

    /** Lo encontrado en un intento (para decidir, para el diagnóstico y para la búsqueda manual). */
    private class Found(
        val learned: List<KnownTitle>,
        val external: Set<Int>,
        val results: List<MalEntry>,
        val verdict: IdVerdict,
        val pending: List<String>,
    )

    /**
     * El motor común (identificación automática, «Volver a buscar coincidencias», la revisión de toda la Biblioteca y
     * la búsqueda manual): puentes, números de otros catálogos y búsqueda por texto con todos los títulos. [first]: lo
     * que escribiste en la búsqueda manual (se consulta antes que nada). [workId] null: no se guarda nada.
     */
    private suspend fun find(g: Gathered, run: Run, workId: String?, first: List<String> = emptyList()): Found {
        val learned = mutableListOf<KnownTitle>()
        val external = LinkedHashSet(g.external)
        val results = LinkedHashMap<Int, MalEntry>()
        var verdict = IdentityScorer.evaluate(g.facts(), emptyList())
        var pending = emptyList<String>()
        // Lo escrito en la búsqueda manual se consulta siempre (quieres ver sus resultados); lo demás, hasta encontrarla.
        val must = first.map(TitleQueries::simple).toSet()

        /** Consulta [plan] en MyAnimeList por orden, hasta encontrarla o agotar el límite del intento. */
        suspend fun malRound(plan: List<String>, facts: WorkFacts) {
            pending = plan.distinctBy(TitleQueries::simple).filter { "mal:${TitleQueries.simple(it)}" !in run.queried }
            while (pending.isNotEmpty() && run.failure == null && (verdict.confidence != IdConfidence.HIGH || TitleQueries.simple(pending.first()) in must)) {
                if (run.mal >= run.budget.mal) break
                val q = pending.first()
                pending = pending.drop(1)
                val k = "mal:${TitleQueries.simple(q)}"
                val cached = if (run.force) null else cachedSearch(q)
                var pages = 0
                val found = cached ?: try {
                    // M4.3 §8: si la primera página está llena y ninguna tiene sus títulos, se miran las siguientes
                    // (con un límite: los títulos muy comunes devuelven cientos).
                    val all = ArrayList<MalEntry>()
                    var more = true
                    while (more && pages < run.budget.pages) {
                        val (page, next) = search(q, all.size)
                        pages++
                        run.requests++
                        all += page
                        delay(spacingMs)
                        // Una candidata que no es la obra (mismo autor, pista, homónima con otros autores) no corta.
                        // M4.4 §4.3: tampoco una con solo un nombre poco distintivo ni un número de otro catálogo que algo contradice.
                        more = next && page.isNotEmpty() && IdentityScorer.evaluate(facts, all).candidates
                            .none { !it.conflict && ((it.exactTitle && it.supported) || it.byExternalId) }
                    }
                    run.mal++
                    all.also { remember(q, it) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val (status, message) = classify(e)
                    run.failure = status
                    run.failureMessage = message
                    run.queries += IdDiagnostic.Query("MyAnimeList", q, "error: $message")
                    pending = listOf(q) + pending
                    break
                }
                run.queried += k
                // M4.3 §8: el texto que se consultó de verdad (MyAnimeList corta las búsquedas largas).
                val sent = MalClient.searchText(q)
                run.queries += IdDiagnostic.Query(
                    "MyAnimeList", q,
                    "${found.size} resultados" + (if (pages > 1) " ($pages páginas)" else "") + (if (sent != q.trim()) " — consultado como «$sent»" else ""),
                    cached = cached != null,
                )
                found.forEach { results.putIfAbsent(it.id, it) }
                verdict = IdentityScorer.evaluate(facts, results.values.toList())
            }
        }

        // M4.3 §11: lo que escribes va directamente a MyAnimeList, antes que los catálogos puente (antes esperaba a
        // MangaDex y MangaUpdates, y con un título en español podía no llegar a buscarse lo escrito).
        if (first.isNotEmpty()) malRound(first, g.facts())
        val leftFirst = pending
        if (external.isNotEmpty()) run.notes += "Número de MyAnimeList que ya da otro catálogo: ${external.joinToString()}."
        // Puentes: MangaDex (da el número de MyAnimeList) y MangaUpdates (da los nombres en otros idiomas).
        if (external.isEmpty() && run.failure == null) bridges(g, learned, external, run)
        if (learned.isNotEmpty() && workId != null) learned.groupBy { it.ref ?: PROVIDER_REF }.forEach { (ref, list) -> rememberTitles(workId, list.map { it.text }, WorkTitleEntity.PROVIDER, ref) }
        // M4.3 §6: si sigue sin conocerse ningún título que no sea español, las fuentes instaladas que más usas pueden
        // tener la obra con sus otros nombres. Solo lo que pides tú (cuesta consultas a esas fuentes).
        if (run.force && run.failure == null && external.isEmpty() && (g.titles + learned).all { TitleKeys.looksSpanish(it.text) }) otherSources(g, learned, run)

        val facts = g.facts(learned, external)
        // Por número (el que da otro catálogo).
        for (id in external.take(2)) {
            if (id in facts.rejected) continue
            try {
                byId(id)?.let { results[it.id] = it }
                run.queries += IdDiagnostic.Query("MyAnimeList (número)", id.toString(), if (results.containsKey(id)) "encontrada" else "no existe")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Un número que MyAnimeList ya no tiene (borrado o fusionado) no impide buscar por títulos.
                run.queries += IdDiagnostic.Query("MyAnimeList (número)", id.toString(), "error: ${safe(e, "sin respuesta")}")
            }
            run.requests++
            delay(spacingMs)
        }
        verdict = IdentityScorer.evaluate(facts, results.values.toList())
        // M4.2 §1.8: los nombres que no se consultan, con el motivo (el diagnóstico no los da por consultados).
        (g.titles + learned).map { it.text }.filter { it.trim().length < 3 }.takeIf { it.isNotEmpty() }
            ?.let { run.notes += "No se buscan en MyAnimeList (menos de 3 caracteres, no lo admite): ${it.joinToString(", ")}." }
        // Por texto, en el orden que mejor entiende MyAnimeList.
        if (run.failure == null) malRound(leftFirst + malPlan(g.titles + learned), facts) else pending = leftFirst + malPlan(g.titles + learned)
        return Found(learned, external, results.values.toList(), verdict, pending)
    }

    /**
     * Búsqueda manual desde la ficha: el mismo motor que la identificación automática (todos los títulos, la ficha
     * completa de la fuente, MangaDex y MangaUpdates), empezando por lo que escribiste. No vincula ni guarda nada:
     * eliges tú. Devuelve las candidatas que se parecen (las mejores primero) y el resto de resultados.
     */
    suspend fun candidates(workId: String, typed: String, shown: List<String> = emptyList()): Pair<List<IdCandidate>, List<MalEntry>> = gate.withLock {
        val notes = mutableListOf<String>()
        val g = gather(workId, fetchDetails = true, notes = notes, allLinked = true) ?: return@withLock emptyList<IdCandidate>() to emptyList()
        val extra = (listOf(KnownTitle(typed.trim(), "Lo que escribiste")) + shown.map { KnownTitle(it, "Ficha abierta") })
            .filter { it.text.isNotBlank() }.distinctBy { TitleKeys.exact(it.text) }
            .filter { t -> g.titles.none { TitleKeys.exact(it.text) == TitleKeys.exact(t.text) } }
        val withTyped = Gathered(g.title, g.titles + extra, g.origin, g.authors, g.year, g.external, g.rejected, g.missingDetails, g.refs)
        // M4.2: lo pides tú: consulta de nuevo (sin las respuestas guardadas de los últimos 30 minutos).
        val run = Run(MANUAL, emptySet(), force = true, mode = "manual: «${typed.trim()}»")
        run.notes += notes
        val found = find(withTyped, run, workId = null, first = TitleQueries.variants(typed).take(2))
        // M4.3 §12: la búsqueda manual deja su propio diagnóstico (no se guarda en la obra: no cambia su estado).
        val ids = found.verdict.candidates.map { it.entry.id }.toSet()
        val rest = found.results.filter { it.id !in ids && it.id !in g.rejected }
        manualDiagnostics[workId] = IdDiagnostic(
            at = now(),
            titles = (withTyped.titles + found.learned).map { IdDiagnostic.Item(it.text, it.from, TitleKeys.spanish(it.text).label) },
            queries = run.queries,
            pending = found.pending,
            candidates = found.verdict.candidates.take(MAX_CANDIDATES).map { c ->
                IdDiagnostic.Candidate(c.entry.id, c.entry.title, "${c.score} puntos: ${c.reasons.joinToString(", ")}")
            } + found.verdict.discarded.map { (e, why) -> IdDiagnostic.Candidate(e.id, e.title, "descartada: $why") }.take(MAX_DISCARDED),
            notes = run.notes,
            requests = run.requests,
            result = run.failureMessage ?: "${found.verdict.candidates.size} candidatas y ${rest.size} resultados más para elegir.",
            engine = ENGINE,
            mode = run.mode,
        )
        run.failureMessage?.takeIf { found.results.isEmpty() }?.let { throw java.io.IOException(it) }
        found.verdict.candidates to rest
    }

    /** M4.3 §12: el diagnóstico de la última búsqueda manual de cada obra (solo mientras la app sigue abierta). */
    private val manualDiagnostics = java.util.Collections.synchronizedMap(
        object : LinkedHashMap<String, IdDiagnostic>() {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, IdDiagnostic>?) = size > 20
        },
    )

    fun manualDiagnosis(workId: String): IdDiagnostic? = manualDiagnostics[workId]

    /** ¿Lo guardado sigue valiendo sin volver a buscar (intentos automáticos)? */
    private fun fresh(record: MalIdentifyEntity): Boolean {
        val age = now() - record.checkedAt
        return when (record.statusOf) {
            IdStatus.NOT_FOUND, IdStatus.INSUFFICIENT -> age < RETRY_NOT_FOUND_MS
            IdStatus.INCOMPLETE -> age < RETRY_INCOMPLETE_MS
            IdStatus.CONNECTION, IdStatus.ERROR -> age < RETRY_ERROR_MS
            IdStatus.RATE_LIMITED -> age < RETRY_RATE_LIMIT_MS
            IdStatus.TO_CONFIRM, IdStatus.MULTIPLE, IdStatus.CONFLICT -> true
            IdStatus.LINKED -> false
        }
    }

    /** El mensaje de un error, sin direcciones con parámetros, cookies, claves ni correos (va al diagnóstico que se copia). */
    private fun safe(e: Throwable, fallback: String): String =
        e.message?.let { com.mangamanhwa.app.data.extensions.ExtensionHealth.sanitize(it).take(200) } ?: fallback

    /** Qué tipo de fallo es (nunca es «sin coincidencias»). */
    private fun classify(e: Exception): Pair<IdStatus, String> = when {
        e is java.net.UnknownHostException || e is java.net.ConnectException || e is java.net.SocketTimeoutException ->
            IdStatus.CONNECTION to "No se pudo llegar a MyAnimeList (conexión). Se intentará más tarde."
        e.message?.contains("esperar") == true || e.message?.contains("429") == true ->
            IdStatus.RATE_LIMITED to "MyAnimeList pide esperar un poco: se continuará más tarde por donde iba."
        else -> IdStatus.ERROR to "MyAnimeList no respondió bien (${safe(e, "error")}). Se intentará más tarde."
    }

    private suspend fun fail(
        workId: String,
        previous: MalIdentifyEntity?,
        key: String,
        status: IdStatus,
        message: String,
        g: Gathered,
        run: Run,
        pending: List<String>,
        learned: List<KnownTitle> = emptyList(),
        verdict: IdVerdict? = null,
    ): Outcome {
        val diagnostic = IdDiagnostic(
            at = now(),
            titles = (g.titles + learned).map { IdDiagnostic.Item(it.text, it.from, TitleKeys.spanish(it.text).label) },
            queries = run.queries,
            pending = pending,
            notes = run.notes,
            requests = run.requests,
            result = message,
            engine = ENGINE,
            mode = run.mode,
        )
        // Un fallo no borra lo que ya se sabía (una candidata por confirmar, un conflicto): solo lo que no terminó.
        if (previous == null || previous.engine < ENGINE || previous.statusOf.unfinished || previous.statusOf == IdStatus.NOT_FOUND || previous.statusOf == IdStatus.INSUFFICIENT) {
            dao.upsert(
                MalIdentifyEntity(workId, status.name, 0, "", "", message, key, now(), previous?.rejected.orEmpty(), ENGINE, run.queried.joinToString("\n"), diagnostic.encode()),
            )
        }
        return Outcome(status, verdict, message = message, requests = run.requests, diagnostic = diagnostic)
    }

    /**
     * Las consultas a MyAnimeList, por orden: los títulos en inglés o romanizados, luego los originales (coreano,
     * japonés, chino) y al final los traducidos al español; primero tal cual y después sus variantes (sin lo que va
     * entre paréntesis, sin signos).
     */
    private fun malPlan(titles: List<KnownTitle>): List<String> {
        val ranked = rank(titles).map { it.text }
        val first = ranked.flatMap { TitleQueries.variants(it).take(1) }
        val second = ranked.flatMap { TitleQueries.variants(it).drop(1).take(1) }
        return (first + second).filter { it.trim().length >= 3 }.distinctBy(TitleQueries::simple)
    }

    private fun rank(titles: List<KnownTitle>): List<KnownTitle> = titles.withIndex().sortedWith(
        compareBy({ (_, t) -> if (!TitleKeys.isLatin(t.text)) 1 else if (TitleKeys.looksSpanish(t.text)) 2 else 0 }, { it.index }),
    ).map { it.value }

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
     * títulos se guardan ([afterLink] trae después, fuera del cerrojo, sus metadatos públicos y la portada). Devuelve el aviso de conflicto si ese número ya es de otra obra (entonces no se
     * guarda nada: ni títulos ni autores de la candidata).
     */
    private suspend fun link(workId: String, entry: MalEntry, prefer: Boolean): String? {
        if (!refsLock.withLock { works.attach(workId, MalIds.of(entry.id), prefer = prefer) }) return conflictMessage(entry)
        rememberTitles(workId, listOf(entry.title) + entry.altTitles, WorkTitleEntity.MAL, MalIds.of(entry.id))
        rememberPeople(workId, entry)
        return null
    }

    /** Tras vincular (fuera de [gate]): sus metadatos públicos (estado de publicación) y la portada, si la que tiene no sirve. */
    private suspend fun afterLink(workId: String, malId: Int) {
        runCatching { repository.malMeta.get(malId) }.onFailure { if (it is CancellationException) throw it }
        runCatching { repository.covers.resolve(workId) }.onFailure { if (it is CancellationException) throw it }
    }

    /** El número de [entry] ya pertenece a otra obra: cuál es (para resolverlo tú). */
    suspend fun conflictMessage(entry: MalEntry): String {
        val other = works.workIdOf(MalIds.of(entry.id))
        val otherTitle = other?.let { db.libraryDao().get(it)?.title ?: db.workDao().work(it)?.title }
        val where = if (other != null && db.libraryDao().get(other) != null) "en tu Biblioteca" else "fuera de la Biblioteca (quitada antes)"
        return "El número ${entry.id} de MyAnimeList («${entry.title}») ya está vinculado a otra obra" +
            (otherTitle?.let { " («$it», $where)" } ?: "") + ". No se ha cambiado nada: revisa cuál es la correcta y desvincula la otra."
    }

    /** M4: los autores de MyAnimeList (con su papel), para identificar y distinguir obras con el mismo título. */
    private suspend fun rememberPeople(workId: String, entry: MalEntry) {
        val credits = entry.credits.ifEmpty { entry.authors.map { com.mangamanhwa.app.data.people.Credit(it) } }
        runCatching { repository.people.save(workId, com.mangamanhwa.app.data.people.WorkPersonEntity.SOURCE_MAL, credits) }
            .onFailure { if (it is CancellationException) throw it }
    }

    /** Vinculada a mano (búsqueda por título, número o enlace): se registra como confirmada, sin consultar nada. */
    /** [replaced]: los números que tenía antes (M4.4: no se le vuelven a proponer; el elegido ahora deja de estar rechazado). */
    suspend fun markLinked(workId: String, entry: MalEntry, replaced: List<Int> = emptyList()) = gate.withLock {
        rememberPeople(workId, entry)
        val previous = dao.get(workId)
        val rejected = (previous?.rejectedIds.orEmpty() + replaced - entry.id).joinToString("|")
        dao.upsert(
            MalIdentifyEntity(workId, IdStatus.LINKED.name, entry.id, entry.title, entry.id.toString(), BY_YOU, previous?.titlesKey.orEmpty(), now(), rejected, ENGINE, previous?.queried.orEmpty(), previous?.diagnostic.orEmpty()),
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
                when {
                    left.isEmpty() -> IdStatus.NOT_FOUND.name
                    left.size > 1 -> IdStatus.MULTIPLE.name
                    else -> IdStatus.TO_CONFIRM.name
                },
                left.firstOrNull() ?: 0, nextTitle, left.joinToString("|"),
                if (left.isEmpty()) "Rechazaste la candidata; no hay otras." else "Rechazaste una candidata; quedan otras por revisar.",
                previous?.titlesKey.orEmpty(), now(), rejected.joinToString("|"), ENGINE, previous?.queried.orEmpty(), previous?.diagnostic.orEmpty(),
            ),
        )
    }

    private fun kindLabel(kind: String): String = when (kind) {
        WorkTitleEntity.MAL -> "MyAnimeList"
        WorkTitleEntity.USER -> "Alias tuyo"
        WorkTitleEntity.PROVIDER -> "Guardado de las fuentes y catálogos"
        else -> "Guardado ($kind)"
    }

    private fun serviceLabel(service: String): String = when (service.uppercase()) {
        "MANGAUPDATES" -> "MangaUpdates"
        "ANILIST" -> "AniList"
        else -> service
    }

    companion object {
        /** Versión del motor (M4 = 0; M4.1 = 2). Lo guardado por una versión anterior se vuelve a buscar. */
        /** 3: M4.2 (nombres de la descripción en cualquier formato, MangaDex en todos los idiomas): repite lo anterior. */
        /** 4: M4.3 (listas largas de nombres, fichas no leídas que antes contaban como leídas): repite los negativos. */
        const val ENGINE = 4
        private const val DETAILS_FAILED = "No se pudo leer la ficha completa"
        const val RETRY_NOT_FOUND_MS = 7 * 24 * 60 * 60 * 1000L
        const val RETRY_INCOMPLETE_MS = 6 * 60 * 60 * 1000L
        const val RETRY_ERROR_MS = 60 * 60 * 1000L
        const val RETRY_RATE_LIMIT_MS = 30 * 60 * 1000L
        private const val QUERY_CACHE_MS = 30 * 60 * 1000L

        /** Consultas por intento automático (al añadir una obra o abrir su ficha). */
        val AUTOMATIC = Budget(mal = 6, mangaDex = 3, mangaUpdates = 2, pages = 2)
        /** Consultas por intento pedido por ti («Volver a buscar coincidencias», revisión de vinculaciones). */
        val MANUAL = Budget(mal = 12, mangaDex = 10, mangaUpdates = 6, pages = 4)

        private const val MAX_LINKED_DETAILS = 2
        /** M4.3 §6: fuentes instaladas que se miran (y fichas que se leen) cuando solo se conocen títulos en español. */
        private const val MAX_OTHER_SOURCES = 3
        private const val OTHER_SOURCE_MS = 10_000L
        const val HINT_FROM = "Pista de otra fuente instalada"
        /** Procedencia de los títulos de las fuentes y catálogos cuando no se sabe cuál fue (versiones anteriores). */
        const val PROVIDER_REF = "provider"
        /** M4.4 §6: el motivo de una vinculación elegida por ti (la revisión preventiva nunca la cambia). */
        const val BY_YOU = "Vinculada por ti."
        const val STALE_NOTE = "Se buscó con los datos de una vinculación de MyAnimeList que ya no es la de la obra: se volverá a buscar."
        private const val MAX_CANDIDATES = 5
        private const val MAX_DISCARDED = 8
        private const val MAX_SAVED_TITLES = 20
    }
}
