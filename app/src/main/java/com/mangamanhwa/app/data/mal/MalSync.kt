package com.mangamanhwa.app.data.mal

import androidx.core.content.edit
import com.mangamanhwa.app.data.works.ChapterClassifier
import com.mangamanhwa.app.data.works.Coverage
import com.mangamanhwa.app.data.works.CoverageState
import com.mangamanhwa.app.data.works.ProviderCandidate
import com.mangamanhwa.app.data.works.ProviderRanking
import android.content.Context
import com.mangamanhwa.app.data.Chapter
import com.mangamanhwa.app.data.MdLookup
import com.mangamanhwa.app.data.extensions.SourceInfo
import com.mangamanhwa.app.data.Manga
import com.mangamanhwa.app.data.MangaRepository
import com.mangamanhwa.app.data.ReadingStatus
import com.mangamanhwa.app.data.SourcePriority
import com.mangamanhwa.app.data.MalIds
import com.mangamanhwa.app.data.MalOptions
import com.mangamanhwa.app.data.isMangaDexId
import com.mangamanhwa.app.data.extensions.ExtIds
import com.mangamanhwa.app.data.local.AppDatabase
import com.mangamanhwa.app.data.local.LibraryEntity
import com.mangamanhwa.app.data.works.SearchOutcome
import com.mangamanhwa.app.data.works.SourceCheckEntity
import com.mangamanhwa.app.data.works.TitleQueries
import com.mangamanhwa.app.data.works.WorkTitleEntity
import com.mangamanhwa.app.ui.explore.normalizeTitle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.floor

/** Cómo va una sincronización o importación (para mostrarlo en Ajustes). */
data class MalSyncState(
    val running: Boolean = false,
    val progress: String? = null,
    /** Resultado de la última vez ("12 obras sincronizadas", o el error). */
    val message: String? = null,
    val lastSync: Long = 0,
    val autoSync: Boolean = true,
    /** Obras de la lista de MyAnimeList que no se encontraron al importar (para enseñarlas). */
    val notFound: List<String> = emptyList(),
    /** Obras con una fuente propuesta que tiene más capítulos (se confirma en su ficha). */
    val suggested: List<String> = emptyList(),
    /** Obras con cambios de Shiori sin enviar a esta cuenta (se envían al volver la conexión). */
    val pending: Int = 0,
    /** M6.1: obras vinculadas a mano con «Sincronizar sola» apagada que esperan a que pulses «Sincronizar ahora». */
    val waiting: Int = 0,
    /** Obras cuya entrada de MyAnimeList es dudosa y espera que el usuario la confirme en su ficha. */
    val toConfirm: List<String> = emptyList(),
    /** Últimos errores al enviar (título y motivo), el más reciente primero. */
    val errors: List<String> = emptyList(),
)

