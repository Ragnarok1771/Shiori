package com.mangamanhwa.app.ui.detail

import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.outlined.Schedule
import com.mangamanhwa.app.data.FichaSection
import com.mangamanhwa.app.data.download.DownloadState
import com.mangamanhwa.app.data.download.DownloadEntity
import androidx.compose.material3.AlertDialog
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Download
import com.mangamanhwa.app.data.hasReadingSource
import com.mangamanhwa.app.data.extensions.ExtIds
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.outlined.DownloadForOffline
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.foundation.gestures.scrollBy
import kotlinx.coroutines.launch
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.mangamanhwa.app.data.Chapter
import com.mangamanhwa.app.data.Manga
import com.mangamanhwa.app.data.ReadingStatus
import com.mangamanhwa.app.data.local.ChapterProgressEntity
import com.mangamanhwa.app.ui.components.LoadingBox
import com.mangamanhwa.app.ui.components.MessageBox

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(
    viewModel: DetailViewModel,
    onBack: () -> Unit,
    onRead: (chapterId: String) -> Unit,
    /** Abre otra obra en lugar de esta (tras cambiarla de fuente). */
    onReplace: (mangaId: String) -> Unit = {},
    /** Abre un capítulo de una fuente en una página y altura (marcadores y notas, M2 §13-14). */
    onReadAt: (sourceId: String, chapterId: String, page: Int, offset: Int) -> Unit = { _, chapterId, _, _ -> onRead(chapterId) },
    /**
     * M4 §25: las colecciones (con los mismos datos que la Biblioteca). Se crea solo al abrir «Colecciones», para
     * que la ficha no tarde más en abrirse.
     */
    collections: (@Composable () -> com.mangamanhwa.app.ui.collections.CollectionsModel)? = null,
    /** M4.4 §11.3: la ficha está subiendo (animación de entrada); false sin animación. */
    transitionRunning: () -> Boolean = { false },
    /** M5.1 §4.2: abrir directamente la búsqueda manual de MyAnimeList (desde «Revisar pendientes»). */
    openMalSearch: Boolean = false,
) {
    // M4.4 §11: la subida se avisa al modelo (la lista que llega a mitad espera a que termine) y se mide.
    val settled = trackRise(
        transitionRunning,
        onFirstFrame = viewModel.opening::firstFrame,
        onStart = viewModel::transitionStarted,
        onEnd = viewModel::transitionEnded,
    )
    var collectionsOpen by remember { mutableStateOf(false) }
    val manualCollections by viewModel.manualCollections.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val chapterNotes by viewModel.chapterNotes.collectAsStateWithLifecycle()
    var bookmarksOpen by remember { mutableStateOf(false) }
    val rating by viewModel.rating.collectAsStateWithLifecycle()
    val ratingWeights by viewModel.ratingWeights.collectAsStateWithLifecycle()
    var ratingOpen by remember { mutableStateOf(false) }
    val review by viewModel.review.collectAsStateWithLifecycle()
    var reviewOpen by remember { mutableStateOf(false) }
    if (reviewOpen) {
        com.mangamanhwa.app.ui.reviews.ReviewSheet(
            review = review,
            onSave = viewModel::saveReview,
            onDelete = viewModel::deleteReview,
            onDismiss = { reviewOpen = false },
        )
    }
    val removal by viewModel.removal.collectAsStateWithLifecycle()
    removal?.let { r ->
        com.mangamanhwa.app.ui.works.RemoveWorkDialog(
            data = r.data,
            running = r.running,
            result = r.result,
            onConfirm = viewModel::confirmRemoval,
            onRetryMal = viewModel::retryMalRemoval,
            onUndo = viewModel::undoShioriRemoval,
            onDismiss = viewModel::closeRemoval,
        )
    }
    if (ratingOpen) {
        com.mangamanhwa.app.ui.ratings.RatingSheet(
            rating = rating,
            currentWeights = ratingWeights,
            onQuick = viewModel::setQuickRating,
            onClearQuick = viewModel::clearQuickRating,
            onSaveAdvanced = viewModel::setAdvancedRating,
            onClearAdvanced = viewModel::clearAdvancedRating,
            onPrimary = viewModel::setRatingPrimary,
            onApplyWeights = viewModel::applyCurrentWeights,
            onSaveWeights = viewModel::saveRatingWeights,
            onDismiss = { ratingOpen = false },
        )
    }
    if (bookmarksOpen) {
        com.mangamanhwa.app.ui.bookmarks.BookmarksSheet(
            bookmarks = bookmarks,
            notes = chapterNotes,
            onOpen = { b -> bookmarksOpen = false; onReadAt(b.sourceId, b.chapterId, b.page, b.pageOffset) },
            onDelete = { viewModel.deleteBookmark(it.id) },
            onSaveNote = { b, text -> viewModel.setBookmarkNote(b.id, text) },
            onOpenChapterNote = { n -> bookmarksOpen = false; onReadAt(n.sourceId, n.chapterId, -1, 0) },
            onSaveChapterNoteOf = viewModel::setChapterNote,
            onDismiss = { bookmarksOpen = false },
            currentSource = state.manga?.id,
        )
    }
    var otherDialog by remember { mutableStateOf(false) }
    LaunchedEffect(state.movedTo) {
        state.movedTo?.let { id ->
            viewModel.consumeMoved()
            onReplace(id)
        }
    }
    var showStatusSheet by remember { mutableStateOf(false) }
    var downloadMenu by remember { mutableStateOf(false) }
    var confirmDeleteAll by remember { mutableStateOf(false) }
    var malDialog by remember { mutableStateOf(false) }
    // M5.1 §4.2: desde «Revisar pendientes» la ficha se abre con su búsqueda de MyAnimeList (una vez, no al volver).
    var malSearchDone by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    if (openMalSearch && !malSearchDone) {
        LaunchedEffect(Unit) { malSearchDone = true; malDialog = true; viewModel.malOpen() }
    }
    var malManage by remember { mutableStateOf(false) }
    var relink by remember { mutableStateOf<Triple<String?, com.mangamanhwa.app.data.mal.MalEntry, String?>?>(null) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    // M5.1 §5.5: cuándo entra el primer capítulo en la pantalla (no solo compuesto). Por sus claves: el recuento de filas
    // puede ser aún el de antes de que llegue la lista.
    LaunchedEffect(Unit) {
        androidx.compose.runtime.snapshotFlow {
            val ids = state.visibleChapters.mapTo(HashSet()) { it.id }
            val info = listState.layoutInfo
            info.visibleItemsInfo.any { it.key in ids && it.offset < info.viewportEndOffset }
        }.first { visible ->
            if (visible) viewModel.opening.rowVisible()
            visible || !viewModel.opening.measuring()
        }
    }
    val snackbar = remember { androidx.compose.material3.SnackbarHostState() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    var highlighted by remember { mutableStateOf<String?>(null) }
    var openingReport by remember { mutableStateOf<String?>(null) }
    // M4.3 §16: los fotogramas de los primeros segundos de la apertura, medidos por Android en este móvil.
    com.mangamanhwa.app.ui.reader.RecordFrames(viewModel.opening.frames) {
        if (viewModel.opening.measuring() && !viewModel.opening.inTransition) com.mangamanhwa.app.ui.reader.FrameStats.Context() else null
    }
    com.mangamanhwa.app.ui.reader.RecordFrames(viewModel.opening.transitionFrames) {
        if (viewModel.opening.inTransition) com.mangamanhwa.app.ui.reader.FrameStats.Context() else null
    }

    /** Lleva la lista al capítulo por el que se va (sin abrirlo), centrado y resaltado un momento. */
    // «Ahora no» en la corrección de capítulos sin marcar (vuelve a salir si aparecen más).
    var endedDismissed by remember { androidx.compose.runtime.mutableIntStateOf(-1) }

    fun locateCurrent() {
        val visible = state.visibleChapters
        // Mientras se recarga la lista no se ven los capítulos (solo la rueda): no hay dónde ir aún.
        if (state.chaptersLoading && !state.downloadedOnly) return
        val located = ChapterOrder.locate(visible, state.progress, state.malLink?.malChaptersRead ?: 0)
        scope.launch {
            located.message?.let { launch { snackbar.showSnackbar(it) } }
            val target = located.chapter ?: return@launch
            val position = visible.indexOfFirst { it.id == target.id }.takeIf { it >= 0 } ?: return@launch
            // Lo que hay antes de los capítulos (ficha, botones...) y el pie después: así no depende de
            // qué tarjetas se muestren arriba.
            val before = listState.layoutInfo.totalItemsCount - visible.size - 1
            if (before < 0) return@launch
            val index = before + position
            listState.scrollToItem(index)
            val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
            if (info != null) {
                val viewport = listState.layoutInfo.viewportEndOffset - listState.layoutInfo.viewportStartOffset
                listState.scrollBy((info.offset - (viewport - info.size) / 2).toFloat())
            }
            highlighted = target.id
            kotlinx.coroutines.delay(HIGHLIGHT_MS)
            if (highlighted == target.id) highlighted = null
        }
    }

    /** Continuar: sin conexión, solo se puede abrir lo descargado (si no, se avisa y se muestran los locales). */
    fun readOrExplain(chapterId: String) {
        val downloaded = state.downloadedChapters.any { it.id == chapterId }
        if (downloaded || com.mangamanhwa.app.data.Network.isOnline(context)) {
            onRead(chapterId)
            return
        }
        val name = state.chapters.firstOrNull { it.id == chapterId }?.displayName ?: "Ese capítulo"
        viewModel.setDownloadedOnly(true)
        scope.launch {
            snackbar.showSnackbar(
                if (state.downloadedChapters.isEmpty()) "$name no está descargado y no hay conexión."
                else "$name no está descargado y no hay conexión. Estos son los capítulos que tienes sin internet.",
            )
        }
    }

    state.autoNotice?.let { notice ->
        androidx.compose.runtime.LaunchedEffect(notice) {
            viewModel.consumeAutoNotice()
            snackbar.showSnackbar(notice)
        }
    }
    state.autoConfirm?.let { confirm ->
        AutoDownloadConfirmDialog(
            confirm,
            onMode = viewModel::setAutoConfirmMode,
            onRecover = viewModel::setAutoConfirmRecover,
            onConfirm = viewModel::confirmAutoDownload,
            onDismiss = viewModel::dismissAutoConfirm,
        )
    }

    Scaffold(
        snackbarHost = { androidx.compose.material3.SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(state.manga?.title.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Atrás")
                    }
                },
                actions = {
                    Box {
                        IconButton(onClick = { downloadMenu = true }, enabled = state.chapters.isNotEmpty()) {
                            Icon(Icons.Outlined.Download, contentDescription = "Descargar varios")
                        }
                        DropdownMenu(expanded = downloadMenu, onDismissRequest = { downloadMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Descargar los 5 siguientes") },
                                onClick = { downloadMenu = false; viewModel.downloadNext(5) },
                            )
                            DropdownMenuItem(
                                text = { Text("Descargar los 10 siguientes") },
                                onClick = { downloadMenu = false; viewModel.downloadNext(10) },
                            )
                            DropdownMenuItem(
                                text = { Text("Descargar los no leídos") },
                                onClick = { downloadMenu = false; viewModel.downloadUnread() },
                            )
                            DropdownMenuItem(
                                text = { Text("Descargar todos (${state.chapters.size})") },
                                onClick = { downloadMenu = false; viewModel.downloadAll() },
                            )
                            if (state.downloads.isNotEmpty()) {
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Borrar las descargas de esta obra", color = MaterialTheme.colorScheme.error) },
                                    onClick = { downloadMenu = false; confirmDeleteAll = true },
                                )
                            }
                        }
                    }
                    IconButton(onClick = { otherDialog = true; viewModel.searchOtherSources() }, enabled = state.manga != null) {
                        Icon(Icons.Outlined.SwapHoriz, contentDescription = "Buscar en otras fuentes")
                    }
                    IconButton(onClick = { viewModel.load(refresh = true) }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Actualizar")
                    }
                },
            )
        },
    ) { padding ->
        val manga = state.manga
        val fichaLook = com.mangamanhwa.app.ui.theme.LocalAppearance.current.ficha
        var showHidden by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
        when {
            manga == null && state.loading -> LoadingBox(Modifier.padding(padding))
            manga == null -> MessageBox(
                state.error ?: "No se pudo cargar.",
                modifier = Modifier.padding(padding),
                actionLabel = "Reintentar",
                onAction = { viewModel.load() },
            )
            else -> LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                item {
                    val manualFormats by viewModel.formats.manual.collectAsStateWithLifecycle()
                    val savedFormats by viewModel.formats.saved.collectAsStateWithLifecycle()
                    val metas by viewModel.extMeta.known.collectAsStateWithLifecycle()
                    val auto = com.mangamanhwa.app.ui.explore.LocalFilters.autoFormat(manga, metas[manga.id])
                    val format = com.mangamanhwa.app.data.FormatStore.resolve(manga.id, auto, manualFormats, savedFormats)
                    val schedule = state.publication?.takeIf { it.inclusion.included }?.let(::publicationSummary) ?: state.scheduleText
                    val credits by viewModel.credits.collectAsStateWithLifecycle()
                    Header(
                        manga, schedule, format, manual = manga.id in manualFormats, onFormat = viewModel::setFormat,
                        cover = state.shownCover, coverManual = state.cover?.manual == true, onCover = viewModel::openCovers,
                        credits = credits,
                        onCoverState = viewModel.opening::cover,
                    )
                }
                if (state.detailsRefreshing || state.detailsError != null) {
                    item {
                        Text(
                            if (state.detailsRefreshing) "Datos guardados en el móvil · actualizando la ficha…"
                            else "No se pudieron actualizar los datos de la obra (se ven los guardados): ${state.detailsError}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.detailsRefreshing) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp).testTag(DETAILS_FRESHNESS_TAG),
                        )
                    }
                }
                item {
                    Actions(
                        status = state.status,
                        continueTarget = state.continueTarget,
                        onStatusClick = { showStatusSheet = true },
                        onRead = ::readOrExplain,
                    )
                }
                // La disponibilidad, arriba (antes estaba al final, debajo de todos los capítulos).
                availabilityText(state)?.let { text ->
                    item {
                        Text(
                            text,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp).testTag("availability"),
                        )
                    }
                }
                if (state.suggestion != null) {
                    item { SuggestionCard(state, onAccept = viewModel::acceptSuggestion, onDismiss = viewModel::dismissSuggestion) }
                }
                fun fichaItem(section: FichaSection, key: String, content: @Composable () -> Unit) =
                    item(key = key) { FichaFold(section, section.name in fichaLook.collapsed, content) }
                // M9: las secciones secundarias en el orden elegido (Ajustes › Apariencia › Fichas); plegadas u ocultas
                // según lo elegido. Ninguna consulta de más: una sección plegada u oculta ni siquiera se compone.
                val ended = state.endedUnmarked()
                fichaLook.sections.forEach { section ->
                    // Como antes de M9: la tarjeta de capítulos terminados sin marcar va justo antes de «Marcadores y notas»
                    // (aunque esa sección esté oculta o movida).
                    if (section == FichaSection.BOOKMARKS && ended.isNotEmpty() && endedDismissed != ended.size) {
                        item { EndedUnmarkedCard(ended.size, onMark = viewModel::markEndedChaptersRead, onLater = { endedDismissed = ended.size }) }
                    }
                    if (section.name in fichaLook.hidden && !showHidden) return@forEach
                    when (section) {
                        FichaSection.RATING -> {
                            fichaItem(FichaSection.RATING, "valoracion") {
                                com.mangamanhwa.app.ui.ratings.RatingRow(
                                    rating = rating,
                                    malScore = state.malLink?.takeIf { state.showMalScore && it.malId > 0 }?.malScore,
                                    onClick = { ratingOpen = true },
                                )
                            }
                        }
                        FichaSection.REVIEW -> {
                            fichaItem(FichaSection.REVIEW, "resena") {
                                com.mangamanhwa.app.ui.reviews.ReviewRow(review = review, onClick = { reviewOpen = true })
                            }
                        }
                        FichaSection.COLLECTIONS -> {
                            if (state.library != null && collections != null) {
                                fichaItem(FichaSection.COLLECTIONS, "colecciones") {
                                    com.mangamanhwa.app.ui.collections.WorkCollectionsRow(manualCollections) { collectionsOpen = true }
                                }
                            }
                        }
                        FichaSection.MAL -> {
                            if (state.malConnected && state.status != null) {
                                fichaItem(FichaSection.MAL, "mal") {
                                    val link = state.malLink
                                    // «Revisar después»: la propuesta se pliega en esta ficha (sigue en el panel de MyAnimeList).
                                    var later by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
                                    if (link != null && link.malId == 0 && link.proposedMalId > 0 && later != link.proposedMalId) {
                                        val shown = link.proposedMalId
                                        MalProposal(
                                            link,
                                            onConfirm = { viewModel.confirmMalProposal(shown) },
                                            onReject = { viewModel.rejectMalProposal(shown) },
                                            onChoose = { malDialog = true; viewModel.malOpen() },
                                            onLater = { later = shown },
                                            error = state.malError.takeIf { !malDialog },
                                        )
                                    } else {
                                        MalRow(link, showScore = state.showMalScore) {
                                            // M4.4 §5: vinculada → «Gestionar vinculación»; sin vincular → la búsqueda.
                                            if ((link?.malId ?: 0) > 0) {
                                                malManage = true
                                                viewModel.malManageOpen()
                                            } else {
                                                malDialog = true
                                                viewModel.malOpen()
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        FichaSection.DESCRIPTION -> {
                            fichaItem(FichaSection.DESCRIPTION, "descripcion") { Description(manga) }
                        }
                        FichaSection.PUBLICATION -> {
                            state.publication?.let { work ->
                                fichaItem(FichaSection.PUBLICATION, "publicacion") {
                                    val context = androidx.compose.ui.platform.LocalContext.current
                                    PublicationSection(
                                        work,
                                        onSetStatus = viewModel::setPublicationStatus,
                                        onSetSchedule = viewModel::setPublicationSchedule,
                                        onDiagnose = { viewModel.diagnosePublication(com.mangamanhwa.app.data.update.PublicationNotifier.permitted(context)) },
                                        catalogs = state.catalogs,
                                        dateSources = state.dateSources,
                                        pendingDateSources = state.pendingDateSources,
                                        dateSearch = state.dateSearch?.takeIf { it.workId == work.workId },
                                        scheduleReview = state.scheduleReview,
                                        onReviewSchedule = viewModel::reviewSchedule,
                                        onSearchOther = { otherDialog = true; viewModel.searchOtherSources() },
                                        tracking = state.trackingRow,
                                        onSetReturnDate = viewModel::setReturnDate,
                                        onSetNotices = viewModel::setWorkNotices,
                                    )
                                }
                            }
                        }
                        FichaSection.STATS -> {
                            if (state.identity != null) {
                                fichaItem(FichaSection.STATS, "estadisticas") {
                                    // Capítulos de esta fuente sin leer (cada número una vez); null mientras llega la lista. Solo se
                                    // cuenta con la sección desplegada: abrir la ficha no recorre la lista.
                                    WorkStatsSection(
                                        pending = {
                                            state.takeIf { !it.chaptersLoading && it.chapters.isNotEmpty() }?.let { st ->
                                                val all = st.chapters.mapTo(HashSet()) { it.numberValue ?: it.id }
                                                val done = st.chapters.filter { st.progress[it.id]?.completed == true }.mapTo(HashSet()) { it.numberValue ?: it.id }
                                                (all - done).size
                                            }
                                        },
                                        load = viewModel::workStats,
                                    )
                                }
                            }
                        }
                        FichaSection.TECHNICAL -> {
                            state.identity?.let { identity ->
                                fichaItem(FichaSection.TECHNICAL, "tecnica") { TechnicalInfo(identity, state.diagnosing, onDiagnose = viewModel::diagnose, onOpening = { openingReport = FichaOpening.report() }) }
                            }
                        }
                        FichaSection.BOOKMARKS -> {
                            if (bookmarks.isNotEmpty() || chapterNotes.isNotEmpty()) {
                                fichaItem(FichaSection.BOOKMARKS, "marcadores") {
                                    androidx.compose.material3.OutlinedButton(
                                        onClick = { bookmarksOpen = true },
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).testTag("abrir-marcadores"),
                                    ) {
                                        Text(
                                            listOfNotNull(
                                                bookmarks.size.takeIf { it > 0 }?.let { if (it == 1) "1 marcador" else "$it marcadores" },
                                                chapterNotes.size.takeIf { it > 0 }?.let { if (it == 1) "1 nota" else "$it notas" },
                                            ).joinToString(" · ", prefix = "Marcadores y notas: "),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (fichaLook.hidden.isNotEmpty()) {
                    item(key = "ocultas") {
                        TextButton(onClick = { showHidden = !showHidden }, modifier = Modifier.padding(horizontal = 8.dp).testTag("ficha-hidden-toggle")) {
                            Text(if (showHidden) "Volver a ocultar secciones" else "Ver secciones ocultas (${fichaLook.hidden.size})")
                        }
                    }
                }
                item {
                    ChaptersHeader(
                        state = state,
                        onToggleOrder = viewModel::toggleOrder,
                        onLocate = ::locateCurrent,
                        onDownloadedOnly = viewModel::setDownloadedOnly,
                        onAutoDownload = viewModel::toggleAutoDownload,
                    )
                }
                when {
                    // Lo descargado se ve aunque no haya internet o la fuente falle.
                    state.downloadedOnly && state.visibleChapters.isEmpty() -> item {
                        Text(
                            "No hay capítulos descargados de esta obra.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                    state.downloadedOnly -> chapterItems(state, viewModel, highlighted, ::readOrExplain)
                    state.chaptersLoading -> item {
                        // Durante la subida, solo el hueco (sin rueda): la lista guardada suele llegar al terminar.
                        Box(Modifier.fillMaxWidth().padding(24.dp).heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                            if (settled) CircularProgressIndicator()
                        }
                    }
                    state.chaptersError != null -> item {
                        Column(Modifier.padding(16.dp)) {
                            Text(state.chaptersError!!, color = MaterialTheme.colorScheme.error)
                            TextButton(onClick = { viewModel.load() }) { Text("Reintentar") }
                        }
                    }
                    state.chapters.isEmpty() -> item {
                        Column(Modifier.padding(16.dp)) {
                            Text(
                                if (!hasReadingSource(manga.id)) {
                                    "Esta obra viene de tu lista de MyAnimeList y aún no tiene dónde leerse. " +
                                        "Búscala en tus extensiones y en MangaDex: al elegir una, se pasa con su estado " +
                                        "y tus capítulos leídos."
                                } else if (ExtIds.isExt(manga.id)) {
                                    "Esta fuente no tiene capítulos de esta obra."
                                } else {
                                    "MangaDex no tiene capítulos en español que se puedan leer aquí " +
                                        "(puede que se retiraran por estar licenciados)."
                                },
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(8.dp))
                            FilledTonalButton(onClick = { otherDialog = true; viewModel.searchOtherSources() }) {
                                Icon(Icons.Outlined.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (!hasReadingSource(manga.id)) "Buscar dónde leerla" else "Buscar en mis extensiones")
                            }
                        }
                    }
                    else -> chapterItems(state, viewModel, highlighted, ::readOrExplain)
                }
                item {
                    Text(
                        if (!hasReadingSource(manga.id)) {
                            "Sin fuente · importada de tu lista de MyAnimeList"
                        } else if (ExtIds.isExt(manga.id)) {
                            "Fuente: ${manga.sourceName ?: "extensión"} (extensión instalada)"
                        } else {
                            "Fuente: MangaDex · Traducciones de sus grupos de scanlation"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
                    )
                    // Todas las fuentes vinculadas, con lo que tiene cada una, para cambiar sin volver a buscar.
                    val linked = state.identity?.refs.orEmpty().count { hasReadingSource(it.ref) }
                    if (linked > 0) {
                        TextButton(onClick = viewModel::openComparator, modifier = Modifier.padding(horizontal = 8.dp)) {
                            Text(if (linked == 1) "Comparar con otras fuentes" else "Fuentes de esta obra ($linked): comparar y cambiar")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }

    state.diagnosis?.let { DiagnosisDialog(it, onDismiss = viewModel::closeDiagnosis) }
    openingReport?.let { DiagnosisDialog(it, onDismiss = { openingReport = null }, title = "Medición de apertura") }
    state.pubDiagnosis?.let { DiagnosisDialog(it, onDismiss = viewModel::closePubDiagnosis, title = "Diagnóstico de publicaciones") }

    if (otherDialog) {
        OtherSourcesDialog(
            initialQuery = state.manga?.title.orEmpty(),
            inLibrary = state.status != null,
            results = state.otherSources.orEmpty(),
            searching = state.otherSearching,
            progress = state.otherProgress,
            failed = state.otherFailed,
            onSearch = viewModel::searchOtherSources,
            onPick = { otherDialog = false; viewModel.switchSource(it) },
            onDismiss = { otherDialog = false; viewModel.dismissOtherSources() },
            coverage = state.coverage,
            next = state.nextChapter,
            activeRef = state.activeRef,
            activeName = state.identity?.refs?.firstOrNull { it.active }?.label ?: state.manga?.sourceName ?: "MangaDex",
            onCheck = viewModel::checkCoverage,
            facts = state.candidateFacts,
            workTitle = state.manga?.title.orEmpty(),
            workFormat = state.manga?.let { m ->
                val metas by viewModel.extMeta.known.collectAsStateWithLifecycle()
                val manual by viewModel.formats.manual.collectAsStateWithLifecycle()
                val saved by viewModel.formats.saved.collectAsStateWithLifecycle()
                com.mangamanhwa.app.data.FormatStore.resolve(m.id, com.mangamanhwa.app.ui.explore.LocalFilters.autoFormat(m, metas[m.id]), manual, saved)
            },
            workMalId = state.identity?.malId ?: state.malLink?.malId,
        )
    }

    if (state.comparing) {
        val metas by viewModel.extMeta.known.collectAsStateWithLifecycle()
        val manual by viewModel.formats.manual.collectAsStateWithLifecycle()
        val saved by viewModel.formats.saved.collectAsStateWithLifecycle()
        val workFormat = state.manga?.let { m ->
            com.mangamanhwa.app.data.FormatStore.resolve(m.id, com.mangamanhwa.app.ui.explore.LocalFilters.autoFormat(m, metas[m.id]), manual, saved)
        }
        ComparatorDialog(
            refs = state.identity?.refs.orEmpty().filter { hasReadingSource(it.ref) },
            coverage = state.coverage,
            next = state.nextChapter,
            onCheck = viewModel::checkLinked,
            onUse = viewModel::useLinked,
            onRefresh = viewModel::refreshComparator,
            onSearchOthers = { viewModel.closeComparator(); otherDialog = true; viewModel.searchOtherSources() },
            onDismiss = viewModel::closeComparator,
            facts = state.candidateFacts,
            workTitle = state.manga?.title.orEmpty(),
            workFormat = workFormat,
            workMalId = state.identity?.malId ?: state.malLink?.malId,
            notice = state.comparatorNotice,
            onDetach = viewModel::detachLinked,
            onVerdict = viewModel::setVerdict,
        )
    }

    if (malDialog) {
        MalLinkDialog(
            initialQuery = state.malChips.firstOrNull()?.title ?: state.manga?.title.orEmpty(),
            chips = state.malChips,
            results = state.malResults,
            searching = state.malSearching,
            error = state.malError,
            onSearch = viewModel::malSearch,
            onPick = { entry, alias ->
                val currentId = state.malLink?.malId?.takeIf { it > 0 } ?: state.identity?.malId
                if (!pickNeedsConfirmation(currentId, entry.id)) {
                    malDialog = false
                    viewModel.malLink(entry, alias)
                } else {
                    // M5.1 §4.2: vincular por primera vez o cambiar una vinculación: siempre con confirmación.
                    val name = currentId?.let { id -> state.malLink?.takeIf { it.malId == id }?.malTitle?.ifBlank { null } ?: "nº $id" }
                    relink = Triple(name, entry, alias)
                }
            },
            onDismiss = { malDialog = false; viewModel.malDismiss() },
            onResearch = viewModel::malResearch.takeIf { (state.malLink?.malId ?: 0) <= 0 && state.identity?.malId == null && state.library != null },
            notice = state.malNotice,
            onDiagnosis = viewModel::malDiagnosis.takeIf { state.library != null },
            conflict = state.malConflict,
            onOpenOther = state.malConflict?.otherRef?.let { ref -> { malDialog = false; viewModel.malDismiss(); onReplace(ref) } },
            onMoveHere = viewModel::malMoveLink.takeIf { state.malConflict != null && state.malConnected },
        )
    }
    val managed = state.malLink
    if (malManage && managed != null && (managed.malId > 0 || state.malNotMine != null)) {
        MalManageDialog(
            link = managed,
            meta = state.identity?.malMeta?.takeIf { it.malId == managed.malId },
            reason = state.malReason,
            notMine = state.malNotMine,
            removed = state.malRemoved,
            error = state.malError,
            onChange = { malManage = false; malDialog = true; viewModel.malOpen() },
            onNotMine = viewModel::malNotMine,
            onRemoveFromList = viewModel::malRemoveRetired,
            onSearchAgain = { malManage = false; viewModel.malManageClose(); malDialog = true; viewModel.malOpen() },
            onDismiss = { malManage = false; viewModel.malManageClose() },
        )
    }
    // M4.2 §1.7: al abrir el diálogo, si la identificación encontró un número que ya es de otra obra.
    LaunchedEffect(malDialog) { if (malDialog) viewModel.loadMalConflict() else viewModel.malReleaseHold() }
    state.malDiagnosis?.let { text -> DiagnosisDialog(text, onDismiss = viewModel::closeMalDiagnosis, title = "Diagnóstico de MyAnimeList") }
    relink?.let { (current, entry, alias) ->
        MalRelinkDialog(
            current = current,
            next = entry,
            onConfirm = { relink = null; malDialog = false; viewModel.malLink(entry, alias) },
            onDismiss = { relink = null },
        )
    }

    if (confirmDeleteAll) {
        val rows = state.downloads.values
        val done = rows.filter { it.downloadState == com.mangamanhwa.app.data.download.DownloadState.DONE }
        com.mangamanhwa.app.ui.downloads.DeleteWorkDownloadsDialog(
            title = state.manga?.title ?: "esta obra",
            downloaded = done.size,
            queued = rows.size - done.size,
            bytes = done.sumOf { it.bytes },
            autoOn = state.autoDownload,
            onConfirm = { disable -> confirmDeleteAll = false; viewModel.deleteAllDownloads(disable) },
            onDismiss = { confirmDeleteAll = false },
        )
    }

    val libraryEntry = state.library
    if (collectionsOpen && collections != null && libraryEntry != null) {
        com.mangamanhwa.app.ui.collections.WorkCollectionsSheet(
            model = collections(),
            workId = libraryEntry.mangaId,
            title = libraryEntry.title,
            onDismiss = { collectionsOpen = false },
        )
    }
    if (state.coverCandidates != null) {
        CoverChooser(
            title = state.manga?.title.orEmpty(),
            candidates = state.coverCandidates.orEmpty(),
            searching = state.coverSearching,
            notice = state.coverNotice,
            current = state.shownCover,
            manual = state.cover?.manual == true,
            onChoose = viewModel::chooseCover,
            onAutomatic = viewModel::automaticCover,
            onDismiss = viewModel::closeCovers,
            onRetry = { viewModel.openCovers(wider = true) },
        )
    }
    if (showStatusSheet) {
        ModalBottomSheet(onDismissRequest = { showStatusSheet = false }) {
            Text(
                "Guardar en la biblioteca",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            ReadingStatus.entries.forEach { status ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            viewModel.setStatus(status)
                            showStatusSheet = false
                        }
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                ) {
                    Text(status.label, modifier = Modifier.weight(1f))
                    if (state.status == status) {
                        Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            if (state.status != null) {
                HorizontalDivider()
                TextButton(
                    onClick = {
                        viewModel.openRemoval()
                        showStatusSheet = false
                    },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp).testTag("status-remove"),
                ) { Text("Quitar…", color = MaterialTheme.colorScheme.error) }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Header(
    manga: Manga,
    scheduleText: String?,
    format: com.mangamanhwa.app.data.WorkFormat,
    manual: Boolean,
    onFormat: (com.mangamanhwa.app.data.WorkFormat?) -> Unit,
    cover: String? = manga.coverUrl,
    coverManual: Boolean = false,
    onCover: () -> Unit = {},
    credits: List<com.mangamanhwa.app.data.people.Credit> = manga.people,
    /** M5.1 §5.7: de dónde salió la portada (para «Medición de apertura»). */
    onCoverState: (String) -> Unit = {},
) {
    Row(Modifier.padding(16.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .width(120.dp)
                    .height(172.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clickable(onClickLabel = "Cambiar la portada", onClick = onCover)
                    .testTag(COVER_TAG),
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.MenuBook,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.size(40.dp),
                )
                if (cover != null) {
                    AsyncImage(
                        model = cover,
                        contentDescription = manga.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                        onSuccess = { onCoverState(coverSource(it.result.dataSource)) },
                        onError = { onCoverState("no se pudo cargar") },
                    )
                }
            }
            if (coverManual) {
                Text(
                    "Portada elegida por ti",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp).width(120.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
        Spacer(Modifier.width(16.dp))
        Column {
            Text(manga.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                listOfNotNull(statusLabel(manga.status), manga.year?.toString(), manga.sourceName).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
            )
            FormatChip(format, manual, onFormat)
            // M4.1 §10: los créditos, después de título, estado y formato (dato secundario).
            if (credits.isNotEmpty()) {
                CreditsBlock(credits)
            }
            if (scheduleText != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "📅 $scheduleText",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun Actions(
    status: ReadingStatus?,
    continueTarget: ContinueTarget?,
    onStatusClick: () -> Unit,
    onRead: (String) -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(horizontal = 16.dp),
    ) {
        FilledTonalButton(onClick = onStatusClick, modifier = Modifier.testTag("status-button")) {
            Icon(
                if (status != null) Icons.Default.BookmarkAdded else Icons.Default.BookmarkAdd,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(status?.label ?: "Añadir")
        }
        if (continueTarget != null) {
            Button(onClick = { onRead(continueTarget.chapter.id) }, modifier = Modifier.weight(1f)) {
                Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(continueTarget.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun Description(manga: Manga) {
    var expanded by remember { mutableStateOf(false) }
    var allGenres by remember { mutableStateOf(false) }
    Column(Modifier.padding(16.dp)) {
        if (manga.genres.isNotEmpty()) {
            // Algunas fuentes ponen decenas de géneros: se muestran unos pocos y el resto al desplegar.
            val genres = manga.genres.distinct()
            val shown = if (allGenres || genres.size <= GENRES_COLLAPSED) genres else genres.take(GENRES_COLLAPSED)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.animateContentSize(),
            ) {
                shown.forEach { genre -> AssistChip(onClick = {}, label = { Text(genre) }) }
                if (genres.size > GENRES_COLLAPSED) {
                    AssistChip(
                        onClick = { allGenres = !allGenres },
                        label = { Text(if (allGenres) "Ver menos" else "+${genres.size - GENRES_COLLAPSED} más") },
                        colors = AssistChipDefaults.assistChipColors(labelColor = MaterialTheme.colorScheme.primary),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        if (manga.description.isNotBlank()) {
            Text(
                text = manga.description,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = if (expanded) Int.MAX_VALUE else 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .animateContentSize()
                    .clickable { expanded = !expanded },
            )
            if (!expanded) {
                Text(
                    "Ver más",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .clickable { expanded = true },
                )
            }
        }
    }
}

/** M5.1 §4.2: elegir a mano solo vincula sin preguntar si es la que ya está vinculada; si no, siempre con confirmación. */
internal fun pickNeedsConfirmation(currentMalId: Int?, pickedMalId: Int): Boolean = currentMalId != pickedMalId

private fun coverSource(source: coil3.decode.DataSource): String = when (source) {
    coil3.decode.DataSource.MEMORY_CACHE, coil3.decode.DataSource.MEMORY -> "memoria"
    coil3.decode.DataSource.DISK -> "disco"
    coil3.decode.DataSource.NETWORK -> "red"
}

/** Los capítulos que se ven (todos o solo los descargados), en el orden elegido. */
private fun androidx.compose.foundation.lazy.LazyListScope.chapterItems(
    state: DetailState,
    viewModel: DetailViewModel,
    highlighted: String?,
    onRead: (String) -> Unit,
) {
    items(state.visibleChapters, key = { it.id }) { chapter ->
        androidx.compose.runtime.SideEffect { viewModel.opening.chaptersShown() }
        ChapterRow(
            chapter = chapter,
            progress = state.progress[chapter.id],
            download = state.downloads[chapter.id],
            highlighted = chapter.id == highlighted,
            onDownload = { viewModel.download(listOf(chapter)) },
            onDeleteDownload = { viewModel.deleteDownload(chapter) },
            onRetryDownload = { viewModel.retryDownload(chapter) },
            onClick = { onRead(chapter.id) },
            onToggleRead = { viewModel.toggleRead(chapter) },
            onMarkPrevious = { viewModel.markPreviousRead(chapter) },
        )
    }
}

/**
 * Cabecera de la lista: cuántos capítulos hay, el botón de orden (1→último / último→1), el de
 * localizar el capítulo actual y, si hay descargas, el filtro "Solo descargados".
 */
@Composable
internal fun ChaptersHeader(
    state: DetailState,
    onToggleOrder: () -> Unit,
    onLocate: () -> Unit,
    onDownloadedOnly: (Boolean) -> Unit,
    onAutoDownload: () -> Unit = {},
) {
    Column(Modifier.padding(start = 16.dp, end = 4.dp, top = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = when {
                    state.downloadedOnly -> "${state.downloadedChapters.size} capítulos descargados"
                    state.chaptersLoading || (state.chapters.isEmpty() && state.chaptersRefreshing) -> "Capítulos"
                    state.downloadedCount > 0 -> "${state.chapters.size} capítulos · ${state.downloadedCount} descargados"
                    else -> "${state.chapters.size} capítulos en español"
                },
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            val enabled = state.visibleChapters.isNotEmpty()
            IconButton(onClick = onToggleOrder, enabled = enabled, modifier = Modifier.testTag(SORT_TAG)) {
                Icon(
                    if (state.ascending) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward,
                    contentDescription = if (state.ascending) "Orden: del 1 al último. Cambiar" else "Orden: del último al 1. Cambiar",
                )
            }
            IconButton(onClick = onLocate, enabled = enabled, modifier = Modifier.testTag(LOCATE_TAG)) {
                Icon(Icons.Default.MyLocation, contentDescription = "Ir al capítulo actual")
            }
            AutoDownloadButton(on = state.autoDownload, enabled = state.manga != null, onClick = onAutoDownload)
        }
        freshnessText(state)?.let { (text, failed) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(end = 12.dp, bottom = 4.dp).testTag(CHAPTERS_FRESHNESS_TAG),
            ) {
                if (state.chaptersRefreshing) {
                    CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.5.dp)
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (state.downloadedCount > 0 || state.downloadedOnly) {
            androidx.compose.material3.FilterChip(
                selected = state.downloadedOnly,
                onClick = { onDownloadedOnly(!state.downloadedOnly) },
                label = { Text("Solo descargados (${state.downloadedCount})") },
                leadingIcon = if (state.downloadedOnly) {
                    { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                } else {
                    null
                },
            )
        }
    }
}

internal const val CHAPTERS_FRESHNESS_TAG = "chapters-freshness"
internal const val DETAILS_FRESHNESS_TAG = "details-freshness"

/**
 * De cuándo es la lista de capítulos que se ve, si no es la que acaba de dar la fuente (y si falló al
 * pedirla): la guardada en el móvil nunca se presenta como recién comprobada. El booleano: es un fallo.
 */
internal fun freshnessText(state: DetailState): Pair<String, Boolean>? {
    if (state.downloadedOnly) return null
    val saved = state.chaptersSavedAt?.let { "Lista guardada " + savedWhen(it) }
    return when {
        state.chaptersRefreshing -> (saved?.let { "$it · comprobando novedades…" } ?: "Comprobando novedades…") to false
        state.chaptersRefreshError != null ->
            ((saved ?: "Lista anterior") + " · no se pudo comprobar si hay capítulos nuevos: " + state.chaptersRefreshError) to true
        saved != null -> saved to false
        else -> null
    }
}

/** «hoy a las 18:05», «ayer a las 9:30» o «el 3/12 a las 22:10». */
internal fun savedWhen(millis: Long, now: Long = System.currentTimeMillis()): String {
    val zone = java.time.ZoneId.systemDefault()
    val at = java.time.Instant.ofEpochMilli(millis).atZone(zone)
    val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val time = "%d:%02d".format(at.hour, at.minute)
    return when (at.toLocalDate()) {
        today -> "hoy a las $time"
        today.minusDays(1) -> "ayer a las $time"
        else -> "el ${at.dayOfMonth}/${at.monthValue}" + (if (at.year != today.year) "/${at.year}" else "") + " a las $time"
    }
}

/**
 * Descarga automática de la obra: un icono propio (no el de descargar un capítulo), relleno y en el
 * color principal cuando está activada, de contorno y apagado cuando no; la descripción dice el estado.
 */
@Composable
internal fun AutoDownloadButton(on: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = if (on) {
        androidx.compose.material3.IconButtonDefaults.filledTonalIconButtonColors()
    } else {
        androidx.compose.material3.IconButtonDefaults.iconButtonColors()
    }
    androidx.compose.material3.FilledTonalIconButton(
        onClick = onClick,
        enabled = enabled,
        colors = colors,
        modifier = Modifier.testTag(AUTO_DOWNLOAD_TAG),
    ) {
        Icon(
            if (on) Icons.Filled.DownloadForOffline else Icons.Outlined.DownloadForOffline,
            contentDescription = if (on) "Descarga automática activada. Desactivar" else "Descarga automática desactivada. Activar",
            tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Antes de activar la descarga automática: la modalidad, la conexión y cuánto se pondría en cola. */
@Composable
internal fun AutoDownloadConfirmDialog(
    confirm: AutoConfirm,
    onMode: (com.mangamanhwa.app.data.download.AutoDownloadMode) -> Unit = {},
    onRecover: (Boolean) -> Unit = {},
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val small = MaterialTheme.typography.bodySmall
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Descarga automática") },
        text = {
            Column(
                Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()).testTag(AUTO_CONFIRM_TAG),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Modalidad de esta obra (la general de Ajustes no cambia).
                Text("Modalidad para esta obra", style = MaterialTheme.typography.labelLarge)
                com.mangamanhwa.app.data.download.AutoDownloadMode.entries.forEach { m ->
                    Row(
                        Modifier.fillMaxWidth()
                            .selectable(selected = confirm.mode == m, role = androidx.compose.ui.semantics.Role.RadioButton) { onMode(m) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.RadioButton(selected = confirm.mode == m, onClick = null)
                        Column(Modifier.padding(start = 8.dp)) {
                            Text(m.label + if (m == confirm.generalMode) " (la general)" else "")
                            Text(m.description, style = small, color = muted)
                        }
                    }
                }
                Text(
                    if (confirm.mode == confirm.generalMode) "Sigue la modalidad general de Ajustes."
                    else "Solo para esta obra: la modalidad general («${confirm.generalMode.label}») y las demás obras no cambian.",
                    style = small, color = muted,
                )
                if (confirm.excludedCount > 0) {
                    Row(
                        Modifier.fillMaxWidth().toggleable(confirm.recover, role = androidx.compose.ui.semantics.Role.Checkbox, onValueChange = onRecover).testTag(AUTO_RECOVER_TAG),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.Checkbox(checked = confirm.recover, onCheckedChange = null)
                        Text("Permitir volver a descargar capítulos eliminados", Modifier.padding(start = 8.dp))
                    }
                    Text(
                        if (confirm.recover) {
                            "Borraste ${chaptersText(confirm.excludedCount)} de esta obra: se podrán volver a descargar según la modalidad." +
                                recoverRestText(confirm.excludedCount, confirm.preview?.recovered, confirm.mode)
                        } else {
                            "Borraste ${chaptersText(confirm.excludedCount)} de esta obra: no se volverán a bajar solos."
                        },
                        style = small, color = muted,
                    )
                }
                HorizontalDivider()
                val p = confirm.preview
                if (p == null) {
                    Text("Los capítulos que toquen se pondrán en cola en cuanto se cargue la lista.")
                } else {
                    AutoPreviewLines(p, confirm.mode)
                }
                Text(
                    if (confirm.wifiOnly) "Solo con Wi-Fi: sin Wi-Fi se pausa y sigue al volver."
                    else "También con datos móviles (puedes cambiarlo en Ajustes).",
                    style = small, color = muted,
                )
                if (!confirm.inLibrary) {
                    Text(
                        "No está en tu biblioteca: no recibirás avisos de esta obra, pero sus capítulos nuevos se descargarán en la revisión periódica o al abrir esta ficha.",
                        style = small, color = muted,
                    )
                }
                Text(
                    "La modalidad general y la conexión se cambian en Ajustes › Descargas automáticas.",
                    style = small, color = muted,
                )
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Activar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

/** De dónde sale el número: cada capítulo cuenta en un solo apartado. */
@Composable
internal fun AutoPreviewLines(p: com.mangamanhwa.app.data.download.AutoDownloadPreview, mode: com.mangamanhwa.app.data.download.AutoDownloadMode) {
    val small = MaterialTheme.typography.bodySmall
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Text("Capítulos de la historia en la fuente: ${p.story}", style = small)
    if (p.downloaded > 0) Text("· Ya descargados: ${p.downloaded}", style = small, color = muted)
    if (p.queued > 0) Text("· Ya en la cola: ${p.queued}", style = small, color = muted)
    if (p.paused > 0) Text("· En pausa: ${p.paused}", style = small, color = muted)
    if (p.failed > 0) {
        Text(
            "· Con error: ${p.failed}" + if (p.retrying > 0) " (${p.retrying} esperando su próximo reintento automático)" else "",
            style = small, color = muted,
        )
    }
    if (p.read > 0) Text("· Ya leídos (no se descargan con «Capítulos pendientes»): ${p.read}", style = small, color = muted)
    if (p.deleted > 0) Text("· Borrados por ti (no se vuelven a bajar): ${p.deleted}", style = small, color = muted)
    if (p.incompatible > 0) Text("Además, ${p.incompatible} avisos, anuncios o capítulos de novela que nunca se descargan solos.", style = small, color = muted)
    if (mode == com.mangamanhwa.app.data.download.AutoDownloadMode.WHOLE) {
        Text("Con «Obra completa» también se descargan los ya leídos.", style = small, color = muted)
    }
    Text(
        when (p.count) {
            0 -> "Ahora no hay capítulos que descargar; se descargarán los que se publiquen."
            1 -> "Se pondrá en cola 1 capítulo ahora, y después los que se publiquen."
            else -> "Se pondrán en cola ${p.count} capítulos ahora, y después los que se publiquen."
        } + if (p.recovered > 0) " (${p.recovered} de ellos los habías borrado)." else "",
        fontWeight = if (p.count >= LARGE_AUTO_DOWNLOAD) androidx.compose.ui.text.font.FontWeight.Bold else null,
    )
}

/**
 * Recuperando lo borrado, los borrados que aun así no se ponen en cola (ya leídos con «Capítulos
 * pendientes», ya descargados o en cola, o que ya no están en la fuente), para que las cuentas cuadren.
 */
internal fun recoverRestText(excluded: Int, recovered: Int?, mode: com.mangamanhwa.app.data.download.AutoDownloadMode): String {
    val rest = excluded - (recovered ?: return "")
    if (rest <= 0) return ""
    val why = if (mode == com.mangamanhwa.app.data.download.AutoDownloadMode.PENDING) "ya leídos, ya descargados o en cola, o que ya no están en la fuente"
    else "ya descargados o en cola, o que ya no están en la fuente"
    return " " + (if (rest == 1) "1 de ellos no se pone en cola ($why)." else "$rest de ellos no se ponen en cola ($why).")
}

private fun chaptersText(n: Int) = if (n == 1) "1 capítulo" else "$n capítulos"

/** A partir de cuántos capítulos se resalta que es una descarga grande. */
internal const val LARGE_AUTO_DOWNLOAD = 20
internal const val AUTO_DOWNLOAD_TAG = "chapters-auto-download"
internal const val AUTO_CONFIRM_TAG = "auto-confirm"
internal const val AUTO_RECOVER_TAG = "auto-recover"
internal const val SORT_TAG = "chapters-sort"
internal const val LOCATE_TAG = "chapters-locate"
internal const val ENDED_UNMARKED_TAG = "ended-unmarked"

/**
 * Corrección voluntaria: [count] capítulos se leyeron hasta su última página pero no constan como
 * leídos. Solo se marcan esos, y solo si el usuario lo pide.
 */
@Composable
internal fun EndedUnmarkedCard(count: Int, onMark: () -> Unit, onLater: () -> Unit) {
    androidx.compose.material3.OutlinedCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).testTag(ENDED_UNMARKED_TAG)) {
        Column(Modifier.padding(12.dp)) {
            Text(
                if (count == 1) "Llegaste a la última página de 1 capítulo que no consta como leído."
                else "Llegaste a la última página de $count capítulos que no constan como leídos.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                "Solo se marcarán esos capítulos (ninguno más).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                androidx.compose.material3.TextButton(onClick = onLater) { Text("Ahora no") }
                androidx.compose.material3.TextButton(onClick = onMark) { Text("Marcarlos como leídos") }
            }
        }
    }
}
private const val HIGHLIGHT_MS = 2_500L

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChapterRow(
    chapter: Chapter,
    progress: ChapterProgressEntity?,
    download: DownloadEntity?,
    highlighted: Boolean = false,
    onDownload: () -> Unit,
    onDeleteDownload: () -> Unit,
    onRetryDownload: () -> Unit,
    onClick: () -> Unit,
    onToggleRead: () -> Unit,
    onMarkPrevious: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    var classify by remember { mutableStateOf(false) }
    val read = progress?.completed == true
    // Resaltado un momento al localizarlo (se desvanece solo).
    val highlight by androidx.compose.animation.animateColorAsState(
        if (highlighted) MaterialTheme.colorScheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent,
        label = "resaltado",
    )
    Box {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(highlight)
                .combinedClickable(onClick = onClick, onLongClick = { menu = true })
                .padding(start = 16.dp, end = 4.dp),
        ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 10.dp)
                .alpha(if (read) 0.45f else 1f),
        ) {
            Text(
                chapter.displayName,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // Qué es la entrada si no es un capítulo normal (los avisos se pueden abrir, pero no cuentan).
            val overrides by com.mangamanhwa.app.data.works.ChapterKindOverrides.map.collectAsStateWithLifecycle()
            val kind = remember(chapter, overrides[chapter.id]) { com.mangamanhwa.app.data.works.ChapterClassifier.classifyOne(chapter) }
            val details = buildList {
                when {
                    kind.kind.excluded -> add("${kind.kind.label} (no cuenta)")
                    kind.kind.extra || kind.kind == com.mangamanhwa.app.data.works.ChapterKind.SPLIT -> add(kind.kind.label)
                    !kind.sure -> add("${kind.kind.label} (dudoso)")
                }
                add(chapter.languageLabel)
                formatDate(chapter.publishedAt)?.let(::add)
                if (chapter.groups.isNotEmpty()) add(chapter.groups.joinToString(", "))
                if (progress != null && !progress.completed) add("Pág. ${progress.lastPage + 1}/${progress.totalPages}")
            }
            Text(
                details.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = if (progress != null && !read) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
            DownloadButton(download, onDownload, onDeleteDownload, onRetryDownload)
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text(if (read) "Marcar como no leído" else "Marcar como leído") },
                onClick = { menu = false; onToggleRead() },
            )
            DropdownMenuItem(
                text = { Text("Marcar anteriores como leídos") },
                onClick = { menu = false; onMarkPrevious() },
            )
            DropdownMenuItem(
                text = { Text("Corregir clasificación…") },
                onClick = { menu = false; classify = true },
            )
        }
        if (classify) ChapterKindDialog(chapter, onDismiss = { classify = false })
    }
}

internal fun chapterKindTag(kind: com.mangamanhwa.app.data.works.ChapterKind?) = "chapter-kind:${kind?.name ?: "AUTO"}"

/**
 * Corregir a mano qué es una entrada (auditoría v1.0.62 §7): «esto es un aviso», «esto sí es un
 * capítulo»… Manda sobre las reglas en esta y las próximas comprobaciones; «Automática» la devuelve
 * a las reglas. No borra ni cambia lo leído.
 */
@Composable
internal fun ChapterKindDialog(chapter: Chapter, onDismiss: () -> Unit) {
    val overrides by com.mangamanhwa.app.data.works.ChapterKindOverrides.map.collectAsStateWithLifecycle()
    val current = overrides[chapter.id]
    val auto = remember(chapter) { com.mangamanhwa.app.data.works.ChapterClassifier.byRules(chapter) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("¿Qué es «${chapter.displayName}»?") },
        text = {
            Column {
                Text(
                    "Según las reglas: ${auto.kind.label} (${auto.reason.replaceFirstChar { it.lowercase() }}). Tu corrección cuenta al " +
                        "comparar fuentes y en los capítulos nuevos; las fuentes ya comprobadas se actualizan al volver a comprobarlas.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val options = listOf<com.mangamanhwa.app.data.works.ChapterKind?>(null) + com.mangamanhwa.app.data.works.ChapterKindOverrides.CHOICES
                options.forEach { option ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(chapterKindTag(option))
                            .clickable { com.mangamanhwa.app.data.works.ChapterKindOverrides.set(chapter.id, option); onDismiss() },
                    ) {
                        androidx.compose.material3.RadioButton(selected = current == option, onClick = null, modifier = Modifier.padding(8.dp))
                        Text(
                            when (option) {
                                null -> "Automática (${auto.kind.label.lowercase()})"
                                com.mangamanhwa.app.data.works.ChapterKind.NARRATIVE -> "Capítulo de la historia"
                                com.mangamanhwa.app.data.works.ChapterKind.NOTICE -> "Aviso o anuncio (no cuenta)"
                                com.mangamanhwa.app.data.works.ChapterKind.TEXT -> "Capítulo de novela, texto (no cuenta)"
                                else -> option.label
                            },
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}

/** Botón de descarga de un capítulo: descargar, en cola, progreso, descargado o reintentar. */
@Composable
private fun DownloadButton(
    download: DownloadEntity?,
    onDownload: () -> Unit,
    onDelete: () -> Unit,
    onRetry: () -> Unit,
) {
    var confirm by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf(false) }
    val state = download?.downloadState
    IconButton(
        onClick = {
            when (state) {
                null -> onDownload()
                // M2 §4: primero el motivo (qué páginas, qué dijo la fuente), con Reintentar.
                DownloadState.FAILED -> failure = true
                DownloadState.DONE -> confirm = true
                // En cola o descargando: tocar lo cancela.
                else -> onDelete()
            }
        },
    ) {
        when (state) {
            null -> Icon(
                Icons.Outlined.Download,
                contentDescription = "Descargar",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // Icono fijo (una animación por cada capítulo en cola gastaba batería sin necesidad).
            DownloadState.QUEUED -> Icon(
                Icons.Outlined.Schedule,
                contentDescription = "En cola, tocar para cancelar",
                tint = MaterialTheme.colorScheme.outline,
            )
            DownloadState.RUNNING -> CircularProgressIndicator(
                progress = { download.progress },
                modifier = Modifier.size(22.dp),
                strokeWidth = 2.5.dp,
            )
            DownloadState.DONE -> Icon(
                Icons.Filled.DownloadDone,
                contentDescription = "Descargado",
                tint = MaterialTheme.colorScheme.primary,
            )
            DownloadState.FAILED -> Icon(
                Icons.Outlined.ErrorOutline,
                contentDescription = "Falló la descarga: ver el motivo y reintentar",
                tint = MaterialTheme.colorScheme.error,
            )
            // Pausada (sin red permitida, sin espacio o por el usuario); tocar la cancela.
            DownloadState.PAUSED_NETWORK, DownloadState.PAUSED_SPACE, DownloadState.PAUSED_USER -> Icon(
                Icons.Outlined.Schedule,
                contentDescription = "${state.label}, tocar para cancelar",
                tint = MaterialTheme.colorScheme.tertiary,
            )
        }
    }
    if (failure && download != null && state == DownloadState.FAILED) {
        com.mangamanhwa.app.ui.downloads.FailureDetailsDialog(
            download,
            onRetry = { failure = false; onRetry() },
            onDismiss = { failure = false },
        )
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("¿Borrar la descarga?") },
            text = { Text("El capítulo se seguirá pudiendo leer con internet.") },
            confirmButton = { TextButton(onClick = { confirm = false; onDelete() }) { Text("Borrar") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } },
        )
    }
}

private fun statusLabel(status: String?): String? = when (status) {
    "ongoing" -> "En publicación"
    "completed" -> "Finalizado"
    "hiatus" -> "En hiatus"
    "cancelled" -> "Cancelado"
    else -> null
}

/**
 * "2026-12-07T05:09:35+00:00" -> "07/12/2026" en la zona del teléfono; "2026-12-07" (solo el día) -> ese
 * día. El mismo día que usa el Calendario (revisión v1.0.89 §3).
 */
private fun formatDate(iso: String?): String? = com.mangamanhwa.app.data.PubDates.display(iso)

/** Géneros visibles antes de pulsar "+N más". */
private const val GENRES_COLLAPSED = 6

/** Formato de la obra con la opción de corregirlo a mano (se conserva aunque cambie la fuente). */
@Composable
private fun FormatChip(
    format: com.mangamanhwa.app.data.WorkFormat,
    manual: Boolean,
    onFormat: (com.mangamanhwa.app.data.WorkFormat?) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        androidx.compose.material3.AssistChip(
            onClick = { open = true },
            label = { Text(if (manual) "${format.label} (corregido)" else format.label) },
            trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = "Corregir formato") },
        )
        androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            androidx.compose.material3.DropdownMenuItem(
                text = { Text("Automático") },
                onClick = {
                    open = false
                    onFormat(null)
                },
            )
            com.mangamanhwa.app.data.WorkFormat.entries.filter { it != com.mangamanhwa.app.data.WorkFormat.UNKNOWN }.forEach { f ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(f.label) },
                    leadingIcon = { if (manual && f == format) Icon(Icons.Default.Check, contentDescription = null) },
                    onClick = {
                        open = false
                        onFormat(f)
                    },
                )
            }
        }
    }
}


internal const val CREDIT_TAG = "credito"
internal const val CREDITS_MORE_TAG = "creditos-ver-mas"

/**
 * M4.1 §10: autores y artistas como dato secundario (no se pulsan: la búsqueda por autor se retiró). Una línea por
 * función (historia, arte…), sin repetir a la misma persona aunque la den varios proveedores; si son muchos, «Ver más».
 */
internal fun creditLines(credits: List<com.mangamanhwa.app.data.people.Credit>): List<Pair<String, List<String>>> {
    val merged = com.mangamanhwa.app.data.people.Credit.merged(credits)
    return com.mangamanhwa.app.data.people.CreditRole.entries.mapNotNull { role ->
        merged.filter { it.role == role }.map { it.name }.takeIf { it.isNotEmpty() }?.let { role.label to it }
    }
}

@Composable
private fun CreditsBlock(credits: List<com.mangamanhwa.app.data.people.Credit>) {
    val lines = remember(credits) { creditLines(credits) }
    var expanded by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val many = lines.size > 2 || lines.any { it.second.size > MAX_NAMES }
    val shown = if (expanded || !many) lines else lines.take(2)
    Column(Modifier.testTag(CREDIT_TAG)) {
        shown.forEach { (label, names) ->
            val list = if (expanded || names.size <= MAX_NAMES) names else names.take(MAX_NAMES) + "+${names.size - MAX_NAMES}"
            Text(
                "$label: ${list.joinToString(", ")}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (expanded) Int.MAX_VALUE else 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
        if (many) {
            Text(
                if (expanded) "Ver menos" else "Ver más",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(role = androidx.compose.ui.semantics.Role.Button) { expanded = !expanded }
                    .padding(vertical = 4.dp)
                    .testTag(CREDITS_MORE_TAG),
            )
        }
    }
}

private const val MAX_NAMES = 3

/**
 * M4.4 §11.3–11.4: si la pantalla entra con animación ([running] es true en su primera composición), avisa al empezar
 * y al terminar; avisa también del primer fotograma. Devuelve si ya terminó (sin animación, desde el principio).
 */
@Composable
internal fun trackRise(running: () -> Boolean, onFirstFrame: () -> Unit, onStart: () -> Unit, onEnd: () -> Unit): Boolean {
    val entering = remember { running().also { if (it) onStart() } }
    var settled by remember { mutableStateOf(!entering) }
    LaunchedEffect(Unit) {
        androidx.compose.runtime.withFrameNanos { }
        onFirstFrame()
        if (entering) {
            androidx.compose.runtime.snapshotFlow { running() }.first { !it }
            settled = true
            onEnd()
        }
    }
    return settled
}

/** M9: una sección de la ficha que empieza plegada (se abre con un toque; abierta, se ve igual que siempre). */
@Composable
private fun FichaFold(section: FichaSection, startCollapsed: Boolean, content: @Composable () -> Unit) {
    if (!startCollapsed) {
        content()
        return
    }
    var open by androidx.compose.runtime.saveable.rememberSaveable(section.name) { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { open = !open }
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag("ficha-fold:${section.name}"),
    ) {
        Text(section.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Icon(
            if (open) androidx.compose.material.icons.Icons.Filled.KeyboardArrowUp else androidx.compose.material.icons.Icons.Filled.KeyboardArrowDown,
            contentDescription = if (open) "Plegar ${section.label}" else "Desplegar ${section.label}",
        )
    }
    if (open) content()
}