/**
 * Sincronización en los dos sentidos entre la biblioteca de Shiori y la lista de MyAnimeList:
 * - Lo que cambia en Shiori (estado, capítulos leídos) se envía a MyAnimeList a los pocos segundos.
 * - Al sincronizar, lo que se cambió más tarde en MyAnimeList pasa a Shiori, y los capítulos
 *   leídos allí se marcan al abrir la ficha de la obra. Los capítulos leídos solo avanzan.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class MalSync(
    context: Context,
    val client: MalClient,
    private val db: AppDatabase,
    private val repository: MangaRepository,
    private val scope: CoroutineScope,
    private val providers: ReadingProviders = RepositoryProviders(repository),
    /** Pausa entre peticiones a MyAnimeList y MangaDex (para respetar sus límites). */
    private val spacingMs: Long = REQUEST_SPACING_MS,
    /** Dónde se busca fuente primero (Ajustes > MyAnimeList). */
    private val priorityOf: suspend () -> SourcePriority = { SourcePriority.MANGADEX_FIRST },
    /** Qué se sincroniza (Ajustes > MyAnimeList). */
    private val optionsOf: suspend () -> MalOptions = { MalOptions() },
    /** Quedaron cambios sin enviar: se programa el envío para cuando vuelva la conexión. */
    private val onPending: suspend () -> Unit = {},
) {
    private val dao get() = db.malLinkDao()
    private val prefs = context.getSharedPreferences(MalClient.PREFS, Context.MODE_PRIVATE)
    private val lock = Mutex()
    private val pending = LinkedHashSet<String>()
    private var pushJob: Job? = null

    private val _state = MutableStateFlow(
        MalSyncState(lastSync = prefs.getLong(KEY_LAST_SYNC, 0), autoSync = prefs.getBoolean(KEY_AUTO, true)),
    )
    val state: StateFlow<MalSyncState> = _state.asStateFlow()

    /** Sincronizar sola cada pocas horas (al abrir la app y con la revisión de novedades). */
    var autoSync: Boolean
        get() = prefs.getBoolean(KEY_AUTO, true)
        set(value) {
            prefs.edit().putBoolean(KEY_AUTO, value).apply()
            _state.update { it.copy(autoSync = value) }
        }

    private val works get() = repository.works

    /** M4: identifica las obras en el catálogo de MyAnimeList con todos sus títulos (ver [MalIdentifier]). */
    val identifier = MalIdentifier(
        db, repository, search = { q, offset -> client.searchPage(q, offset) }, byId = { client.byId(it) }, spacingMs = spacingMs,
        mangaDex = { providers.mangaDexTitlesOrFail(it) },
    )

    /** Vínculo de la obra [id] (identidad o referencia). */
    fun observeLink(id: String): Flow<MalLinkEntity?> = works.observeWorkId(id).flatMapLatest { workId ->
        workId?.let { dao.observe(it) } ?: kotlinx.coroutines.flow.flowOf(null)
    }

    /**
     * Shiori cambió estas obras: se envían a MyAnimeList a los pocos segundos, agrupadas (marcar diez
     * capítulos seguidos es un solo envío). Sin internet quedan pendientes para la próxima sincronización.
     */
    fun schedulePush(mangaIds: Collection<String>) {
        if (!client.connected || mangaIds.isEmpty()) return
        synchronized(pending) {
            pending += mangaIds
            pushJob?.cancel()
            pushJob = scope.launch {
                delay(PUSH_DELAY_MS)
                val ids = synchronized(pending) { pending.toList().also { pending.clear() } }
                // Una vez sacadas de la cola se envían sí o sí, aunque llegue otro cambio entretanto.
                withContext(NonCancellable) {
                    lock.withLock {
                        ids.forEach { id ->
                            runCatching { push(id) }.onFailure { e -> failed(id, e) }
                            delay(spacingMs)
                        }
                    }
                    refreshQueue()
                }
            }
        }
    }

    /** No se pudo enviar: queda pendiente (se reintenta al volver la conexión y al sincronizar). */
    private suspend fun failed(mangaId: String, e: Throwable) {
        if (e is CancellationException) throw e
        runCatching { dao.setDirty(mangaId, true) }
        val title = runCatching { db.libraryDao().get(mangaId)?.title }.getOrNull() ?: mangaId
        val why = when (e) {
            is java.net.UnknownHostException, is java.net.ConnectException -> "sin conexión"
            is java.net.SocketTimeoutException -> "MyAnimeList no respondió a tiempo"
            else -> e.message?.take(120) ?: e.javaClass.simpleName
        }
        _state.update { it.copy(errors = (listOf("«$title»: $why") + it.errors).distinct().take(MAX_ERRORS)) }
        runCatching { if (optionsOf().pushOnReconnect) onPending() }
    }

    /**
     * Envía los cambios pendientes de la cuenta conectada (los que fallaron, p. ej. sin internet). Lo usa
     * el envío al volver la conexión. Devuelve cuántos siguen pendientes.
     */
    suspend fun pushPending(): Int {
        if (!client.connected) return 0
        lock.withLock {
            val account = account()
            dao.all().filter { it.dirty && it.malId > 0 && it.account == account }.forEach { link ->
                runCatching { push(link.mangaId) }.onFailure { e ->
                    if (e is CancellationException) throw e
                    runCatching { dao.setDirty(link.mangaId, true) }
                }
                delay(spacingMs)
            }
        }
        runCatching { drainLinkQueue() }.onFailure { if (it is CancellationException) throw it }
        return refreshQueue()
    }

    /** Recuenta lo pendiente y lo que espera confirmación (para Ajustes). Devuelve lo pendiente. */
    suspend fun refreshQueue(): Int {
        val links = runCatching { dao.all() }.getOrElse { return 0 }
        val account = client.knownAccountId
        val library = db.libraryDao().getAll().associateBy { it.mangaId }
        val mine = links.filter { it.malId > 0 && it.account == account && it.mangaId in library }
        // M6.1: las que esperan a que sincronices tú no son envíos fallidos (no se reintentan solas). Se cuentan aunque
        // «Desconectar» haya olvidado qué faltaba por enviar: siguen esperando.
        val waitingIds = if (autoSync) emptySet() else mine.filter { manualAddFor(it)?.waiting == true }.mapTo(HashSet()) { it.mangaId }
        val waiting = waitingIds.size
        val pendingCount = mine.count { it.dirty && it.mangaId !in waitingIds }
        val toConfirm = links.filter { it.malId == 0 && it.proposedMalId > 0 && it.mangaId in library && it.account == account }
            .mapNotNull { library[it.mangaId]?.title }.sorted()
        _state.update { it.copy(pending = pendingCount, waiting = waiting, toConfirm = toConfirm, errors = if (pendingCount == 0) emptyList() else it.errors) }
        return pendingCount
    }

    /** Envía ya una obra (para las pruebas; la app usa [schedulePush]). */
    internal suspend fun pushNow(mangaId: String) = lock.withLock { push(mangaId) }

    /**
     * Vincula a mano una obra con su entrada de MyAnimeList y le envía su estado. [alias]: texto
     * con el que el usuario la encontró, que se guarda como otro título de la obra (para buscarla).
     */
    suspend fun link(id: String, entry: MalEntry, alias: String? = null) {
        val account = account()
        val workId = works.ensure(id, entry.title)
        // M6 §4: el cambio de números no se cruza con la reparación de «Comprobar vinculaciones».
        val replaced = identifier.refsLock.withLock {
            val old = works.malRefs(workId).filter { it != entry.id }
            // Elegida a mano: pasa a ser su número de MyAnimeList preferido. M4.1: antes se ignoraba si ese número ya era
            // de otra obra (quedaba un vínculo sin identidad). Si la otra ya no está en la Biblioteca, lo eliges tú: pasa
            // a esta; si está, no se cambia nada y se explica el conflicto.
            if (!works.attach(workId, MalIds.of(entry.id), prefer = true)) {
                val other = works.workIdOf(MalIds.of(entry.id))
                if (other != null && db.libraryDao().get(other) != null) throw IllegalStateException(identifier.conflictMessage(entry))
                works.reassign(workId, MalIds.of(entry.id))
                other?.let { identifier.forget(it, entry.id) }
            }
            // M4.4 §3.2: la vinculación anterior se retira con lo que solo venía de ella (antes se quedaban sus nombres).
            old.forEach { identifier.forget(workId, it) }
            // El vínculo anterior (si lo había) se sustituye; lo leído en Shiori se envía a la cuenta (dirty).
            dao.upsert(MalLinkEntity(workId, entry.id, entry.title, entry.chaptersRead, System.currentTimeMillis(), dirty = true, account = account))
            old
        }
        identifier.rememberTitles(workId, listOf(entry.title) + entry.altTitles, WorkTitleEntity.MAL, MalIds.of(entry.id))
        alias?.trim()?.takeIf { isAliasCandidate(it) }?.let { saveAlias(workId, it) }
        // M4: queda como identificación confirmada por ti (la revisión no la vuelve a buscar ni la cambia).
        identifier.markLinked(workId, entry, replaced = replaced)
        identifier.history(
            workId, if (replaced.isEmpty()) MalHistoryEntity.LINK else MalHistoryEntity.CORRECTION, entry.id,
            "Elegida por ti: «${entry.title}»" + (if (replaced.isEmpty()) "." else ", en lugar de ${replaced.joinToString(", ") { "nº $it" }}."),
        )
        // M6-1 §3.1: con la sincronización automática desactivada, la vinculación se queda en Shiori (pendiente, dirty) hasta
        // que sincronices tú, como dicen los tutoriales; antes se enviaba igual. Que la elegiste tú (se añade a tu lista
        // aunque «Añadir obras nuevas» esté apagado) se guarda hasta que llegue: no se pierde si el envío falla o espera.
        // M6.1 §1: y ningún envío automático (pendientes, vuelta de la conexión, arranque, cambios de la obra) se la adelanta.
        // M6.1 §3.2: con el número y la cuenta de esta elección; si cambian (otro número, «Esta no es mi obra», otra
        // cuenta), deja de valer. Con «Sincronizar sola» apagada espera a que sincronices tú; si no, ya la autorizaste.
        putManualAdd(ManualAdd(workId, entry.id, account, waiting = !autoSync))
        if (autoSync) runCatching { lock.withLock { push(workId, add = true) } }.onFailure { e -> failed(workId, e) }
        refreshQueue()
    }

    /**
     * M4.2 §1.7: el número que encontró la identificación de [id] ya es de otra obra (de la Biblioteca o quitada antes).
     * Null si no hay conflicto (o si ya se resolvió).
     */
    suspend fun conflict(id: String): MalConflict? {
        val workId = works.workIdOf(id) ?: id
        if (works.malRef(workId) != null) return null
        val record = db.malIdentifyDao().get(workId)?.takeIf { it.statusOf == IdStatus.CONFLICT && it.malId > 0 } ?: return null
        val other = works.workIdOf(MalIds.of(record.malId))?.takeIf { it != workId } ?: return null
        val inLibrary = db.libraryDao().get(other)
        return MalConflict(
            record.malId, record.malTitle, other, inLibrary?.title ?: db.workDao().work(other)?.title ?: other,
            otherInLibrary = inLibrary != null, otherRef = works.readRef(other),
        )
    }

    /**
     * M4.2 §1.7: pasa el número de MyAnimeList de la otra obra a [id] (solo cuando lo confirmas). La otra obra conserva
     * todo lo demás (progreso, historial, descargas…); solo deja de tener ese número. No envía nada a MyAnimeList.
     */
    suspend fun moveLink(id: String): Boolean {
        val c = conflict(id) ?: return false
        val workId = works.workIdOf(id) ?: id
        val account = account()
        val entry = client.byId(c.malId) ?: return false
        works.reassign(workId, MalIds.of(c.malId))
        forgetPendingAdd(workId)
        forgetPendingAdd(c.otherWorkId)
        // M4.4 §3.2: la otra obra pierde también los nombres, autores y portada que solo venían de ese número.
        identifier.forget(c.otherWorkId, c.malId)
        identifier.history(workId, MalHistoryEntity.CORRECTION, c.malId, "Pasada aquí la vinculación que tenía «${c.otherTitle}».")
        identifier.rememberTitles(workId, listOf(entry.title) + entry.altTitles, WorkTitleEntity.MAL, MalIds.of(entry.id))
        dao.get(c.otherWorkId)?.takeIf { it.malId == c.malId }?.let { dao.upsert(it.copy(malId = 0, malTitle = "", dirty = false)) }
        // Con el estado local como ya sincronizado: la próxima sincronización no envía el estado de Shiori como si fuera
        // un cambio tuyo (si difiere, gana el de MyAnimeList, como en cualquier obra vinculada).
        val local = db.libraryDao().get(workId)?.status
        dao.upsert(MalLinkEntity(workId, entry.id, entry.title, entry.chaptersRead, System.currentTimeMillis(), dirty = false, account = account, syncedStatus = local))
        identifier.markLinked(workId, entry)
        // La otra deja de contar como vinculada en el diagnóstico y no se le vuelve a proponer ese número.
        identifier.reject(c.otherWorkId, c.malId)
        refreshQueue()
        return true
    }

    /**
     * La entrada propuesta para la obra [id] (coincidencia dudosa) es la correcta: se vincula y se
     * añade a la lista, como al vincular a mano. M4.4 §7.2: [shown] es el número que viste en la ficha; si mientras tanto
     * la propuesta cambió (otra búsqueda), no se vincula nada y se pide que la vuelvas a mirar.
     */
    suspend fun confirmProposal(id: String, shown: Int): Boolean = decisions.withLock {
        val workId = works.workIdOf(id) ?: id
        val proposed = dao.get(workId)?.proposedMalId?.takeIf { it > 0 } ?: return@withLock false
        if (proposed != shown) throw IllegalStateException(PROPOSAL_CHANGED)
        val entry = client.byId(proposed) ?: throw IllegalStateException("No se pudo leer la entrada de MyAnimeList (¿sin conexión?). La propuesta sigue pendiente.")
        link(workId, entry)
        true
    }

    /** No es esa: no se vuelve a proponer la misma (se puede vincular a mano otra). Solo la que viste ([shown]). */
    suspend fun rejectProposal(id: String, shown: Int) = decisions.withLock {
        val workId = works.workIdOf(id) ?: id
        val link = dao.get(workId) ?: return@withLock
        if (link.malId == 0 && link.proposedMalId > 0) {
            if (link.proposedMalId != shown) throw IllegalStateException(PROPOSAL_CHANGED)
            dao.upsert(link.copy(proposedMalId = -link.proposedMalId, malTitle = ""))
            // M4: tampoco la vuelve a proponer la identificación (ni la revisión de toda la Biblioteca).
            identifier.reject(workId, link.proposedMalId)
            identifier.history(workId, MalHistoryEntity.REJECT, link.proposedMalId, "«No es esta» a la propuesta «${link.malTitle}».")
        }
        refreshQueue()
    }

    /**
     * M4.4 §5: «Esta no es mi obra». La obra [id] deja de estar vinculada con su número de MyAnimeList: se retira con lo
     * que solo venía de él ([MalIdentifier.forget]) y no se vuelve a proponer. La lectura, la Biblioteca, los alias y la
     * portada elegida a mano no cambian, y en tu lista de MyAnimeList no se toca nada: si la entrada pudo llegar a tu
     * lista, el resultado lo dice ([NotMine.mayBeInList]) para ofrecer quitarla aparte ([removeEntryFromList]).
     */
    suspend fun notMine(id: String): NotMine? = decisions.withLock {
        val workId = works.workIdOf(id) ?: id
        val link = dao.get(workId)
        val malId = works.malRef(workId) ?: link?.malId?.takeIf { it > 0 } ?: return@withLock null
        val mine = link?.takeIf { it.malId == malId }
        val mayBeInList = mine != null && client.connected && isOwned(mine) && !mine.offList && (mine.syncedStatus != null || mine.dirty)
        // M6.1 §3.1: lo que estaba por enviar de esa vinculación ya no se envía.
        forgetPendingAdd(workId)
        identifier.forget(workId, malId)
        identifier.reject(workId, malId)
        identifier.history(workId, MalHistoryEntity.REJECT, malId, "«Esta no es mi obra»: retirada la vinculación con «${mine?.malTitle.orEmpty()}».")
        dao.upsert(
            MalLinkEntity(workId, 0, "", checkedAt = System.currentTimeMillis(), proposedMalId = -malId, account = mine?.account),
        )
        refreshQueue()
        NotMine(malId, mine?.malTitle.orEmpty(), mayBeInList)
    }

    /**
     * M4.4 §5: quita la entrada [malId] de tu lista de MyAnimeList. Solo tras «Esta no es mi obra» y con una confirmación
     * aparte (nunca la llama otra cosa). Si falla, no cambia nada y se puede reintentar.
     */
    suspend fun removeEntryFromList(malId: Int): Result<Unit> = lock.withLock {
        if (!client.connected) return@withLock Result.failure(java.io.IOException("Conecta tu cuenta de MyAnimeList para quitarla de tu lista."))
        runCatching { client.removeFromList(malId, account = account()) }.onFailure { if (it is CancellationException) throw it }
    }

    /** M4.4 §5: por qué está vinculada (lo que anotó la identificación o «elegida por ti»). */
    suspend fun linkReason(id: String): String? = db.malIdentifyDao().get(works.workIdOf(id) ?: id)?.reason?.ifBlank { null }

    /** M4.4 §7.2: confirmar y rechazar propuestas, de una en una (dos pulsaciones seguidas no se cruzan). */
    private val decisions = Mutex()

    /**
     * Obras de MyAnimeList para vincular a mano la obra [id]: nunca se vincula sola, el usuario
     * elige (sin obras +18 si el botón +18 está apagado, salvo buscando por número). Entiende:
     * - el número o el enlace de MyAnimeList ("12345", "https://myanimelist.net/manga/12345/…");
     * - el título tal cual, sin lo que va entre paréntesis, sin signos, y lo de dentro del paréntesis;
     * - los alias y otros títulos guardados de la obra;
     * - títulos en español u otros idiomas a través de MangaDex (que sabe muchos títulos en español
     *   y el número de MyAnimeList de la obra), p. ej. «Campo de Batalla Superhumano».
     */
    suspend fun searchCandidates(
        query: String,
        id: String? = null,
        mode: MalSearchMode = MalSearchMode.TITLE,
        knownTitles: List<String> = emptyList(),
    ): List<MalCandidate> = searchCandidatesInner(query, id, mode, knownTitles).also { found ->
        // M4.4 §10: la última búsqueda a mano queda en el historial de la obra (qué se buscó y qué números salieron).
        val workId = id?.let { works.workIdOf(it) ?: it } ?: return@also
        identifier.history(
            workId, MalHistoryEntity.SEARCH, 0,
            "Búsqueda a mano (${mode.label}) «${query.trim().take(80)}»: ${found.size} resultados" +
                found.take(8).joinToString(", ", prefix = if (found.isEmpty()) "." else " (", postfix = if (found.isEmpty()) "" else ").") { "nº ${it.entry.id}" },
        )
    }

    private suspend fun searchCandidatesInner(
        query: String,
        id: String?,
        mode: MalSearchMode,
        knownTitles: List<String>,
    ): List<MalCandidate> {
        val text = query.trim()
        if (text.isEmpty()) return emptyList()
        val nsfw = com.mangamanhwa.app.data.ContentPrefs.adultNow
        // Por su número o su enlace: el usuario sabe cuál es, se muestra aunque sea +18.
        val byNumber = when (mode) {
            MalSearchMode.LINK -> MalRefs.link(text)
                ?: throw IllegalStateException("Eso no es un enlace de MyAnimeList (myanimelist.net/manga/…).")
            MalSearchMode.ID -> MalRefs.number(text) ?: MalRefs.explicitId(text) ?: MalRefs.link(text)
                ?: throw IllegalStateException("Escribe solo el número de la obra en MyAnimeList (por ejemplo 900692).")
            // Por título, un enlace pegado o "id:123" se reconocen solos; un número suelto ("86") es un título.
            MalSearchMode.TITLE -> MalRefs.link(text) ?: MalRefs.explicitId(text)
        }
        if (byNumber != null) {
            return listOfNotNull(client.byId(byNumber)).map { MalCandidate(it, "Por su número en MyAnimeList ($byNumber)") }
        }
        val workId = id?.let { works.workIdOf(it) }
        // M4.1: una obra de la Biblioteca se busca con el mismo motor que la identificación automática y la revisión
        // (todos sus títulos, la ficha completa de la fuente, MangaDex y MangaUpdates), empezando por lo escrito.
        if (workId != null && db.libraryDao().get(workId) != null) {
            val (best, rest) = identifier.candidates(workId, text, knownTitles)
            // Sin el +18 activado no se proponen obras que MyAnimeList marca como +18 (si lo indica).
            val allowed = { e: MalEntry -> nsfw || e.nsfw == null || e.nsfw == "white" }
            return best.filter { allowed(it.entry) }.map { MalCandidate(it.entry, it.reasons.joinToString(" · ")) } +
                rest.filter(allowed).map { MalCandidate(it, "") }
        }
        // Los títulos guardados (alias, de MyAnimeList) y los que da la fuente de la obra: no hace falta MangaDex.
        val saved = (workId?.let { db.workTitleDao().of(it) }.orEmpty().map { it.title } + knownTitles)
            .map { it.trim() }.filter { it.isNotEmpty() }.distinctBy(TitleQueries::norm)
        val wanted = (TitleQueries.variants(text) + saved).map(TitleQueries::norm).filter { it.isNotEmpty() }.toSet()

        val exact = LinkedHashMap<Int, MalCandidate>()
        val others = LinkedHashMap<Int, MalCandidate>()
        fun add(entry: MalEntry, via: String) {
            if (entry.id in exact || entry.id in others) return
            val same = (listOf(entry.title) + entry.altTitles).any { TitleQueries.norm(it) in wanted }
            (if (same) exact else others)[entry.id] = MalCandidate(entry, via)
        }

        // 1) MyAnimeList directamente, con las variantes del texto y los títulos guardados.
        var searches = 0
        // MyAnimeList no busca textos de menos de 3 letras («86»): esos se buscan por MangaDex (paso 2).
        for (q in (TitleQueries.variants(text) + saved).filter { it.trim().length >= 3 }.distinctBy(TitleQueries::simple)) {
            if (searches >= MAX_LINK_SEARCHES) break
            val found = try {
                client.search(q, nsfw)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Sin conexión o sesión caducada: se avisa (salvo si ya hay algo que enseñar).
                if (searches == 0) throw e else break
            }
            searches++
            found.forEach { add(it, if (TitleQueries.simple(q) == TitleQueries.simple(text)) "" else "Buscando «$q»") }
            if (exact.isNotEmpty()) break
            delay(spacingMs)
        }

        // 2) MangaDex: de un título en español (u otro idioma) a su número o título de MyAnimeList.
        if (exact.isEmpty()) {
            for (md in providers.mangaDexTitles(text).take(MAX_LINK_MANGADEX)) {
                val titles = listOf(md.manga.title) + md.manga.altTitles + md.spanishTitles
                val matches = titles.any { TitleQueries.norm(it) in wanted }
                val via = "Vía MangaDex: «${md.manga.title}»" + if (matches) "" else " (título parecido)"
                val malId = md.manga.malId
                if (malId != null) {
                    if (malId in exact || malId in others) continue
                    val entry = try {
                        client.byId(malId, nsfw)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    } ?: continue
                    // MangaDex dice su número: es la misma obra si el título encaja.
                    (if (matches) exact else others)[entry.id] = MalCandidate(entry, via)
                } else if (searches < MAX_LINK_SEARCHES + 1) {
                    searches++
                    val found = try {
                        client.search(md.manga.title, nsfw)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        emptyList()
                    }
                    val names = WorkMatcher.names(titles)
                    found.filter { r -> (listOf(r.title) + r.altTitles).any { normalizeTitle(it) in names } }
                        .forEach { if (it.id !in exact && it.id !in others) others[it.id] = MalCandidate(it, via) }
                }
                delay(spacingMs)
            }
        }
        return exact.values.toList() + others.values.toList()
    }

    /**
     * M4.3 §11: los títulos conocidos de la obra [id] para elegir qué buscar a mano (chips), con su tipo. El primero es
     * el que se busca al abrir: el internacional (inglés o romanizado) o el original antes que el de tu Biblioteca, que
     * suele ser una traducción al español que MyAnimeList no tiene.
     */
    suspend fun titleChips(id: String, shown: List<String> = emptyList()): List<TitleChip> {
        val workId = works.workIdOf(id)
        val library = workId?.let { db.libraryDao().get(it)?.title }
        val saved = workId?.let { db.workTitleDao().of(it) }.orEmpty()
        fun kind(t: String) = when {
            !TitleKeys.isLatin(t) -> TitleChip.ORIGINAL
            TitleKeys.looksSpanish(t) -> TitleChip.ALTERNATIVE
            else -> TitleChip.INTERNATIONAL
        }
        val all = buildList {
            saved.forEach { add(TitleChip(it.title, if (it.kind == WorkTitleEntity.USER) TitleChip.ALIAS else kind(it.title))) }
            shown.forEach { add(TitleChip(it, kind(it))) }
            library?.let { add(TitleChip(it, TitleChip.LIBRARY)) }
        }.filter { it.title.isNotBlank() }.distinctBy { TitleQueries.norm(it.title) }
        val order = listOf(TitleChip.INTERNATIONAL, TitleChip.ORIGINAL, TitleChip.ALIAS, TitleChip.ALTERNATIVE, TitleChip.LIBRARY)
        return all.sortedBy { order.indexOf(it.kind) }.take(MAX_CHIPS)
    }

    /** Un alias que merece guardarse: no es un número ni un enlace, y tiene letras. */
    fun isAliasCandidate(text: String): Boolean =
        text.length >= 3 && MalRefs.link(text) == null && MalRefs.explicitId(text) == null && "://" !in text &&
            TitleQueries.norm(text).length >= 3

    /** Alias y otros títulos guardados de la obra [id]. */
    suspend fun titlesOf(id: String): List<WorkTitleEntity> =
        works.workIdOf(id)?.let { db.workTitleDao().of(it) }.orEmpty()

    /** Guarda un alias escrito por el usuario para la obra [id] (sirve para buscarla en MyAnimeList y en las fuentes). */
    suspend fun addAlias(id: String, title: String, fallbackTitle: String) {
        val alias = title.trim()
        if (!isAliasCandidate(alias)) return
        saveAlias(works.workIdOf(id) ?: works.ensure(id, fallbackTitle), alias)
    }

    /** Un alias tuyo: queda como tuyo aunque otra fuente o MyAnimeList tengan el mismo nombre (M4.4 §3.1). */
    private suspend fun saveAlias(workId: String, alias: String) {
        val now = System.currentTimeMillis()
        db.workTitleDao().upsert(WorkTitleEntity(workId, TitleQueries.norm(alias), alias, WorkTitleEntity.USER, now))
        db.workTitleRefDao().upsertAll(listOf(com.mangamanhwa.app.data.works.WorkTitleRefEntity(workId, TitleQueries.norm(alias), com.mangamanhwa.app.data.works.WorkTitleRefEntity.USER, now)))
    }

    suspend fun removeAlias(id: String, norm: String) {
        val workId = works.workIdOf(id) ?: return
        db.workTitleDao().delete(workId, norm)
        db.workTitleRefDao().deleteTitle(workId, norm)
    }

    /** Aviso de las obras que no se volvieron a traer porque las quitaste de Shiori (M3 §21). */
    private fun keptOutNote(count: Int): String = when (count) {
        0 -> ""
        1 -> " 1 obra que quitaste de Shiori no se volvió a añadir (sigue en tu lista de MyAnimeList)."
        else -> " $count obras que quitaste de Shiori no se volvieron a añadir (siguen en tu lista de MyAnimeList)."
    }

    /**
     * M3 §21: el vínculo de [workId] si se puede quitar de la lista de la cuenta conectada (vinculada a esa cuenta;
     * si ya no estaba en la lista, quitarla no hace daño). null si no: sin cuenta, sin vínculo o de otra cuenta.
     */
    suspend fun removableLink(workId: String): MalLinkEntity? {
        if (!client.connected) return null
        val link = dao.get(workId)?.takeIf { it.malId > 0 } ?: return null
        return link.takeIf { isOwned(it) }
    }

    /**
     * M3 §21: quita la obra [workId] de tu lista de MyAnimeList (solo cuando lo pides, con confirmación). Nada
     * cambia en Shiori. Si MyAnimeList no lo confirma (sin conexión, sesión caducada, error), devuelve el error y
     * no se marca nada como quitado; se puede reintentar sin riesgo. Al quitarla, la sincronización ya no la
     * vuelve a añadir sola.
     */
    suspend fun removeFromList(workId: String): Result<Unit> = lock.withLock {
        val link = removableLink(workId) ?: return@withLock Result.failure(java.io.IOException("Esta obra no está vinculada a tu cuenta de MyAnimeList."))
        // M6.1 §3.1: quitarla manda sobre lo que estaba por enviar (la vinculación a mano pendiente), aunque falle.
        forgetPendingAdd(workId)
        runCatching { client.removeFromList(link.malId, account = link.account ?: account()) }.fold(
            onSuccess = {
                dao.upsert(link.copy(syncedStatus = null, dirty = false, offList = true))
                runCatching { refreshQueue() }
                Result.success(Unit)
            },
            onFailure = { e ->
                if (e is CancellationException) throw e
                // Sin estado sincronizado (vinculada a mano sin enviar, o tras «Desconectar»): no se añade después; si en
                // realidad estaba en tu lista, la próxima sincronización lo ve y lo corrige. Si se sabe que estaba, no se
                // cambia nada y se puede reintentar (M3 §21).
                if (link.syncedStatus == null) runCatching { dao.upsert(link.copy(dirty = false, offList = true)) }
                Result.failure(e)
            },
        )
    }

    /** "Sincronizar ahora": sigue aunque se salga de la pantalla. */
    fun syncNow(userAsked: Boolean = true) {
        // Pulsado con otra sincronización en marcha (p. ej. la de conectar): espera a que acabe y se hace después.
        if (_state.value.running && !userAsked) return
        // M7.1 §1.6: autoriza lo que esperaba al pulsar, aunque esta sincronización espere detrás de otra.
        val asked = if (userAsked) waitingNow() else emptySet()
        scope.launch { runCatching { syncAll(userAsked, asked) } }
    }

    /** "Importar mi lista": sigue aunque se salga de la pantalla. */
    fun importNow() {
        if (_state.value.running) return
        scope.launch { runCatching { importList() } }
    }

    fun clearNotFound() = _state.update { it.copy(notFound = emptyList(), suggested = emptyList()) }

    /** Obras de la biblioteca con una fuente con más capítulos propuesta (títulos). */
    private suspend fun suggestedTitles(): List<String> {
        val library = db.libraryDao().getAll().associateBy { it.mangaId }
        return db.sourceCheckDao().all().filter { it.outcome == SearchOutcome.SUGGESTED && it.candidate != null }
            .mapNotNull { library[it.workId]?.title }.sorted()
    }

    /**
     * Sincroniza toda la biblioteca. Las obras sin vincular se buscan en MyAnimeList (primero por el
     * número que da MangaDex, luego por título); las que no se encuentran se vuelven a probar en una semana.
     */
    /**
     * [userAsked]: «Sincronizar ahora» (envía también lo vinculado a mano que esperaba a que sincronizaras tú). [asked]: lo
     * que esperaba en el momento de pedirla (ver [waitingNow]); lo vinculado después sigue esperando a la siguiente.
     */
    suspend fun syncAll(userAsked: Boolean = true, asked: Set<String> = if (userAsked) waitingNow() else emptySet()): Int = lock.withLock {
        if (!client.connected) return@withLock 0
        _state.update { it.copy(running = true, progress = "Leyendo tu lista de MyAnimeList…", message = null) }
        var message = "No se pudo sincronizar."
        try {
            val account = account()
            val options = optionsOf()
            // M7 (auditoría de M6.1): pulsar «Sincronizar ahora» autoriza ya lo que esperaba, antes de leer tu lista: si
            // esa lectura falla (sin conexión), se reintenta como lo demás pendiente. Lo vinculado después sigue esperando.
            if (userAsked) authorizeWaiting(account, asked)
            val remote = client.myList(account).associateBy { it.id }
            val library = db.libraryDao().getAll()
            var synced = 0
            var foreign = 0
            var failedCount = 0
            var answered = 0
            var lastError: Throwable? = null
            var stopped: String? = null
            for ((index, entry) in library.withIndex()) {
                // M6: la sesión se cerró (permiso retirado) o cambió la cuenta a mitad: no se sigue con las demás.
                if (!client.connected) { stopped = SESSION_EXPIRED; break }
                if (client.knownAccountId != account) { stopped = "La cuenta de MyAnimeList cambió durante la sincronización: lo que faltaba queda pendiente."; break }
                _state.update { it.copy(progress = "Sincronizando ${index + 1} de ${library.size}…") }
                // La vigente, no una copia del principio: «Esta no es mi obra» o un cambio durante la sincronización mandan.
                val existing = dao.get(entry.mangaId)
                // Seguimiento de otra cuenta (o de antes de guardarse la cuenta): no se envía ni se mezcla.
                if (existing != null && existing.account != account && existing.malId > 0) {
                    foreign++
                    continue
                }
                // Un «no encontrado» de otra cuenta no guarda nada de ella: se vuelve a buscar para esta.
                val link = existing?.takeUnless { it.malId == 0 && (it.account != account || stale(it)) }
                    ?: resolve(entry, account)
                    ?: continue
                if (link.malId == 0) continue
                // El tipo que dice MyAnimeList corrige el que se adivinó por la fuente (sentido de lectura).
                remote[link.malId]?.originalLanguage?.let { origin ->
                    if (origin != entry.originalLanguage) db.libraryDao().setOrigin(entry.mangaId, origin)
                }
                // Una obra que falla (p. ej. MyAnimeList la quitó) no detiene las demás.
                runCatching { if (syncOne(entry, link, remote[link.malId], options, account)) synced++ }
                    .onSuccess { answered++ }
                    .onFailure {
                        if (it is CancellationException) throw it
                        // Una obra que ya no existe en MyAnimeList no hace fallar la sincronización: MyAnimeList respondió.
                        if (it is MalClient.MalNotFoundException) answered++
                        dao.setDirty(entry.mangaId, true)
                        failedCount++
                        lastError = it
                    }
            }
            // M6: la sesión se cerró a mitad (permiso retirado): no es un éxito; lo no enviado queda pendiente.
            if (!client.connected) stopped = SESSION_EXPIRED
            if (client.knownAccountId != account && stopped == null) stopped = "La cuenta de MyAnimeList cambió durante la sincronización: lo que faltaba queda pendiente."
            stopped?.let { throw java.io.IOException(it) }
            // M6.1 §7: si fallaron todas las que se intentaron, no es una sincronización (ni cuenta como la última hecha).
            if (failedCount > 0 && answered == 0) {
                throw java.io.IOException(
                    (if (failedCount == 1) "la obra que tocaba no se pudo enviar y queda pendiente" else "ninguna de las $failedCount obras que tocaban se pudo enviar; quedan pendientes") +
                        " (${lastError?.message?.take(120)}).",
                )
            }
            val now = System.currentTimeMillis()
            // M4.4 §8: lo que esperaba en la cola ya se sincronizó con todo lo demás.
            prefs.edit().putLong(KEY_LAST_SYNC, now).remove(KEY_LINK_QUEUE).apply()
            _state.update { it.copy(lastSync = now) }
            message = when (synced) {
                0 -> if (failedCount > 0) "Las demás estaban al día." else "Todo estaba al día."
                1 -> "1 obra sincronizada."
                else -> "$synced obras sincronizadas."
            } + foreignNote(foreign) + when (failedCount) {
                0 -> ""
                1 -> " 1 obra no se pudo enviar y queda pendiente (${lastError?.message?.take(120)})."
                else -> " $failedCount obras no se pudieron enviar y quedan pendientes (${lastError?.message?.take(120)})."
            }
            synced
        } catch (e: Exception) {
            if (e !is CancellationException) message = "No se pudo sincronizar: ${e.message}"
            throw e
        } finally {
            _state.update { it.copy(running = false, progress = null, message = message) }
            // Lo autorizado que no salió (sin conexión, también si falló ya la lectura de tu lista) se reintenta al volver
            // la conexión, como lo demás pendiente.
            runCatching { if (refreshQueue() > 0 && optionsOf().pushOnReconnect) onPending() }
        }
    }

    /**
     * Al rato de abrir la app: con «Sincronizar sola», sincroniza si toca; lo que quedó sin enviar (y ya autorizaste) se
     * programa para cuando haya conexión (con «Enviar lo pendiente al volver la conexión»).
     */
    suspend fun afterAppStart() {
        if (autoSync) syncIfDue()
        if (refreshQueue() > 0 && optionsOf().pushOnReconnect) onPending()
    }

    /** Sincroniza si hace más de [maxAgeMs] de la última vez (al abrir la app y en segundo plano). */
    suspend fun syncIfDue(maxAgeMs: Long = AUTO_SYNC_MS) {
        if (!client.connected || _state.value.running) return
        if (System.currentTimeMillis() - prefs.getLong(KEY_LAST_SYNC, 0) < maxAgeMs) return
        runCatching { syncAll(userAsked = false) }
    }

    /**
     * Trae a la biblioteca TODA la lista de MyAnimeList (menos las novelas, que no son cómics):
     * 1. Las obras que ya estaban en Shiori solo se vinculan (no se les cambia el estado).
     * 2. Las demás entran al momento como obras «Sin fuente» (mal:<número>) con su estado, su
     *    valoración y sus capítulos leídos: nada se pierde aunque no se encuentre dónde leerlas.
     * 3. Después se les busca proveedor (MangaDex o las extensiones), comprobando que es la misma
     *    obra y que tiene capítulos; al encontrarlo se cambia de fuente conservándolo todo.
     */
    suspend fun importList(): ImportResult = lock.withLock {
        if (!client.connected) return@withLock ImportResult()
        _state.update { it.copy(running = true, progress = "Leyendo tu lista de MyAnimeList…", message = null, notFound = emptyList()) }
        var result = ImportResult()
        var message = "No se pudo importar."
        try {
            val account = account()
            val list = client.myList().filter { it.status != null }
            // Primero se vinculan las obras de la biblioteca que aún no lo están (para no duplicarlas).
            linkUnlinked(account)
            val library = db.libraryDao().getAll()
            val inLibrary = library.mapTo(HashSet()) { it.mangaId }
            val allLinks = dao.all().associateBy { it.mangaId }
            // Las obras con seguimiento de otra cuenta no se tocan (se pasan a esta solo si el usuario lo pide).
            val foreignIds = allLinks.values.filter { it.malId > 0 && it.account != account }.mapTo(HashSet()) { it.mangaId }
            val linkedIds = allLinks.values.filter { it.malId > 0 }.mapTo(HashSet()) { it.mangaId }
            // Obras de MyAnimeList que ya están en la biblioteca con seguimiento de otra cuenta.
            val foreignMalIds = allLinks.values.filter { it.malId > 0 && it.mangaId in inLibrary && it.account != account }
                .mapTo(HashSet()) { it.malId }
            // Obras de MyAnimeList que quitaste de Shiori a propósito (M3 §21): no se vuelven a traer.
            val keptOutMalIds = allLinks.values.filter { it.keptOut && it.malId > 0 && it.mangaId !in inLibrary }
                .mapTo(HashSet()) { it.malId }
            val links = allLinks.values.filter { it.malId > 0 && it.mangaId in inLibrary && it.account == account }
            val linked = links.associateBy { it.malId }
            val byTitle = library.filter { e -> e.sourceId != null && e.mangaId !in linkedIds }
                .associateByTo(HashMap()) { normalizeTitle(it.title) }
            var foreign = 0
            var keptOut = 0
            val novels = mutableListOf<String>()
            var added = 0
            val now = System.currentTimeMillis()
            for (entry in list) {
                if (entry.isNovel) {
                    novels += entry.title
                    continue
                }
                val existing = linked[entry.id]
                if (existing != null) {
                    if (existing.malScore != entry.score) dao.upsert(existing.copy(malScore = entry.score))
                    continue
                }
                if (entry.id in foreignMalIds) {
                    foreign++
                    continue
                }
                if (entry.id in keptOutMalIds) {
                    keptOut++
                    continue
                }
                // Ya en la biblioteca con el mismo título pero sin vincular: se vincula y se deja como está.
                val same = WorkMatcher.names(listOf(entry.title) + entry.altTitles)
                    .firstNotNullOfOrNull { byTitle[it] }
                if (same != null) {
                    byTitle.values.remove(same)
                    dao.upsert(
                        MalLinkEntity(same.mangaId, entry.id, entry.title, entry.chaptersRead, now, malScore = entry.score, account = account),
                    )
                    works.attach(same.mangaId, MalIds.of(entry.id))
                    continue
                }
                val placeholder = Manga(
                    id = MalIds.of(entry.id),
                    title = entry.title,
                    coverUrl = entry.coverUrl,
                    description = "",
                    status = null,
                    year = null,
                    originalLanguage = entry.originalLanguage,
                    genres = entry.genres,
                    authors = entry.authors,
                )
                // Si la obra ya existe en Shiori (por su número de MyAnimeList), es esa: no se duplica.
                // Si se había quitado de la biblioteca, vuelve con su fuente y su progreso.
                val known = works.workIdOf(placeholder.id)
                if (known != null && known in foreignIds) {
                    foreign++
                    continue
                }
                // La quitaste de Shiori a propósito (M3 §21): no se vuelve a traer; sigue en tu lista de MyAnimeList.
                if (known != null && known !in inLibrary && allLinks[known]?.keptOut == true) {
                    keptOut++
                    continue
                }
                val workId = if (known == null || known !in inLibrary) {
                    added++
                    repository.setStatus(placeholder, entry.status!!, notify = false, byUser = false)
                } else {
                    known
                }
                dao.upsert(
                    MalLinkEntity(
                        workId, entry.id, entry.title, entry.chaptersRead, now,
                        syncedStatus = entry.status?.name, malScore = entry.score, account = account,
                    ),
                )
            }
            val found = findSourcesFor(list, account)
            val withoutSource = db.libraryDao().getAll().filter { it.sourceId == null }.map { it.title }
            result = ImportResult(added = added, sourced = found, withoutSource = withoutSource, novels = novels)
            message = result.message() + foreignNote(foreign) + keptOutNote(keptOut)
            result
        } catch (e: Exception) {
            if (e !is CancellationException) message = "No se pudo importar: ${e.message}"
            throw e
        } finally {
            _state.update {
                it.copy(
                    running = false,
                    progress = null,
                    message = message,
                    notFound = result.withoutSource + result.novels.map { t -> t + NOVEL_SUFFIX },
                )
            }
        }
    }

    /** "Buscar fuente": vuelve a buscar dónde leer las obras sin fuente o sin capítulos. Sigue aunque se salga. */
    fun findSourcesNow() {
        if (_state.value.running) return
        scope.launch {
            runCatching {
                lock.withLock {
                    if (!client.connected) return@withLock
                    _state.update { it.copy(running = true, progress = "Leyendo tu lista de MyAnimeList…", message = null, notFound = emptyList()) }
                    var message = "No se pudo buscar."
                    var missing = emptyList<String>()
                    var suggested = emptyList<String>()
                    try {
                        val found = findSourcesFor(client.myList(), account())
                        missing = db.libraryDao().getAll().filter { it.sourceId == null }.map { it.title }
                        suggested = suggestedTitles()
                        message = when {
                            found == 0 && missing.isEmpty() -> "Todas tus obras tienen dónde leerse."
                            found == 0 -> "No se encontró fuente para ninguna obra nueva. Puedes buscarla a mano desde su ficha."
                            else -> "Fuente encontrada para $found ${if (found == 1) "obra" else "obras"}."
                        } + (if (missing.isNotEmpty() && found > 0) " ${missing.size} siguen sin fuente." else "") +
                            if (suggested.isNotEmpty()) {
                                " ${suggested.size} ${if (suggested.size == 1) "tiene" else "tienen"} otra fuente con más capítulos: confírmalo en su ficha."
                            } else {
                                ""
                            }
                    } catch (e: Exception) {
                        if (e !is CancellationException) message = "No se pudo buscar: ${e.message}"
                        throw e
                    } finally {
                        _state.update { it.copy(running = false, progress = null, message = message, notFound = missing, suggested = suggested) }
                    }
                }
            }
        }
    }

    /** Vincula con MyAnimeList las obras de la biblioteca que aún no se habían buscado. */
    private suspend fun linkUnlinked(account: Int) {
        val links = dao.all().associateBy { it.mangaId }
        val unlinked = db.libraryDao().getAll().filter { e ->
            links[e.mangaId]?.let { it.malId == 0 && (it.account != account || stale(it)) } != false
        }
        unlinked.forEachIndexed { index, entry ->
            _state.update { it.copy(progress = "Vinculando tu biblioteca ${index + 1} de ${unlinked.size}…") }
            try {
                resolve(entry, account)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Busca proveedor, una obra cada vez (las fuentes, unas pocas a la vez), para:
     * - las obras sin fuente y las de MangaDex que allí no tienen capítulos en español: se les asigna
     *   la fuente encontrada (comprobada: mismo número de MyAnimeList, o mismo título sin contradecir
     *   autores ni país), mejor si llega hasta donde va el usuario;
     * - las que tienen fuente pero no llegan a donde va el usuario (p. ej. 8 capítulos y vas por el
     *   100): si otra fuente comprobada tiene más, se propone en su ficha; nunca se cambia sola.
     * Solo se llama al pulsar "Importar" o "Buscar fuente": siempre busca de nuevo (el resultado se
     * guarda para enseñarlo en la ficha). Devuelve a cuántas se les asignó fuente.
     */
    private suspend fun findSourcesFor(list: List<MalEntry>, account: Int): Int {
        val byMalId = list.associateBy { it.id }
        val library = db.libraryDao().getAll().associateBy { it.mangaId }
        val links = dao.all().filter { it.malId > 0 && it.mangaId in library && it.account == account }
        fun sourceOf(link: MalLinkEntity) = library[link.mangaId]?.sourceId
        val placeholders = links.filter { sourceOf(it) == null }
        val mangaDex = links.filter { sourceOf(it)?.let(::isMangaDexId) == true }
        val readable = if (mangaDex.isEmpty()) emptyMap() else providers.mangaDexReadable(mangaDex.mapNotNull { sourceOf(it) })
        val broken = mangaDex.filter { readable[sourceOf(it)] == false }.mapTo(HashSet()) { it.mangaId }
        // Hasta dónde va el usuario: lo leído en MyAnimeList o en Shiori (lo que sea más).
        val progress = links.associate { link ->
            link.mangaId to maxOf(byMalId[link.malId]?.chaptersRead?.toDouble() ?: 0.0, repository.readUpTo(link.mangaId))
        }
        val short = links.filter { link ->
            val entry = library.getValue(link.mangaId)
            entry.sourceId != null && link.mangaId !in broken && entry.lastCheckedAt > 0 &&
                (entry.latestChapter ?: 0.0) < progress.getValue(link.mangaId)
        }
        val todo = (placeholders + links.filter { it.mangaId in broken } + short).distinctBy { it.mangaId }
            .filter { byMalId[it.malId]?.isNovel == false }
        if (todo.isEmpty()) return 0
        val priority = priorityOf()
        val pool = SourcePool(providers.extensionSources())
        var found = 0
        todo.forEachIndexed { index, link ->
            val entry = byMalId.getValue(link.malId)
            val current = library.getValue(link.mangaId)
            val active = current.sourceId
            // Tiene una fuente que se puede leer, aunque se quede corta: solo se propone otra.
            val replacing = active != null && link.mangaId !in broken
            val step = "${index + 1} de ${todo.size}"
            _state.update { it.copy(progress = "Buscando dónde leer $step: ${entry.title}") }
            val search = try {
                locate(
                    entry, pool, step, priority,
                    allowMangaDex = active == null || !isMangaDexId(active),
                    progress = progress.getValue(link.mangaId),
                    exclude = active,
                    // Ya tiene fuente (solo se queda corta): se compara de verdad para proponer la mejor.
                    mode = if (replacing) LocateMode.COMPARE else LocateMode.QUICK,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            val hit = search?.hit
            val tried = search?.tried ?: 0
            when {
                hit == null -> record(link.mangaId, if (replacing) SearchOutcome.NO_BETTER else SearchOutcome.NOT_FOUND, tried)
                replacing -> if (hit.last > (current.latestChapter ?: 0.0)) {
                    record(link.mangaId, SearchOutcome.SUGGESTED, tried, hit)
                } else {
                    record(link.mangaId, SearchOutcome.NO_BETTER, tried)
                }
                // Si esa obra ya es otra de la biblioteca, no se toca: se propone (moveToSource no las une).
                repository.moveToSource(link.mangaId, hit.manga, notify = false) -> {
                    applyProgress(link.mangaId, hit.chapters)
                    record(link.mangaId, SearchOutcome.FOUND, tried)
                    found++
                }
                else -> record(link.mangaId, SearchOutcome.NOT_FOUND, tried)
            }
            delay(spacingMs)
        }
        return found
    }

    /**
     * M8 §2.5 (opcional, apagado de serie): busca en segundo plano dónde leer UNA obra «Sin fuente» vinculada a
     * MyAnimeList: la que más tiempo lleva sin mirarse, y cada una como mucho una vez por semana. Con su ficha de
     * MyAnimeList ya guardada (no se consulta MyAnimeList) y tus proveedores, en tu orden (MangaDex no es obligatorio).
     * Lo encontrado, ya comprobado, se propone en su ficha y en un aviso; nunca se vincula solo. Si hay otra
     * sincronización en marcha, espera a la siguiente vuelta. Devuelve si encontró algo nuevo.
     */
    suspend fun suggestSourceForOne(now: Long = System.currentTimeMillis()): Boolean {
        if (!lock.tryLock()) return false
        try {
            val checks = db.sourceCheckDao().all().associateBy { it.workId }
            val links = dao.all().filter { it.malId > 0 }.associateBy { it.mangaId }
            val work = db.libraryDao().getAll()
                .filter { it.sourceId == null && it.mangaId in links && (checks[it.mangaId]?.checkedAt ?: 0L) < now - WEEK_MS }
                .minByOrNull { checks[it.mangaId]?.checkedAt ?: 0L } ?: return false
            val meta = db.malMetaDao().get(links.getValue(work.mangaId).malId) ?: return false
            val entry = MalEntry(
                id = meta.malId, title = meta.title, altTitles = meta.altTitleList, coverUrl = meta.picture,
                numChapters = meta.numChapters, mediaType = meta.mediaType, authors = meta.authorList,
            )
            if (entry.isNovel) return false
            val previous = checks[work.mangaId]?.suggestion?.id
            val search = runCatching {
                locate(entry, SourcePool(providers.extensionSources()), "1 de 1", priorityOf(), allowMangaDex = true, progress = repository.readUpTo(work.mangaId))
            }.getOrElse { if (it is CancellationException) throw it else null }
            val hit = search?.hit
            if (hit == null) {
                record(work.mangaId, SearchOutcome.NOT_FOUND, search?.tried ?: 0)
                return false
            }
            record(work.mangaId, SearchOutcome.SUGGESTED, search.tried, hit)
            if (hit.manga.id == previous) return false
            val name = repository.sourceLabel(hit.manga.id) ?: "otra fuente"
            repository.notices.add(listOf(com.mangamanhwa.app.data.notices.NoticeCenter.sourceFound(work.mangaId, work.title, name, hit.manga.id, now)))
            return true
        } finally {
            lock.unlock()
        }
    }

    /** Apunta el resultado de buscar fuente para la obra (lo que se ve en su ficha). */
    private suspend fun record(workId: String, outcome: String, tried: Int, hit: Hit? = null) {
        val dao = db.sourceCheckDao()
        val previous = dao.get(workId)
        dao.upsert(
            SourceCheckEntity(
                workId = workId,
                outcome = outcome,
                candidate = hit?.manga?.let(SourceCheckEntity::encode),
                candidateLast = hit?.last,
                sourcesTried = tried,
                checkedAt = System.currentTimeMillis(),
                updateFailedAt = previous?.updateFailedAt,
            ),
        )
    }

    /** Fuentes de las extensiones para buscar; las que fallan dos veces se dejan de usar. */
    private class SourcePool(sources: List<SourceInfo>) {
        val active = sources.toMutableList()
        val failures = HashMap<Long, Int>()
    }

    /** Una obra encontrada, ya comprobada, con sus capítulos. */
    private class Hit(val manga: Manga, val chapters: List<Chapter>) {
        /** Lo que tiene de la historia (sin avisos ni repetidos; otra traducción no cuenta dos veces). */
        val coverage: Coverage = Coverage.of(chapters)

        /** Último capítulo de la historia en español. */
        val last: Double = coverage.last ?: 0.0

        /** Mejor que [other] según las reglas de [ProviderRanking] (no solo por el número más alto). */
        fun betterThan(other: Hit, progress: Double): Boolean {
            val next = progress.takeIf { it > 0 }?.let { floor(it) + 1 }
            val cmp = ProviderRanking.comparator(next, active = other.manga.id)
            return cmp.compare(candidate(), other.candidate()) < 0
        }

        private fun candidate() = ProviderCandidate(manga.id, CoverageState.Counted(coverage, 0))

        /** Basta para seguir leyendo: llega hasta donde va el usuario (y, si lo tiene, su siguiente entero). */
        fun sufficient(progress: Double): Boolean {
            if (last < progress) return false
            val next = floor(progress) + 1
            return !coverage.has(next) || coverage.hasComplete(next)
        }
    }

    /** La mejor obra encontrada (o ninguna), en cuántos proveedores se buscó y cuántas obras se comprobaron. */
    private class Search(val hit: Hit?, val tried: Int, val checked: Int = 0)

    /**
     * Auditoría v1.0.62 §8: dos búsquedas distintas.
     * [QUICK]: encontrar pronto una fuente suficiente (que llegue hasta donde va el usuario) para una obra
     * sin fuente o con la fuente rota; se para en la primera que basta.
     * [COMPARE]: proponer una fuente mejor que la actual; se comprueban todas las candidatas permitidas
     * (hasta [MAX_CHECKED]) y gana la mejor según [ProviderRanking], no la del número más alto.
     */
    internal enum class LocateMode { QUICK, COMPARE }

    /**
     * Dónde leer en español una obra de MyAnimeList, por orden de [priority]: MangaDex (si tiene
     * capítulos y es la misma obra: mismo número de MyAnimeList, o mismo título sin contradecirlo) y
     * las extensiones. Si lo primero que aparece no llega a [progress] (hasta dónde va el usuario),
     * se sigue buscando y se queda la que más capítulos tenga. [exclude]: su fuente actual.
     */
    private suspend fun locate(
        entry: MalEntry,
        pool: SourcePool,
        step: String,
        priority: SourcePriority,
        allowMangaDex: Boolean,
        progress: Double = 0.0,
        exclude: String? = null,
        mode: LocateMode = LocateMode.QUICK,
    ): Search {
        var best: Hit? = null
        var tried = 0
        var checked = 0
        fun consider(hit: Hit) {
            if (hit.manga.id != exclude && (best == null || hit.betterThan(best!!, progress))) best = hit
        }
        // Comparando no se para en la primera que basta: se miran todas las permitidas.
        fun enough() = mode == LocateMode.QUICK && best?.let { it.sufficient(progress) } == true
        suspend fun fromMangaDex() {
            tried++
            for (candidate in mangaDexCandidates(entry)) {
                if (candidate.id == exclude) continue
                checked++
                val chapters = providers.chapters(candidate)
                if (!chapters.isNullOrEmpty() && plausible(entry, chapters)) consider(Hit(candidate, chapters))
                if (enough()) return
            }
        }
        suspend fun fromExtensions() {
            val md = mangaDexMatch(entry)
            val found = findInExtensions(entry, md, pool, step, progress, exclude, mode)
            tried += found.tried
            checked += found.checked
            found.hit?.let { consider(Hit(withOrigin(it.manga, entry, md), it.chapters)) }
        }
        val mangaDex = allowMangaDex && priority != SourcePriority.EXTENSIONS_ONLY
        if (priority == SourcePriority.EXTENSIONS_FIRST) {
            fromExtensions()
            if (!enough() && mangaDex) fromMangaDex()
        } else {
            if (mangaDex) fromMangaDex()
            if (!enough()) fromExtensions()
        }
        return Search(best, tried, checked)
    }

    /** Obras de MangaDex (con capítulos en español) que son esta entrada de MyAnimeList. */
    private suspend fun mangaDexCandidates(entry: MalEntry): List<Manga> {
        val names = WorkMatcher.names(listOf(entry.title) + entry.altTitles)
        val out = LinkedHashMap<String, Manga>()
        for (title in (listOfNotNull(entry.altTitles.firstOrNull()) + entry.title).distinct()) {
            val items = try {
                providers.mangaDexSearch(title)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                break
            }
            items.filter { it.malId == entry.id }.forEach { out.putIfAbsent(it.id, it) }
            items.filter { m ->
                m.malId == null && WorkMatcher.sameTitle(m, names) && WorkMatcher.sameAuthors(m.authors, entry.authors)
            }.forEach { out.putIfAbsent(it.id, it) }
            if (out.values.any { it.malId == entry.id }) break
            delay(spacingMs)
        }
        return out.values.sortedByDescending { it.malId == entry.id }.take(2)
    }

    /** La obra en todo MangaDex (aunque no tenga capítulos en español): da sus títulos en español. */
    private suspend fun mangaDexMatch(entry: MalEntry): MdLookup? =
        providers.mangaDexLookup(listOfNotNull(entry.altTitles.firstOrNull(), entry.title).distinct())
            ?.takeIf { it.manga.malId == null || it.manga.malId == entry.id }

    /** El tipo que dice MyAnimeList (Manga/Manhwa/Manhua) es fiable: gana al que adivine la fuente. */
    private fun withOrigin(manga: Manga, entry: MalEntry, md: MdLookup?): Manga =
        manga.copy(originalLanguage = entry.originalLanguage ?: manga.originalLanguage ?: md?.manga?.originalLanguage)

    /**
     * Busca la obra en las extensiones instaladas, con sus títulos en español (de MangaDex), en
     * inglés, el original y los alias guardados. Primero en las fuentes que más se usan; en las
     * demás, solo con los dos primeros títulos. Cada candidata con el mismo título se comprueba
     * antes de aceptarla; si no llega a [progress], se sigue buscando una que llegue.
     */
    private suspend fun findInExtensions(
        entry: MalEntry,
        md: MdLookup?,
        pool: SourcePool,
        step: String,
        progress: Double = 0.0,
        exclude: String? = null,
        mode: LocateMode = LocateMode.QUICK,
    ): Search {
        if (pool.active.isEmpty()) return Search(null, 0)
        val titles = listOf(entry.title) + entry.altTitles +
            md?.let { listOf(it.manga.title) + it.manga.altTitles + it.spanishTitles }.orEmpty()
        val names = WorkMatcher.names(titles)
        val authors = entry.authors + md?.manga?.authors.orEmpty()
        val queries = TitleQueries.plan(md?.spanishTitles.orEmpty().take(2) + listOfNotNull(entry.altTitles.firstOrNull(), entry.title), max = 3)
        val tried = HashSet<String>()
        val asked = HashSet<Long>()
        var best: Hit? = null
        var checked = 0
        for ((chunkIndex, chunk) in pool.active.toList().chunked(SOURCES_PER_ROUND).withIndex()) {
            val chunkQueries = if (chunkIndex == 0) queries else queries.take(2)
            for (query in chunkQueries) {
                val sources = chunk.filter { it in pool.active }
                if (sources.isEmpty()) break
                _state.update {
                    it.copy(
                        progress = "Buscando dónde leer $step: «$query» en tus extensiones " +
                            "(${if (mode == LocateMode.COMPARE) "comparando" else "la primera que baste"}; como mucho ${queries.size} títulos y $MAX_CHECKED obras)…",
                    )
                }
                sources.forEach { asked += it.id }
                val results = providers.searchSources(sources, query)
                results.forEach { (src, items) ->
                    if (items == null) {
                        val count = (pool.failures[src.id] ?: 0) + 1
                        pool.failures[src.id] = count
                        if (count >= 2) pool.active.remove(src)
                    } else {
                        pool.failures.remove(src.id)
                    }
                }
                val candidates = results.flatMap { (_, items) -> items.orEmpty() }
                    .filter { it.id != exclude && WorkMatcher.sameTitle(it, names) && tried.add(it.id) }
                for (candidate in candidates) {
                    if (checked >= MAX_CHECKED) return Search(best, asked.size, checked)
                    checked++
                    val hit = verify(candidate, entry, authors) ?: continue
                    // La mejor según las reglas del comparador (tener el siguiente, edición, capítulos
                    // distintos, último, huecos, partes…), no la del número más alto.
                    if (best == null || hit.betterThan(best, progress)) best = hit
                    if (mode == LocateMode.QUICK && hit.sufficient(progress)) return Search(best, asked.size, checked)
                }
            }
        }
        return Search(best, asked.size, checked)
    }

    /** Comprueba una obra de extensión con el mismo título: mismos autores, mismo país y con capítulos. */
    private suspend fun verify(candidate: Manga, entry: MalEntry, authors: List<String>): Hit? {
        val details = providers.details(candidate) ?: candidate
        // Auditoría v1.0.62 (P0): una novela o un cómic occidental no es fuente de esta obra, aunque
        // tenga el mismo título y más capítulos (la novela de un manhwa suele tener más).
        if (!entry.isNovel && com.mangamanhwa.app.data.works.Editions.isNovel(details.title)) return null
        if (com.mangamanhwa.app.data.FormatClassifier.classify(null, details.genres) == com.mangamanhwa.app.data.WorkFormat.INCOMPATIBLE) return null
        if (!WorkMatcher.sameAuthors(details.authors, authors)) return null
        if (!sameOrigin(details.originalLanguage, entry.originalLanguage)) return null
        val chapters = providers.chapters(details)
        if (chapters.isNullOrEmpty() || !plausible(entry, chapters)) return null
        // Capítulos de novela (texto) en la lista: la novela o un catálogo mixto, no la fuente del cómic
        // (auditoría v1.0.74 §2). Sin pruebas se descarta: mejor buscar otra.
        if (!entry.isNovel && com.mangamanhwa.app.data.works.Coverage.of(chapters).textChapters > 0) return null
        return Hit(details, chapters)
    }

    private fun sameOrigin(a: String?, b: String?): Boolean {
        if (a == null || b == null) return true
        fun key(l: String) = if (l.startsWith("zh")) "zh" else l
        return key(a) == key(b)
    }

    /** Una obra terminada de 20 capítulos no puede tener 300: sería otra con el mismo nombre. */
    private fun plausible(entry: MalEntry, chapters: List<Chapter>): Boolean {
        if (entry.numChapters <= 0) return true
        val last = ChapterClassifier.narrativeNumbers(chapters).maxOrNull() ?: return true
        return last <= entry.numChapters * 1.5 + 5
    }

    /**
     * Marca como leídos los capítulos que MyAnimeList dice que ya se leyeron (al abrir la obra o al
     * encontrarle fuente). Si la fuente aún no tiene todos, se marcan los que hay y el resto cuando
     * salgan; los que se desmarquen a mano no se vuelven a marcar solos.
     */
    suspend fun applyProgress(id: String, chapters: List<Chapter>) {
        val mangaId = works.workIdOf(id) ?: return
        val link = dao.get(mangaId) ?: return
        if (!isOwned(link) || link.malId == 0 || link.malChaptersRead <= link.appliedRead) return
        // «Traer cambios de MyAnimeList» apagado: lo leído allí no se marca en Shiori.
        if (!optionsOf().importRemote) return
        // Solo en su fuente activa (lo aplicado se apunta una vez, para esa fuente).
        val active = db.libraryDao().get(mangaId)?.sourceId ?: return
        if (chapters.any { it.mangaId != active }) return
        val available = ChapterClassifier.narrativeNumbers(chapters).filter { it > 0 }.maxOrNull() ?: return
        val target = link.malChaptersRead
        val done = db.progressDao().completedFor(mangaId).mapTo(HashSet()) { it.chapterId }
        // Los avisos y anuncios no se marcan: no son capítulos de la historia.
        val toMark = chapters.filter { c ->
            if (ChapterClassifier.isExcluded(c)) return@filter false
            val n = c.numberValue ?: return@filter false
            n > link.appliedRead && n <= target && c.id !in done
        }
        if (toMark.isNotEmpty()) repository.setChaptersRead(toMark, read = true, notify = false, origin = com.mangamanhwa.app.data.stats.ActivityKind.MAL)
        val applied = minOf(target, floor(available).toInt())
        if (applied > link.appliedRead) dao.upsert(link.copy(appliedRead = applied))
    }

    fun disconnect() {
        synchronized(pending) {
            pushJob?.cancel()
            pending.clear()
        }
        client.logout()
        // M6: se olvida lo de esta conexión; «Sincronizar sola» y las obras vinculadas a mano por enviar se conservan.
        prefs.edit { remove(KEY_LAST_SYNC).remove(KEY_LINK_QUEUE).remove(KEY_LAST_REVIEW).remove(KEY_LAST_REVIEW_AT) }
        // Los vínculos se conservan (qué obra es, capítulos leídos y valoración importados): son
        // parte de la biblioteca. Solo se olvida en qué estado coincidían, para comparar de nuevo al reconectar.
        scope.launch { runCatching { dao.forgetSyncState() } }
        _state.value = MalSyncState(autoSync = autoSync)
    }

    /** Termina la conexión con lo que devuelve MyAnimeList y sincroniza la biblioteca. */
    suspend fun finishLogin(uri: android.net.Uri) {
        client.handleCallback(uri)
        _state.update { it.copy(message = "Conectado como ${client.account.value?.name}.") }
        syncNow(userAsked = false)
    }

    // ---- Cuentas ----

    /**
     * La cuenta conectada. Si la sesión venía de una versión que no guardaba la cuenta, sus vínculos
     * sin cuenta pasan a ella (se crearon con esa misma sesión). En una conexión nueva no.
     */
    private suspend fun account(): Int {
        val id = client.accountId()
        if (client.isLegacySession) {
            dao.adoptUnowned(id)
            client.markLegacyAdopted()
        }
        return id
    }

    /** El vínculo es de la cuenta conectada (sin pedir nada a MyAnimeList). */
    private fun isOwned(link: MalLinkEntity): Boolean {
        val id = client.knownAccountId
        return if (id != null) link.account == id else client.isLegacySession && link.account == null
    }

    private fun foreignNote(count: Int): String = when (count) {
        0 -> ""
        1 -> " 1 obra tiene seguimiento de otra cuenta y no se tocó (ver «Revisar vínculos»)."
        else -> " $count obras tienen seguimiento de otra cuenta y no se tocaron (ver «Revisar vínculos»)."
    }

    /**
     * Pasa a la cuenta conectada el seguimiento de otra cuenta (o sin cuenta). Solo a petición del
     * usuario, con confirmación. Después se sincroniza: gana lo de Shiori y los capítulos leídos nunca bajan.
     */
    fun transferToThisAccount() {
        if (_state.value.running) return
        scope.launch {
            runCatching {
                val moved = lock.withLock { dao.transferTo(account()) }
                _state.update { it.copy(message = "$moved ${if (moved == 1) "vínculo pasado" else "vínculos pasados"} a esta cuenta. Sincronizando…") }
                syncAll(userAsked = false)
            }.onFailure { e ->
                if (e !is CancellationException) _state.update { it.copy(message = "No se pudo pasar: ${e.message}") }
            }
        }
    }

    /** Informe de los vínculos guardados (solo lectura: no cambia ni borra nada). */
    suspend fun review(): LinkReview {
        val links = dao.all()
        val library = db.libraryDao().getAll().associateBy { it.mangaId }
        val found = links.filter { it.malId > 0 }
        val inLibrary = found.filter { it.mangaId in library }
        val current = client.knownAccountId
        // Obras quitadas: se clasifican sin tocar nada (no se borra ni se une ningún registro).
        val retired = found.filter { it.mangaId !in library }
        val libraryMal = inLibrary.mapTo(HashSet()) { it.malId }
        val libraryTitles = library.values.mapTo(HashSet()) { normalizeTitle(it.title) } +
            inLibrary.map { normalizeTitle(it.malTitle) }
        fun sameTitle(link: MalLinkEntity) = normalizeTitle(link.malTitle) in libraryTitles
        fun titleOf(link: MalLinkEntity) = link.malTitle.ifBlank { link.mangaId }
        return LinkReview(
            total = links.size,
            notFound = links.size - found.size,
            inLibrary = inLibrary.size,
            withoutSource = inLibrary.count { library[it.mangaId]?.sourceId == null },
            libraryWithoutLink = library.keys.count { id -> links.none { it.mangaId == id } },
            orphans = retired.filter { it.malId !in libraryMal && !sameTitle(it) }.map(::titleOf).sorted(),
            orphansSameMal = retired.filter { it.malId in libraryMal }.map(::titleOf).sorted(),
            orphansSameTitle = retired.filter { it.malId !in libraryMal && sameTitle(it) }.map(::titleOf).sorted(),
            duplicates = inLibrary.groupBy { it.malId }.values.filter { it.size > 1 }
                .map { group -> group.first().malTitle to group.map { library.getValue(it.mangaId).title } },
            thisAccount = found.count { current != null && it.account == current },
            otherAccount = found.count { it.account != null && it.account != current },
            noAccount = found.count { it.account == null },
            foreignInLibrary = inLibrary.count { it.account != current },
            storage = client.storageReport(),
        )
    }

    // ---- Internos ----

    // ---- M4 (complemento): identificar en segundo plano, revisar toda la Biblioteca y buscar de nuevo ----

    private val soon = LinkedHashSet<String>()
    private var soonJob: Job? = null

    /**
     * Identifica la obra en segundo plano, sin prisa y sin repetir búsquedas recientes (al añadirla a la
     * Biblioteca, al abrir su ficha sin identificar, al vincular otra fuente). Solo si se pueden consultar los
     * datos públicos de MyAnimeList; nunca cambia tu lista.
     */
    fun identifySoon(id: String) {
        if (!client.canQueryPublic) return
        synchronized(soon) {
            soon += id
            if (soonJob?.isActive == true) return
            soonJob = scope.launch {
                delay(IDENTIFY_DELAY_MS)
                while (true) {
                    // Al vaciarse la cola se suelta el trabajo en el mismo bloqueo: una obra que llegue durante
                    // refreshQueue() arranca otro y no se queda esperando para siempre.
                    val next = synchronized(soon) { soon.firstOrNull()?.also { soon.remove(it) } ?: run { soonJob = null; null } } ?: break
                    runCatching {
                        val workId = works.workIdOf(next) ?: return@runCatching
                        // M6-1 §3.1: con su búsqueda manual abierta, decide el usuario (se volverá a intentar otro día).
                        if (identifier.isHeld(workId)) return@runCatching
                        identifier.identify(workId, force = false)
                        accountOrNull()?.let { account -> lock.withLock { linkFromIdentityQueued(workId, db.libraryDao().get(workId)?.title.orEmpty(), account) } }
                    }.onFailure { if (it is CancellationException) throw it }
                }
                refreshQueue()
                drainSoon()
            }
        }
    }

    /**
     * «Volver a buscar coincidencias» (ficha): busca ya con todos los títulos conocidos, aunque se buscara hace
     * poco, y devuelve las candidatas para elegir. M6-1 §3.1: nunca vincula sola (es la búsqueda manual): una
     * coincidencia segura queda como propuesta y nada se sincroniza hasta que la confirmes.
     */
    suspend fun identifyNow(id: String): IdentifyResult {
        val workId = works.workIdOf(id) ?: id
        val outcome = identifier.identify(workId, force = true, autoLink = false)
        accountOrNull()?.let { account -> lock.withLock { linkFromIdentityQueued(workId, db.libraryDao().get(workId)?.title.orEmpty(), account) } }
        refreshQueue()
        drainSoon()
        val candidates = outcome.verdict?.candidates.orEmpty().map { c ->
            MalCandidate(c.entry, c.reasons.joinToString(" · "))
        }
        return IdentifyResult(outcome.status, outcome.message, candidates, outcome.alreadyLinked)
    }

    /** M6-1 §3.1: la búsqueda manual de la obra está abierta (ficha): nada la vincula solo hasta [releaseManual]. */
    /** Devuelve la obra retenida, para soltarla con [releaseManual] sin volver a buscarla. */
    suspend fun holdManual(id: String): String = (works.workIdOf(id) ?: id).also { identifier.holdManual(it) }

    fun releaseManual(workId: String) = identifier.releaseManual(workId)

    /** Totales para el botón «Revisar vinculaciones con MyAnimeList» (toda la Biblioteca, sin filtros). */
    fun observeLinkCounts(): Flow<MalLinkCounts> = kotlinx.coroutines.flow.combine(
        works.observeLibraryIds(),
        db.workDao().observeMalStatuses(),
        dao.observeAll(),
        db.malIdentifyDao().observeAll(),
    ) { library, malRefs, links, identified ->
        val ids = library.filter { com.mangamanhwa.app.data.works.WorkIds.isWork(it) }.toSet()
        val withMal = malRefs.mapTo(HashSet()) { it.workId }
        val account = client.knownAccountId
        val mine = links.filter { it.account == account }.associateBy { it.mangaId }
        val doubtful = identified.filter { it.statusOf.needsChoice }.mapTo(HashSet()) { it.workId }
        val linked = ids.count { effectivelyLinked(it, withMal, mine) }
        val toConfirm = ids.count { id ->
            !effectivelyLinked(id, withMal, mine) && (id in doubtful || (mine[id]?.proposedMalId ?: 0) > 0)
        }
        MalLinkCounts(
            total = ids.size, linked = linked, unlinked = ids.size - linked, toConfirm = toConfirm,
            pending = ids.count { id -> mine[id]?.let { it.dirty && it.malId > 0 } == true },
            inRemoteList = ids.count { id -> mine[id]?.let { it.malId > 0 && it.syncedStatus != null } == true },
        )
    }.combine(_state) { c, s -> c.copy(syncErrors = s.errors.size, lastSync = s.lastSync) }
        .combine(_linkCheck) { c, check -> c.copy(needsReview = check.suspects.size, checked = check.done > 0) }

    /**
     * M5.1 §4.2: las obras de la Biblioteca sin vincular, con el motivo por el que siguen así (lo que guardó la última
     * identificación de cada una; no consulta nada). Las que esperan que elijas, primero; luego por título.
     */
    fun observePending(): Flow<List<PendingWork>> = kotlinx.coroutines.flow.combine(
        db.libraryDao().observeAll(),
        db.workDao().observeMalStatuses(),
        dao.observeAll(),
        db.malIdentifyDao().observeAll(),
    ) { library, malRefs, links, identified ->
        val withMal = malRefs.mapTo(HashSet()) { it.workId }
        val account = client.knownAccountId
        val mine = links.filter { it.account == account }.associateBy { it.mangaId }
        val byWork = identified.associateBy { it.workId }
        library.asSequence()
            .filter { com.mangamanhwa.app.data.works.WorkIds.isWork(it.mangaId) && !effectivelyLinked(it.mangaId, withMal, mine) }
            .map { entry ->
                val id = byWork[entry.mangaId]
                val state = when {
                    (mine[entry.mangaId]?.proposedMalId ?: 0) > 0 -> PendingState.PROBABLE
                    id == null -> PendingState.UNREVIEWED
                    else -> PendingState.of(id.statusOf)
                }
                PendingWork(entry.mangaId, entry.title, entry.coverUrl, state, id?.reason.orEmpty().takeIf { state != PendingState.UNREVIEWED }.orEmpty())
            }
            .sortedWith(compareBy<PendingWork>({ it.state != PendingState.PROBABLE }, { it.title.lowercase() }))
            .toList()
    }

    /**
     * M4.2 §1.6: el único criterio de «vinculada» (botón de Biblioteca, revisión, diagnóstico global): la obra tiene
     * su número de MyAnimeList como referencia, o el vínculo de la cuenta conectada lo tiene.
     */
    private fun effectivelyLinked(id: String, withMal: Set<String>, mine: Map<String, MalLinkEntity>): Boolean =
        id in withMal || (mine[id]?.malId ?: 0) > 0

    /**
     * M4.2 §1.6: repara lo inequívoco: un vínculo de la cuenta con número cuya obra no tiene esa referencia (y nadie
     * más la tiene) la recibe. Si otra obra tiene ese número no se toca (es un conflicto que decides tú).
     * Devuelve cuántas se repararon.
     */
    private suspend fun repairLinks(account: Int, library: Map<String, String>): List<ReviewItem> {
        val fixed = mutableListOf<ReviewItem>()
        for (link in dao.all()) {
            if (link.account != account || link.malId <= 0 || link.mangaId !in library) continue
            if (works.malRef(link.mangaId) != null) continue
            if (works.attach(link.mangaId, MalIds.of(link.malId), prefer = false)) {
                fixed += ReviewItem(link.mangaId, library.getValue(link.mangaId), "Ya estaba vinculada en tu cuenta con «${link.malTitle}»: se completó la identidad.")
            }
        }
        return fixed
    }

    private val _linkReview = MutableStateFlow(LinkReviewState())
    /** La revisión de toda la Biblioteca (botón de Biblioteca). */
    val linkReview: StateFlow<LinkReviewState> = _linkReview.asStateFlow()
    private var reviewJob: Job? = null

    /**
     * «Revisar vinculaciones con MyAnimeList»: intenta identificar TODAS las obras de la Biblioteca sin
     * vinculación válida (sin mirar los filtros), también las que antes no se encontraron (sin esperar 7 días).
     * Una sola a la vez; se puede cancelar conservando lo hecho; se detiene si se desconecta MyAnimeList,
     * cambia la cuenta o se pierde la conexión. Solo identifica: no cambia fuente, progreso, descargas,
     * valoraciones, reseñas, colecciones ni tu estado, y no añade nada a tu lista.
     */
    fun startReview(resume: Boolean = false): Boolean {
        if (!client.connected) return false
        val before: LinkReviewState
        synchronized(_linkReview) {
            if (_linkReview.value.running) return false
            before = _linkReview.value
            // M4.3 §10: reanudar sigue por las obras que faltaban, con los resultados que ya había.
            _linkReview.value = if (resume && before.canResume) before.copy(running = true, finished = false, stopped = null, waitUntil = null, resumed = true)
            else LinkReviewState(running = true)
        }
        reviewJob = scope.launch {
            val account = try {
                account()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _linkReview.update { it.copy(running = false, finished = true, stopped = "No se pudo comprobar la cuenta de MyAnimeList: ${e.message}") }
                return@launch
            }
            try {
                val library = db.libraryDao().getAll().sortedBy { it.title.lowercase() }
                if (!_linkReview.value.resumed) {
                    val repaired = repairLinks(account, library.associate { it.mangaId to it.title })
                    _linkReview.update { it.copy(repaired = repaired.size, repairedItems = repaired) }
                }
                // Todas las obras sin vinculación válida, sin mirar los filtros de la Biblioteca (el mismo criterio que el botón).
                val withMal = db.workDao().observeMalStatuses().first().mapTo(HashSet()) { it.workId }
                val mine = dao.all().filter { it.account == account }.associateBy { it.mangaId }
                val seen = _linkReview.value.reviewed
                val pending = library.filter { !effectivelyLinked(it.mangaId, withMal, mine) && it.mangaId !in seen }
                _linkReview.update { it.copy(total = it.done + pending.size, libraryTotal = library.size) }
                // M4.3 §10: por etapas. La primera pasa por todas; las siguientes solo por las que quedaron incompletas y
                // avanzaron (hicieron alguna consulta): así nunca da vueltas sin fin. MyAnimeList que pide esperar no
                // detiene la revisión: espera y sigue sola (con un límite de esperas seguidas).
                var queue = pending.map { it.mangaId to it.title }
                var round = 1
                while (queue.isNotEmpty() && round <= REVIEW_ROUNDS) {
                    _linkReview.update { it.copy(round = round, roundTotal = queue.size, roundDone = 0) }
                    val again = mutableListOf<Pair<String, String>>()
                    for ((workId, title) in queue) {
                        reviewStop(account)?.let { stop ->
                            _linkReview.update { it.stoppedWith(stop) }
                            return@launch
                        }
                        _linkReview.update { it.copy(current = title) }
                        var outcome = identifier.identify(workId, force = true)
                        var waits = 0
                        while (outcome.status == IdStatus.RATE_LIMITED && waits < REVIEW_MAX_WAITS) {
                            waits++
                            _linkReview.update { it.copy(waitUntil = System.currentTimeMillis() + REVIEW_WAIT_MS) }
                            delay(REVIEW_WAIT_MS)
                            _linkReview.update { it.copy(waitUntil = null) }
                            reviewStop(account)?.let { stop ->
                                _linkReview.update { it.stoppedWith(stop) }
                                return@launch
                            }
                            outcome = identifier.identify(workId, force = true)
                        }
                        // Sin contarla: al reanudar se vuelve a buscar esta misma obra.
                        if (outcome.status == IdStatus.RATE_LIMITED) {
                            _linkReview.update { it.stoppedWith("MyAnimeList sigue pidiendo esperar: revisión detenida. Reanúdala más tarde; seguirá por donde iba.") }
                            return@launch
                        }
                        lock.withLock { linkFromIdentityQueued(workId, title, account) }
                        val item = ReviewItem(workId, title, outcome.message)
                        _linkReview.update { s -> s.place(item, outcome.status, first = round == 1) }
                        if (outcome.status == IdStatus.INCOMPLETE && outcome.requests > 0) again += workId to title
                    }
                    queue = again
                    round++
                }
            } catch (e: CancellationException) {
                _linkReview.update { it.stoppedWith("Revisión detenida. Se conservan los resultados; puedes reanudarla.") }
                throw e
            } finally {
                _linkReview.update { it.copy(running = false, finished = true, current = null, waitUntil = null) }
                // M4.1 §3: la última revisión se recuerda (el panel la enseña aunque se cierre la app).
                val r = _linkReview.value
                prefs.edit { putLong(KEY_LAST_REVIEW_AT, System.currentTimeMillis()); putString(KEY_LAST_REVIEW, reviewLine(r)) }
                withContext(NonCancellable) { runCatching { refreshQueue() } }
                // M4.4 §8: al terminar (o detenerse), las vinculadas durante la revisión se sincronizan.
                drainSoon()
            }
        }
        return true
    }

    /** Detiene la revisión con [why]; pasada la primera etapa ya no hay obras sin revisar, y no se promete reanudar. */
    private fun LinkReviewState.stoppedWith(why: String) = copy(
        stopped = if (done < total) why else "Revisión detenida en la etapa $round: todas las obras ya se revisaron una vez. Se conservan los resultados.",
    )

    /** Por qué hay que parar la revisión ahora (null si puede seguir). */
    private fun reviewStop(account: Int): String? = when {
        !client.connected -> "Se desconectó MyAnimeList: revisión detenida. Se conservan los resultados."
        client.knownAccountId != account -> "Cambió la cuenta de MyAnimeList: revisión detenida. Se conservan los resultados."
        !repository.isOnline() -> "Sin conexión: revisión detenida. Se conservan los resultados; puedes reanudarla después."
        else -> null
    }

    /** La cuenta conectada (null sin cuenta o si no se puede comprobar ahora). */
    private suspend fun accountOrNull(): Int? = if (!client.connected) null else try {
        account()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    fun cancelReview() {
        reviewJob?.cancel()
    }

    private val _linkCheck = MutableStateFlow(LinkCheckState())
    /** M4.4 §6: «Comprobar las vinculaciones», la revisión preventiva de las obras ya vinculadas. */
    val linkCheck: StateFlow<LinkCheckState> = _linkCheck.asStateFlow()
    private var linkCheckJob: Job? = null

    /**
     * M4.4 §6: revisa las obras ya vinculadas: primero con lo guardado (sin consultar nada), al final las que no tienen
     * ficha de MyAnimeList guardada, de una en una. Retira solos los restos de vinculaciones anteriores ([MalIdentifier.repair]:
     * no cambia qué obra es) y deja en [LinkCheckState.suspects] las que conviene mirar; ninguna vinculación se cambia sola.
     * Se puede detener; lo revisado se conserva.
     */
    fun startLinkCheck(): Boolean {
        if (_linkCheck.value.running) return false
        // Antes de lanzar: dos toques seguidos no arrancan dos comprobaciones.
        _linkCheck.update { it.copy(running = true) }
        linkCheckJob = scope.launch {
            try {
                runLinkCheck()
            } finally {
                _linkCheck.update { it.copy(running = false, current = null, cancelled = !it.finished) }
            }
        }
        return true
    }

    fun cancelLinkCheck() {
        linkCheckJob?.cancel()
    }

    internal suspend fun runLinkCheck() {
        val library = db.libraryDao().getAll()
        val linked = library.mapNotNull { e -> works.malRef(e.mangaId)?.let { e to it } }
        val owners = linked.groupBy({ it.second }, { it.first.title })
        _linkCheck.value = LinkCheckState(running = true, total = linked.size)
        val later = mutableListOf<Pair<com.mangamanhwa.app.data.local.LibraryEntity, Int>>()
        suspend fun check(entry: com.mangamanhwa.app.data.local.LibraryEntity, malId: Int, meta: MalMetaEntity) {
            _linkCheck.update { it.copy(current = entry.title) }
            val repaired = runCatching { identifier.repair(entry.mangaId) }.onFailure { if (it is CancellationException) throw it }.getOrDefault(0)
            val own = (listOf(entry.title) + db.workTitleDao().of(entry.mangaId).filter { it.kind != WorkTitleEntity.MAL }.map { it.title })
                .distinctBy { normalizeTitle(it) }
            val people = db.workPeopleDao().of(entry.mangaId)
            val reasons = LinkCheck.reasons(
                ownTitles = own,
                malTitle = meta.title,
                malAltTitles = meta.altTitleList,
                ownAuthors = people.filter { it.source == com.mangamanhwa.app.data.people.WorkPersonEntity.SOURCE_PROVIDER }.map { it.name },
                malAuthors = meta.authorList,
                origin = db.workDao().work(entry.mangaId)?.originalLanguage ?: entry.originalLanguage,
                mediaType = meta.mediaType,
                sharedWith = owners[malId].orEmpty().firstOrNull { it != entry.title },
            )
            val byYou = db.malIdentifyDao().get(entry.mangaId)?.reason == MalIdentifier.BY_YOU
            _linkCheck.update { s ->
                s.copy(
                    done = s.done + 1,
                    repaired = s.repaired + repaired,
                    suspects = if (reasons.isEmpty()) s.suspects else s.suspects + ReviewItem(
                        entry.mangaId, entry.title,
                        "«${meta.title}» (nº $malId)${if (byYou) ", elegida por ti" else ""}: " + reasons.joinToString(" "),
                    ),
                )
            }
        }
        for ((entry, malId) in linked) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            val meta = repository.malMeta.cached(malId)
            if (meta == null) later += entry to malId else check(entry, malId, meta)
        }
        _linkCheck.update { it.copy(online = later.size) }
        for ((entry, malId) in later) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            val meta = runCatching { repository.malMeta.get(malId) }.onFailure { if (it is CancellationException) throw it }.getOrNull()
            if (meta == null) _linkCheck.update { it.copy(done = it.done + 1) } else check(entry, malId, meta)
            _linkCheck.update { it.copy(online = it.online - 1) }
            delay(spacingMs)
        }
        _linkCheck.update { it.copy(finished = true) }
    }

    /** La última revisión de toda la Biblioteca (fecha y resultado), o null si nunca se hizo. */
    fun lastReview(): Pair<Long, String>? =
        prefs.getLong(KEY_LAST_REVIEW_AT, 0).takeIf { it > 0 }?.let { it to prefs.getString(KEY_LAST_REVIEW, "").orEmpty() }

    /**
     * M4.1 §4: diagnóstico copiable de la identificación de una obra: títulos conocidos y de dónde salen, consultas,
     * candidatas y por qué. Sin datos de la cuenta (ni usuario, ni correo, ni claves).
     */
    suspend fun diagnosis(id: String): String {
        val workId = works.workIdOf(id) ?: id
        val manual = identifier.manualDiagnosis(workId)?.let { d ->
            "\n\n— Última búsqueda manual —\n" + com.mangamanhwa.app.data.extensions.ExtensionHealth.sanitize(d.toText(db.libraryDao().get(workId)?.title ?: workId, null))
        }.orEmpty()
        return storedDiagnosis(workId) + manual + historyText(workId)
    }

    /** M4.4 §10: lo último de cada tipo y el historial acotado de la obra. */
    private suspend fun historyText(workId: String): String {
        val rows = runCatching { db.malHistoryDao().of(workId) }.getOrDefault(emptyList())
        if (rows.isEmpty()) return ""
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.ROOT)
        fun line(r: MalHistoryEntity) = "${fmt.format(java.util.Date(r.at))} · ${MalHistoryEntity.label(r.kind)}" +
            (if (r.malId > 0) " · nº ${r.malId}" else "") + " · ${r.detail}"
        return buildString {
            append("\n\n— Lo último de cada tipo —")
            listOf(MalHistoryEntity.AUTO, MalHistoryEntity.SEARCH, MalHistoryEntity.LINK, MalHistoryEntity.CORRECTION, MalHistoryEntity.REJECT).forEach { k ->
                append("\n${MalHistoryEntity.label(k)}: ").append(rows.firstOrNull { it.kind == k }?.let { fmt.format(java.util.Date(it.at)) } ?: "ninguna")
            }
            append("\n\n— Historial (últimos ${rows.size}, solo en este móvil) —")
            rows.forEach { append("\n").append(line(it)) }
        }
    }

    private suspend fun storedDiagnosis(workId: String): String {
        val title = db.libraryDao().get(workId)?.title ?: db.workDao().work(workId)?.title ?: workId
        works.malRef(workId)?.let { malId ->
            val record = db.malIdentifyDao().get(workId)
            return (record?.diagnosis?.toText(title, IdStatus.LINKED) ?: "Diagnóstico de identificación en MyAnimeList — $title") +
                "\n\nVinculada con el número $malId de MyAnimeList."
        }
        val record = db.malIdentifyDao().get(workId)
            ?: return "Diagnóstico de identificación en MyAnimeList — $title\nAún no se ha buscado en MyAnimeList."
        // Saneado también aquí: lo guardado antes de M4.1 pudo incluir mensajes de error sin limpiar.
        return com.mangamanhwa.app.data.extensions.ExtensionHealth.sanitize(
            record.diagnosis?.toText(title, record.statusOf)
                ?: ("Diagnóstico de identificación en MyAnimeList — $title\nResultado: ${record.statusOf.label}\nMotivo: ${record.reason}\n" +
                    "(Buscada con una versión anterior: no hay detalle de las consultas. Vuelve a buscar para obtenerlo.)"),
        )
    }

    /** M4.1 §4: diagnóstico global (toda la Biblioteca): cuántas obras hay en cada estado y la última revisión. */
    suspend fun globalDiagnosis(): String {
        val library = db.libraryDao().getAll()
        val records = db.malIdentifyDao().all().associateBy { it.workId }
        // M4.2 §1.6: el mismo criterio que el botón de Biblioteca (antes solo contaba la referencia de la obra: las
        // vinculadas por la cuenta salían como «sin buscar todavía»).
        val withMal = db.workDao().observeMalStatuses().first().mapTo(HashSet()) { it.workId }
        val account = client.knownAccountId
        val mine = dao.all().filter { it.account == account }.associateBy { it.mangaId }
        val linked = library.filterTo(HashSet()) { effectivelyLinked(it.mangaId, withMal, mine) }
        val byStatus = library.groupBy { e ->
            when {
                e in linked -> "Vinculadas"
                else -> records[e.mangaId]?.let { r -> if (r.engine < MalIdentifier.ENGINE) "Buscadas con la versión anterior (se volverán a buscar)" else r.statusOf.label } ?: "Sin buscar todavía"
            }
        }
        return buildString {
            appendLine("Diagnóstico de vinculaciones con MyAnimeList (toda la Biblioteca)")
            appendLine("MyAnimeList conectado: ${if (client.connected) "sí" else "no"}")
            appendLine("Versión del motor de identificación: ${MalIdentifier.ENGINE}")
            appendLine("Obras en la Biblioteca: ${library.size}")
            byStatus.entries.sortedByDescending { it.value.size }.forEach { (k, v) -> appendLine("  • $k: ${v.size}") }
            appendLine("  (Suma: ${byStatus.values.sumOf { it.size }} de ${library.size})")
            lastReview()?.let { (at, line) ->
                appendLine()
                appendLine("Última revisión: ${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.ROOT).format(java.util.Date(at))}")
                appendLine("  $line")
            }
            val open = library.filter { it !in linked }.mapNotNull { e -> records[e.mangaId]?.let { e to it } }
                .filter { (_, r) -> r.statusOf != IdStatus.LINKED }.sortedBy { it.first.title.lowercase() }
            if (open.isNotEmpty()) {
                appendLine()
                appendLine("Sin vincular (${open.size}):")
                open.forEach { (e, r) -> appendLine("  • ${e.title} — ${r.statusOf.label}: ${com.mangamanhwa.app.data.extensions.ExtensionHealth.sanitize(r.reason)}") }
            }
        }.trimEnd()
    }

    fun dismissReview() {
        if (!_linkReview.value.running) _linkReview.value = LinkReviewState()
    }

    companion object Merge {
        /** Marca, en la lista de no importadas, las novelas. */
        const val NOVEL_SUFFIX = " (novela)"

        /** M8 §2.5: cada obra «Sin fuente» se vuelve a buscar sola como mucho una vez por semana. */
        private const val WEEK_MS = 7 * 24 * 3_600_000L

        private const val KEY_LAST_SYNC = "last_sync"
        private const val KEY_AUTO = "auto_sync"
        private const val SESSION_EXPIRED = "La sesión de MyAnimeList caducó. Vuelve a conectar la cuenta en Ajustes."
        private const val KEY_LINK_QUEUE = "link_sync_queue"
        private const val KEY_MANUAL_ADD = "manual_add"
        private const val KEY_LAST_REVIEW = "last_review"
        private const val KEY_LAST_REVIEW_AT = "last_review_at"

        /** Una línea con el resultado de una revisión (cifras que suman lo revisado). */
        fun reviewLine(r: LinkReviewState): String =
            (if (r.repaired > 0) "${r.repaired} vinculadas reparadas sin buscar. " else "") +
            "${r.done} de ${r.total} revisadas: ${r.linked.size} vinculadas, ${r.toConfirm.size} por elegir, ${r.notFound.size} sin coincidencias, " +
                "${r.incomplete.size} incompletas, ${r.insufficient.size} con información insuficiente, ${r.conflicts.size} en conflicto, ${r.errors.size} con errores" +
                (r.stopped?.let { ". $it" } ?: "")
        private const val PUSH_DELAY_MS = 4_000L
        private const val REQUEST_SPACING_MS = 350L
        private const val SOURCES_PER_ROUND = 8
        private const val AUTO_SYNC_MS = 6 * 60 * 60 * 1000L
        private const val RETRY_NOT_FOUND_MS = 7 * 24 * 60 * 60 * 1000L
        /** Candidatas con el mismo título que se comprueban por obra (cada una son 2 peticiones). */
        private const val MAX_CHECKED = 4
        /** Búsquedas de texto en MyAnimeList al vincular a mano (más una por título de MangaDex). */
        private const val MAX_LINK_SEARCHES = 3
        private const val MAX_LINK_MANGADEX = 3
        private const val MAX_ERRORS = 5
        /** M4.3 §10: pasadas de la revisión (la 2.ª y la 3.ª, solo por las incompletas que avanzaron). */
        private const val REVIEW_ROUNDS = 3
        /** M4.3 §10: si MyAnimeList pide esperar, la revisión espera esto y sigue sola (como mucho estas veces seguidas). */
        internal var REVIEW_WAIT_MS = 60_000L
        private const val REVIEW_MAX_WAITS = 5
        private const val MAX_CHIPS = 10
        /** Pausa antes de identificar en segundo plano (para no competir con lo que se acaba de abrir). */
        private const val IDENTIFY_DELAY_MS = 3_000L
        const val PROPOSAL_CHANGED = "La propuesta ha cambiado mientras la mirabas: revisa la nueva antes de confirmarla."

        /**
         * Busca entre [results] la obra con alguno de los títulos [names] (normalizados). Es segura si
         * hay una sola (sin contar novelas) y su tipo no contradice el país de origen [origin]; si hay
         * varias, o su tipo no cuadra, es dudosa: se propone sin vincular.
         */
        fun titleMatch(results: List<MalEntry>, names: Set<String>, origin: String?): TitleMatch {
            val same = results.filter { r -> !r.isNovel && (listOf(r.title) + r.altTitles).any { normalizeTitle(it) in names } }
                .distinctBy { it.id }
            val first = same.firstOrNull() ?: return TitleMatch.None
            val kindFits = origin == null || first.originalLanguage == null || sameOriginKey(origin) == sameOriginKey(first.originalLanguage!!)
            return if (same.size == 1 && kindFits) TitleMatch.Sure(first) else TitleMatch.Doubtful(first)
        }

        private fun sameOriginKey(lang: String) = if (lang.startsWith("zh")) "zh" else lang

        /** ¿Gana el estado de MyAnimeList? (ver [syncOne]). */
        fun pickRemote(
            link: MalLinkEntity,
            local: ReadingStatus,
            remote: ReadingStatus,
            localUpdatedAt: Long,
            remoteUpdatedAt: Long,
        ): Boolean {
            val synced = ReadingStatus.entries.firstOrNull { it.name == link.syncedStatus }
            val localChanged = synced == null || local != synced || link.dirty
            val remoteChanged = synced == null || remote != synced
            return when {
                !localChanged -> true
                !remoteChanged -> false
                else -> !link.dirty && remoteUpdatedAt > localUpdatedAt
            }
        }
    }

    private fun stale(link: MalLinkEntity) = System.currentTimeMillis() - link.checkedAt > RETRY_NOT_FOUND_MS

    /**
     * Envía a MyAnimeList el estado y los capítulos leídos de una obra de la biblioteca, según
     * [MalOptions]. Solo se envía lo que cambió desde la última vez (repetirlo no hace nada). Una obra
     * que aún no está en la lista solo se añade con [MalOptions.autoAdd] o si el usuario la vinculó a
     * mano ([add]); al añadirla se envía su estado, que es lo que la crea en la lista.
     */
    private suspend fun push(mangaId: String, add: Boolean = false) {
        if (!client.connected) return
        val entry = db.libraryDao().get(mangaId) ?: return
        val account = account()
        val options = optionsOf()
        val existing = dao.get(mangaId)
        // Seguimiento de otra cuenta: no se envía a esta.
        if (existing != null && existing.account != account && existing.malId > 0) return
        val link = existing?.takeUnless { it.malId == 0 && (it.account != account || stale(it)) } ?: resolve(entry, account) ?: return
        if (link.malId == 0) return
        val manual = manualAddFor(link)
        // M6.1 §1: elegida a mano con «Sincronizar sola» apagada: se queda en Shiori hasta que sincronices tú (o la vuelvas
        // a activar). Ningún envío automático se la adelanta.
        if (manual?.waiting == true && !autoSync) return
        val add = add || manual != null
        // Sin estado sincronizado no se sabe si está en la lista: se trata como nueva.
        val onList = link.syncedStatus != null
        if (!onList && !options.autoAdd && !add) return
        // La quitaste tú de la lista desde Shiori: no se vuelve a añadir sola (M3 §21).
        if (!onList && link.offList && !add) return
        val localRead = localChaptersRead(mangaId)
        val read = maxOf(localRead, link.malChaptersRead)
        val status = ReadingStatus.from(entry.status)
        val sendStatus = !onList || (options.statuses && (link.dirty || status.name != link.syncedStatus))
        val sendRead = options.chapters && read > 0 && (!onList || link.dirty || read > link.malChaptersRead)
        if (sendStatus || sendRead) client.update(link.malId, status.takeIf { sendStatus }, read.takeIf { sendRead }, account)
        // Lo que viene de Shiori no se "aplica" de vuelta (no rellena capítulos saltados).
        val saved = dao.upsertIfStill(
            link.copy(
                malChaptersRead = if (sendRead) read else link.malChaptersRead,
                dirty = false,
                appliedRead = maxOf(link.appliedRead, localRead),
                syncedStatus = if (sendStatus) status.name else link.syncedStatus,
            ),
        )
        if (saved) manual?.let(::removeManualAdd)
    }

    /**
     * Una obra ya vinculada. El estado se decide comparando con el de la última vez que coincidían:
     * si solo cambió un lado, manda ese; si cambiaron los dos, el cambio más reciente. Los capítulos
     * leídos se quedan con el mayor de los dos. Devuelve true si cambió algo en algún lado.
     */
    private suspend fun syncOne(
        entry: LibraryEntity, stored: MalLinkEntity, remote: MalEntry?, options: MalOptions, account: Int,
    ): Boolean {
        // Volvió a tu lista (la añadiste en MyAnimeList): se olvida que la habías quitado desde Shiori (y lo que
        // se guarde después parte de ahí, para no volver a escribir la marca vieja).
        val link = if (remote != null && stored.offList) stored.copy(offList = false).also { dao.upsert(it) } else stored
        // No está en la lista de MyAnimeList: solo se añade si se pidió (nunca se borra nada allí), y nunca si la
        // quitaste tú de la lista desde Shiori (M3 §21).
        val waitingAdd = manualAddFor(link)
        // M6.1 §1: vinculada a mano con «Sincronizar sola» apagada: solo la envía «Sincronizar ahora», que la autoriza al
        // pedirla ([authorizeWaiting]). Si aún espera es que se vinculó después de pedirla (M7.1 §1.6): a la siguiente.
        if (waitingAdd?.waiting == true && !autoSync) return false
        val pendingAdd = waitingAdd
        val manual = pendingAdd != null
        if (remote == null && !manual && (!options.autoAdd || link.offList)) {
            if (link.syncedStatus != null || link.dirty) dao.upsert(link.copy(syncedStatus = null, dirty = false))
            return false
        }
        val localStatus = ReadingStatus.from(entry.status)
        val localRead = localChaptersRead(entry.mangaId)
        val remoteRead = remote?.chaptersRead ?: 0
        val useRemote = options.importRemote && options.statuses &&
            remote?.status != null && remote.status != localStatus &&
            pickRemote(link, localStatus, remote.status, localUpdatedAt = entry.updatedAt, remoteUpdatedAt = remote.updatedAt)
        val status = if (useRemote) remote!!.status!! else localStatus
        if (useRemote) db.libraryDao().setStatus(listOf(entry.mangaId), status.name, maxOf(entry.updatedAt, remote!!.updatedAt))
        val read = maxOf(localRead, remoteRead)
        // Al añadirla a la lista se envía su estado; después, solo si se sincronizan los estados.
        val pushStatus = remote?.status == null || (options.statuses && remote.status != status)
        val pushRead = options.chapters && remoteRead < localRead
        if (pushStatus || pushRead) {
            client.update(link.malId, status.takeIf { pushStatus }, read.takeIf { pushRead && it > 0 }, account)
            delay(spacingMs)
        }
        // Lo que dice MyAnimeList: con «Traer cambios» apagado no se marca nada en Shiori.
        val known = if (options.importRemote) read else maxOf(link.malChaptersRead, if (pushRead) localRead else remoteRead)
        // M6.1 §3: si mientras se enviaba la rechazaste o la vinculaste con otra, manda eso: no se guarda nada de esta.
        val saved = dao.upsertIfStill(
            link.copy(
                malChaptersRead = known,
                dirty = false,
                appliedRead = maxOf(link.appliedRead, localRead),
                syncedStatus = if (pushStatus || remote?.status == null) status.name else remote.status.name,
                malScore = if (options.scores) remote?.score ?: link.malScore else link.malScore,
            ),
        )
        if (!saved) return false
        pendingAdd?.let(::removeManualAdd)
        return useRemote || pushStatus || pushRead || (options.importRemote && remoteRead > link.malChaptersRead)
    }

    /** Busca la obra en MyAnimeList y guarda el vínculo (malId = 0 si no se encontró). */
    private suspend fun resolve(entry: LibraryEntity, account: Int): MalLinkEntity? {
        // La obra ya sabe su número de MyAnimeList (es parte de su identidad, no de una cuenta).
        works.malRef(entry.mangaId)?.let { id ->
            return MalLinkEntity(entry.mangaId, id, entry.title, 0, System.currentTimeMillis(), account = account).also { dao.upsert(it) }
        }
        // M4: identificación con todos los títulos conocidos, verificación y niveles de confianza (MalIdentifier).
        val outcome = identifier.identify(entry.mangaId)
        // Una búsqueda que no terminó no es «no encontrada»: no se guarda un vínculo vacío.
        if (outcome.status.unfinished) return null
        return linkFromIdentity(entry.mangaId, entry.title, account)
    }

    /**
     * El vínculo de esta cuenta según lo identificado: vinculada (con su número), por confirmar (propuesta, sin
     * enviar nada) o no encontrada. Identificar nunca añade la obra a tu lista: eso lo deciden las opciones de
     * la sincronización.
     */
    private suspend fun linkFromIdentity(workId: String, title: String, account: Int): MalLinkEntity {
        val now = System.currentTimeMillis()
        // Revisión de código (auditoría M4): un vínculo que ya funciona (con su número, de esta cuenta o de otra) no se
        // toca nunca; tampoco se cambia nada si la identificación falló (sin conexión…). Antes se reescribía con
        // malId = 0 y se perdían los capítulos sin enviar, el estado sincronizado y «quitada de tu lista».
        val existing = dao.get(workId)
        if (existing != null && existing.malId > 0) return existing
        if (existing != null && db.malIdentifyDao().get(workId)?.statusOf?.unfinished == true) return existing
        works.malRef(workId)?.let { id ->
            val known = dao.get(workId)?.takeIf { it.malId == id && it.account == account }
            return known ?: MalLinkEntity(workId, id, db.malIdentifyDao().get(workId)?.malTitle?.ifBlank { null } ?: title, 0, now, account = account)
                .also { dao.upsert(it) }
        }
        val record = db.malIdentifyDao().get(workId)
        val rejected = dao.get(workId)?.proposedMalId?.takeIf { it < 0 }
        val proposal = record?.takeIf { it.statusOf.needsChoice && it.malId > 0 && -it.malId != rejected }
        val link = MalLinkEntity(
            workId, 0, proposal?.malTitle.orEmpty(), 0, now, account = account,
            proposedMalId = proposal?.malId ?: rejected ?: 0,
        )
        dao.upsert(link)
        return link
    }

    /** [linkFromIdentity] y, si la obra acaba de quedar vinculada, a la cola de [drainLinkQueue]. */
    private suspend fun linkFromIdentityQueued(workId: String, title: String, account: Int): MalLinkEntity {
        val before = dao.get(workId)?.malId ?: 0
        return linkFromIdentity(workId, title, account).also {
            if (before <= 0 && it.malId > 0) {
                enqueueLinked(listOf(workId))
                identifier.history(workId, MalHistoryEntity.LINK, it.malId, "Vinculada sola por la identificación: ${db.malIdentifyDao().get(workId)?.reason.orEmpty()}")
            }
        }
    }

    private fun queuedLinks(): Set<String> = prefs.getStringSet(KEY_LINK_QUEUE, emptySet()).orEmpty().toSet()

    /**
     * M6.1 §3.2: una obra vinculada a mano que aún no ha llegado a tu lista (se añade aunque «Añadir obras nuevas» esté
     * apagado): el número y la cuenta con que la elegiste, y si espera a que sincronices tú ([waiting], «Sincronizar sola»
     * apagada) o ya la autorizaste y solo falta que salga (p. ej. no había conexión). Una por obra, guardada en el móvil.
     */
    internal data class ManualAdd(val workId: String, val malId: Int, val account: Int, val waiting: Boolean) {
        fun encode() = listOf(workId, malId, account, if (waiting) "espera" else "autorizada").joinToString("\t")

        companion object {
            fun decode(raw: String): ManualAdd? = raw.split('\t').takeIf { it.size == 4 }?.let { (w, m, a, k) ->
                ManualAdd(w, m.toIntOrNull() ?: return null, a.toIntOrNull() ?: return null, k == "espera")
            }
        }
    }

    private fun rawManualAdds(): Set<String> = prefs.getStringSet(KEY_MANUAL_ADD, emptySet()).orEmpty().toSet()

    private fun String.isManualAddOf(workId: String) = this == workId || startsWith(workId + "\t")

    private fun putManualAdd(add: ManualAdd) = synchronized(this) {
        prefs.edit { putStringSet(KEY_MANUAL_ADD, rawManualAdds().filterNot { it.isManualAddOf(add.workId) }.toSet() + add.encode()) }
    }

    /** Ya llegó: se olvida, salvo que entretanto la hayas vuelto a elegir (otra elección no se pierde). */
    private fun removeManualAdd(add: ManualAdd) = synchronized(this) {
        prefs.edit { putStringSet(KEY_MANUAL_ADD, rawManualAdds() - add.encode()) }
    }

    /**
     * Lo vinculado a mano que espera ahora mismo, de la cuenta conectada: lo que autoriza pulsar «Sincronizar ahora» en
     * este momento (M7.1 §1.6). Cada elección guarda la obra, el número y la cuenta: si después la cambias, ya no coincide.
     */
    internal fun waitingNow(): Set<String> = synchronized(this) {
        val now = client.knownAccountId
        rawManualAdds().filterTo(HashSet()) { r ->
            val add = ManualAdd.decode(r) ?: return@filterTo true // de la v1.0.219 (solo la obra): se completa al sincronizar
            add.waiting && (now == null || add.account == now)
        }
    }

    /**
     * «Sincronizar ahora»: lo vinculado a mano de [account] que esperaba al pedirla ([asked]) queda autorizado (y se
     * reintenta si no sale). Lo vinculado después, otra cuenta o una decisión posterior (quitarla, «Esta no es mi obra»,
     * otro número: cambian lo guardado) no.
     */
    private suspend fun authorizeWaiting(account: Int, asked: Set<String>) {
        // Las guardadas por la v1.0.219 (solo la obra) se completan antes con su vinculación; si seguían igual, cuentan.
        val legacy = synchronized(this) { rawManualAdds().filterTo(HashSet()) { it in asked && ManualAdd.decode(it) == null } }
        dao.all().filter { it.account == account && it.malId > 0 }.forEach { manualAddFor(it) }
        synchronized(this) {
            val raw = rawManualAdds()
            val updated = raw.mapTo(HashSet()) { r ->
                ManualAdd.decode(r)?.takeIf { it.waiting && it.account == account && (r in asked || it.workId in legacy) }
                    ?.copy(waiting = false)?.encode() ?: r
            }
            if (updated != raw) prefs.edit { putStringSet(KEY_MANUAL_ADD, updated) }
        }
    }

    /**
     * M6.1 §3.1: tu última decisión manda: quitarla de tu lista o de Shiori, «Esta no es mi obra» o pasar su número a otra
     * obra anulan la vinculación a mano que estaba por enviar. Solo de esa obra.
     */
    fun forgetPendingAdd(workId: String) = synchronized(this) {
        prefs.edit { putStringSet(KEY_MANUAL_ADD, rawManualAdds().filterNot { it.isManualAddOf(workId) }.toSet()) }
    }

    /**
     * La vinculación a mano pendiente que vale para [link]: el mismo número y la misma cuenta, y no la quitaste de tu lista
     * después. Las guardadas por la v1.0.219 (solo la obra) se completan con el vínculo actual.
     */
    private fun manualAddFor(link: MalLinkEntity): ManualAdd? = synchronized(this) {
        val raw = rawManualAdds()
        val stored = raw.firstNotNullOfOrNull { r -> ManualAdd.decode(r)?.takeIf { it.workId == link.mangaId } }
            ?: if (link.mangaId in raw && link.malId > 0 && link.account != null) {
                ManualAdd(link.mangaId, link.malId, link.account, waiting = !autoSync).also(::putManualAdd)
            } else {
                null
            }
        stored?.takeIf { it.malId == link.malId && it.account == link.account && !link.offList }
    }

    /**
     * M4.4 §8: obras recién vinculadas solas (identificación segura, revisión, obra nueva) que se sincronizan en cuanto se
     * pueda. Guardada en el móvil: sin conexión o si se cierra la app, sigue ahí; una obra no se repite. Solo con la
     * sincronización automática activada; si no, se queda en Shiori hasta que sincronices tú.
     */
    private fun enqueueLinked(ids: Collection<String>) {
        if (!autoSync || ids.isEmpty()) return
        synchronized(this) { prefs.edit().putStringSet(KEY_LINK_QUEUE, queuedLinks() + ids).apply() }
    }

    private var drainJob: Job? = null

    private fun drainSoon() {
        if (!autoSync || !client.connected || queuedLinks().isEmpty() || drainJob?.isActive == true) return
        drainJob = scope.launch { delay(PUSH_DELAY_MS); runCatching { drainLinkQueue() }.onFailure { if (it is CancellationException) throw it } }
    }

    /**
     * M4.4 §8: sincroniza la cola como «Sincronizar» haría con cada obra ([syncOne] con su entrada de tu lista): respeta
     * estados, capítulos, traer lo de MyAnimeList y «Añadir obras nuevas»; nunca vuelve a añadir una que quitaste de tu
     * lista. Las que fallan (sin conexión) se quedan para el siguiente intento. Devuelve cuántas quedan.
     */
    internal suspend fun drainLinkQueue(): Int {
        if (!autoSync || !client.connected) return queuedLinks().size
        for (id in queuedLinks()) {
            // Otra pasada (la de «pendientes» o la programada) puede haberla enviado mientras esta esperaba el cerrojo.
            val done = runCatching { lock.withLock { if (id in queuedLinks()) syncLinked(id) } }
                .onFailure { if (it is CancellationException) throw it }.isSuccess
            if (done) synchronized(this) { prefs.edit().putStringSet(KEY_LINK_QUEUE, queuedLinks() - id).apply() }
            delay(spacingMs)
        }
        refreshQueue()
        return queuedLinks().size
    }

    private suspend fun syncLinked(workId: String) {
        val entry = db.libraryDao().get(workId) ?: return
        val account = account()
        val link = dao.get(workId)?.takeIf { it.malId > 0 && it.account == account } ?: return
        syncOne(entry, link, client.listStatus(link.malId, account), optionsOf(), account)
    }

    /** Hasta qué capítulo (entero) se ha leído en Shiori. */
    private suspend fun localChaptersRead(mangaId: String): Int =
        db.progressDao().completedFor(mangaId).mapNotNull { it.chapterNumber?.toDoubleOrNull() }
            .maxOrNull()?.let { floor(it).toInt() } ?: 0
}

/** Qué hay guardado en los vínculos con MyAnimeList (ver [MalSync.review]). */
data class LinkReview(
    /** Vínculos guardados, encontrados o no. */
    val total: Int,
    /** Obras que se buscaron en MyAnimeList y no se encontraron (no cuentan en las copias). */
    val notFound: Int,
    /** Vínculos encontrados cuya obra está en la biblioteca. */
    val inLibrary: Int,
    /** De ellos, obras «Sin fuente». */
    val withoutSource: Int,
    /** Obras de la biblioteca que aún no se han buscado en MyAnimeList. */
    val libraryWithoutLink: Int,
    /**
     * Vínculos encontrados de obras que ya no están en la biblioteca (se quitaron): títulos en
     * MyAnimeList. Son históricos válidos: sirven para recuperar la obra si se vuelve a añadir.
     */
    val orphans: List<String>,
    /**
     * Vínculos de obras quitadas con el mismo número de MyAnimeList que una obra de la biblioteca:
     * otra identidad (antigua) de una obra que sí está, p. ej. de antes de cambiarla de fuente.
     */
    val orphansSameMal: List<String> = emptyList(),
    /**
     * Vínculos de obras quitadas con el mismo título que una obra de la biblioteca pero otro número
     * de MyAnimeList: posible inconsistencia (otra edición, adaptación o un vínculo equivocado).
     */
    val orphansSameTitle: List<String> = emptyList(),
    /** La misma obra de MyAnimeList vinculada a varias obras de la biblioteca: título y obras. */
    val duplicates: List<Pair<String, List<String>>>,
    val thisAccount: Int,
    val otherAccount: Int,
    val noAccount: Int,
    /** Obras de la biblioteca con seguimiento de otra cuenta o sin cuenta (no se sincronizan). */
    val foreignInLibrary: Int,
    /** Cómo está guardada la sesión en el móvil. */
    val storage: String,
)

/** Resultado de importar la lista de MyAnimeList. */
data class ImportResult(
    /** Obras nuevas en la biblioteca. */
    val added: Int = 0,
    /** Obras a las que se encontró dónde leer (nuevas o que no tenían capítulos). */
    val sourced: Int = 0,
    /** Títulos que siguen en la biblioteca sin fuente. */
    val withoutSource: List<String> = emptyList(),
    /** Novelas de la lista (Shiori no las lee: no se importan). */
    val novels: List<String> = emptyList(),
) {
    fun message(): String = buildString {
        append(
            when (added) {
                0 -> "No había obras nuevas en tu lista."
                1 -> "1 obra añadida a tu biblioteca."
                else -> "$added obras añadidas a tu biblioteca."
            },
        )
        if (sourced > 0) append(" Se encontró dónde leer $sourced.")
        if (withoutSource.isNotEmpty()) {
            append(" ${withoutSource.size} ${if (withoutSource.size == 1) "está" else "están"} «Sin fuente»: conservan su estado y progreso, y puedes buscarles fuente más tarde.")
        }
        if (novels.isNotEmpty()) append(" ${novels.size} ${if (novels.size == 1) "novela no se importó" else "novelas no se importaron"}.")
    }
}

/** Una obra de MyAnimeList propuesta para vincular a mano; [via]: cómo se encontró ("" = buscando el texto tal cual). */
data class MalCandidate(val entry: MalEntry, val via: String)

/** El número de una obra de MyAnimeList escrito o pegado por el usuario. */
object MalRefs {
    private val URL = Regex("myanimelist\\.net/manga/(\\d+)", RegexOption.IGNORE_CASE)
    private val EXPLICIT = Regex("^(?:id|mal)\\s*[:#]\\s*(\\d{1,9})$", RegexOption.IGNORE_CASE)

    /** "https://myanimelist.net/manga/12345/Titulo" → 12345. */
    fun link(text: String): Int? = URL.find(text.trim())?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }

    /** "id:12345" o "mal:12345" → 12345 (un número dicho expresamente). */
    fun explicitId(text: String): Int? =
        EXPLICIT.find(text.trim())?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }

    /** "12345" → 12345 (solo en la modalidad «Número»: por título, "86" es un título). */
    fun number(text: String): Int? =
        text.trim().takeIf { it.length in 1..9 && it.all(Char::isDigit) }?.toIntOrNull()?.takeIf { it > 0 }

    /** Enlace, "id:" o número suelto → número de MyAnimeList; null si no es nada de eso. */
    fun parse(text: String): Int? = link(text) ?: explicitId(text) ?: number(text)
}

/** Cómo se busca la obra al vincularla: por título (lo normal), por su número o por su enlace. */
enum class MalSearchMode(val label: String, val hint: String) {
    TITLE("Título", "Título de la obra (en español, inglés o japonés). Un enlace o «id:900692» también valen."),
    ID("Número", "Número de la obra en MyAnimeList, por ejemplo 900692."),
    LINK("Enlace", "Enlace de la obra en MyAnimeList (myanimelist.net/manga/…)."),
}

/** Resultado de buscar una obra por título en MyAnimeList (ver [MalSync.titleMatch]). */
sealed interface TitleMatch {
    data class Sure(val entry: MalEntry) : TitleMatch
    data class Doubtful(val entry: MalEntry) : TitleMatch
    data object None : TitleMatch
}

/** Totales de vinculación de toda la Biblioteca (sin filtros). */
/** M4.2 §1.7: un conflicto de vinculación: el número [malId] ya es de otra obra. */
/** M4.4 §5: lo que se retiró con «Esta no es mi obra». */
data class NotMine(val malId: Int, val malTitle: String, val mayBeInList: Boolean)

data class MalConflict(
    val malId: Int,
    val malTitle: String,
    val otherWorkId: String,
    val otherTitle: String,
    val otherInLibrary: Boolean,
    /** Para abrir la ficha de la otra obra (su fuente de lectura). */
    val otherRef: String?,
)

data class MalLinkCounts(
    val total: Int = 0,
    val linked: Int = 0,
    val unlinked: Int = 0,
    val toConfirm: Int = 0,
    /** M4.4 §9: cambios de Shiori por enviar y envíos que fallaron. */
    val pending: Int = 0,
    val syncErrors: Int = 0,
    val lastSync: Long = 0,
    /** Vinculadas que, según la última sincronización, están en tu lista de MyAnimeList. */
    val inRemoteList: Int = 0,
    /** Señaladas por «Comprobar vinculaciones existentes» ([checked] = se comprobó en esta sesión). */
    val needsReview: Int = 0,
    val checked: Boolean = false,
)

data class ReviewItem(val workId: String, val title: String, val detail: String)

/** M5.1 §4.2: por qué una obra de la Biblioteca sigue sin vincular. */
enum class PendingState(val label: String) {
    PROBABLE("Coincidencia probable"),
    NOT_FOUND("Sin coincidencias"),
    INSUFFICIENT("Información insuficiente"),
    INCOMPLETE("Búsqueda incompleta"),
    CONFLICT("Conflicto de vinculación"),
    UNREVIEWED("Pendiente de revisión"),
    ;

    companion object {
        fun of(status: IdStatus): PendingState = when {
            status.needsChoice -> PROBABLE
            status == IdStatus.NOT_FOUND -> NOT_FOUND
            status == IdStatus.INSUFFICIENT -> INSUFFICIENT
            status == IdStatus.CONFLICT -> CONFLICT
            status.unfinished -> INCOMPLETE
            else -> UNREVIEWED // LINKED sin vínculo efectivo (se retiró): hay que revisarla otra vez
        }
    }
}

/** M5.1 §4.2: una obra pendiente en «Buscar coincidencias». [reason]: lo que dijo su última búsqueda (puede estar vacío). */
data class PendingWork(val workId: String, val title: String, val coverUrl: String?, val state: PendingState, val reason: String)

/** Cómo va «Revisar vinculaciones con MyAnimeList». */
data class LinkReviewState(
    val running: Boolean = false,
    /** Obras sin vinculación válida que se revisan. */
    val total: Int = 0,
    val libraryTotal: Int = 0,
    /** M4.2: vínculos de la cuenta con número a los que les faltaba la referencia en la obra (reparados sin buscar). */
    val repaired: Int = 0,
    val done: Int = 0,
    /** La obra que se está comprobando. */
    val current: String? = null,
    val linked: List<ReviewItem> = emptyList(),
    val toConfirm: List<ReviewItem> = emptyList(),
    val notFound: List<ReviewItem> = emptyList(),
    val errors: List<ReviewItem> = emptyList(),
    /** M4.1: búsquedas que no terminaron (quedan títulos por consultar o MyAnimeList pidió esperar). */
    val incomplete: List<ReviewItem> = emptyList(),
    /** M4.1: solo se conocen títulos en español y ningún catálogo da el original. */
    val insufficient: List<ReviewItem> = emptyList(),
    /** M4.1: la coincidencia ya está vinculada a otra obra (no se cambió nada). */
    val conflicts: List<ReviewItem> = emptyList(),
    val finished: Boolean = false,
    /** Por qué se detuvo antes de terminar (cancelada, sin conexión, otra cuenta…). */
    val stopped: String? = null,
    /** M4.3 §13: las obras reparadas (para abrirlas desde el resumen). */
    val repairedItems: List<ReviewItem> = emptyList(),
    /** M4.3 §10: pasada actual y su avance (la 2.ª y la 3.ª repiten solo las incompletas). */
    val round: Int = 1,
    val roundTotal: Int = 0,
    val roundDone: Int = 0,
    /** M4.3 §10: MyAnimeList pidió esperar; la revisión sigue sola a esta hora. */
    val waitUntil: Long? = null,
    /** M4.3 §10: obras ya revisadas en esta revisión (reanudar sigue por las demás). */
    val reviewed: Set<String> = emptySet(),
    /** Se reanudó (no se vuelven a reparar vínculos). */
    val resumed: Boolean = false,
) {
    /** Se detuvo antes de terminar y se puede seguir por donde iba. */
    val canResume: Boolean get() = !running && stopped != null && done < total

    /**
     * Pone [item] en su grupo. En una pasada posterior, la obra ya estaba contada (en «incompletas»): se cambia de grupo
     * sin contarla otra vez.
     */
    fun place(item: ReviewItem, status: IdStatus, first: Boolean): LinkReviewState {
        val base = if (first) copy(done = done + 1, reviewed = reviewed + item.workId) else copy(incomplete = incomplete.filter { it.workId != item.workId })
        return when (status) {
            IdStatus.LINKED -> base.copy(linked = base.linked + item)
            IdStatus.TO_CONFIRM, IdStatus.MULTIPLE -> base.copy(toConfirm = base.toConfirm + item)
            IdStatus.NOT_FOUND -> base.copy(notFound = base.notFound + item)
            IdStatus.INCOMPLETE, IdStatus.RATE_LIMITED -> base.copy(incomplete = base.incomplete + item)
            IdStatus.INSUFFICIENT -> base.copy(insufficient = base.insufficient + item)
            IdStatus.CONFLICT -> base.copy(conflicts = base.conflicts + item)
            IdStatus.ERROR, IdStatus.CONNECTION -> base.copy(errors = base.errors + item)
        }.copy(roundDone = roundDone + 1)
    }
}

/** M4.3 §11: un título conocido de la obra para buscarlo a mano, con su tipo («Internacional», «Original»…). */
data class TitleChip(val title: String, val kind: String) {
    companion object {
        const val INTERNATIONAL = "Internacional"
        const val ORIGINAL = "Original"
        const val ALIAS = "Alias"
        const val ALTERNATIVE = "Alternativo"
        const val LIBRARY = "Biblioteca"
    }
}

/** Resultado de «Volver a buscar coincidencias». */
data class IdentifyResult(
    val status: IdStatus,
    val message: String,
    val candidates: List<MalCandidate>,
    val alreadyLinked: Boolean,
)
