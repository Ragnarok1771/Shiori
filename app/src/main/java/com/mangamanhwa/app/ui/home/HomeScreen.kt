package com.mangamanhwa.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material.icons.outlined.School
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.mangamanhwa.app.data.Discovery
import com.mangamanhwa.app.data.Genre
import com.mangamanhwa.app.data.HomeFeed
import com.mangamanhwa.app.data.HomeSection
import com.mangamanhwa.app.data.LastRead
import com.mangamanhwa.app.data.Manga
import com.mangamanhwa.app.data.RecentUpdate
import com.mangamanhwa.app.data.UpdateSchedule
import com.mangamanhwa.app.data.kindOf
import com.mangamanhwa.app.ui.components.MangaCoverCard
import com.mangamanhwa.app.ui.components.newBadgeText
import com.mangamanhwa.app.ui.components.newLabelCount
import com.mangamanhwa.app.ui.components.statusColor
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.Instant

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onOpenManga: (String) -> Unit,
    onRead: (mangaId: String, chapterId: String) -> Unit,
    onOpenExtensions: () -> Unit = {},
    onOpenLibrary: () -> Unit = {},
    onOpenGenre: (Genre) -> Unit = {},
    onOpenTutorials: () -> Unit = {},
    /** M5 §4.1: acceso a Explorar de la tarjeta de inicio. */
    onOpenExplore: () -> Unit = {},
) {
    val feedState by viewModel.feed.collectAsStateWithLifecycle()
    val lastRead by viewModel.lastRead.collectAsStateWithLifecycle()
    val news by viewModel.libraryNews.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val discovery by viewModel.discovery.collectAsStateWithLifecycle()
    val myList by viewModel.myList.collectAsStateWithLifecycle()
    val libraryIds by viewModel.libraryIds.collectAsStateWithLifecycle()
    val genres by viewModel.genres.collectAsStateWithLifecycle()
    var customizing by remember { mutableStateOf(false) }
    val feed = feedState.feed
    // M9: cómo se ve Inicio (Ajustes › Apariencia › Inicio y Tarjetas › Inicio).
    val look = com.mangamanhwa.app.ui.theme.LocalAppearance.current
    val homeLook = look.homeLayout

    PullToRefreshBox(
        isRefreshing = feedState.refreshing,
        onRefresh = viewModel::refresh,
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            contentPadding = PaddingValues(bottom = 24.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "carousel") {
                val hasCarousel = !homeLook.minimal && feed != null && feed.featured.isNotEmpty()
                Box {
                    if (homeLook.minimal) {
                        // M9: Inicio mínimo, sin el carrusel de portadas grandes (solo el hueco de la barra de estado).
                        Spacer(Modifier.fillMaxWidth().statusBarsPadding().height(56.dp))
                    } else if (hasCarousel) {
                        FeaturedCarousel(
                            items = feed.featured,
                            libraryIds = libraryIds,
                            onOpenManga = onOpenManga,
                            onToggleLibrary = viewModel::addToLibrary,
                        )
                    } else {
                        CarouselPlaceholder(
                            message = when {
                                feedState.loading -> null
                                feedState.error != null -> feedState.error
                                else -> "No hay destacados ahora mismo."
                            },
                            onRetry = viewModel::retry,
                        )
                    }
                    HomeHeader(
                        onImage = hasCarousel,
                        onOpenExtensions = onOpenExtensions,
                        onCustomize = { customizing = true },
                        onOpenTutorials = onOpenTutorials,
                    )
                }
            }

            // M5 §4.1: sin obras ni lecturas todavía, por dónde empezar (desaparece al añadir la primera obra).
            if (myList.total == 0 && lastRead.isEmpty() && myList.loaded) item(key = "start") {
                StartCard(onOpenExplore = onOpenExplore, onOpenExtensions = onOpenExtensions, onOpenTutorials = onOpenTutorials)
            }

            settings.homeOrder.filterNot { it in settings.homeHidden }
                .filter { !homeLook.minimal || it in MINIMAL_SECTIONS }
                .forEach { section ->
                val sectionLook = homeLook.of(section)
                fun <T> List<T>.limited(): List<T> = if (sectionLook.count > 0) take(sectionLook.count) else this
                when (section) {
                    HomeSection.CONTINUE -> if (lastRead.isNotEmpty()) {
                        item(key = "continue") {
                            Section(section.label, action = "Ver todo", onAction = onOpenLibrary, spacing = look.home.spacing.dp) {
                                items(lastRead.limited(), key = { it.entry.mangaId }) { item ->
                                    ContinueCard(item, onOpenManga = onOpenManga, onRead = onRead)
                                }
                            }
                        }
                    }

                    HomeSection.MY_LIST -> if (myList.total > 0) {
                        item(key = "myList") { MyListSection(myList, onOpenLibrary) }
                    }

                    HomeSection.DISCOVER -> item(key = "discover") {
                        LaunchedEffect(Unit) { viewModel.ensureDiscovery() }
                        DiscoverySection(
                            state = discovery.copy(items = discovery.items.limited()),
                            onSelect = viewModel::selectDiscovery,
                            onRetry = viewModel::retryDiscovery,
                            onOpenManga = onOpenManga,
                            look = sectionLook,
                            style = look.home,
                        )
                    }

                    HomeSection.TOP10 -> {
                        val top = feed?.trending.orEmpty().take(10).limited()
                        if (top.isNotEmpty()) {
                            item(key = "top10") {
                                Section(section.label, subtitle = "Según MangaDex: lo más seguido de lo que acaba de salir en español", spacing = look.home.spacing.dp) {
                                    itemsIndexed(top, key = { _, m -> m.id }) { index, manga ->
                                        TopCard(index + 1, manga, onClick = { onOpenManga(manga.id) })
                                    }
                                }
                            }
                        }
                    }

                    HomeSection.LIBRARY_NEWS -> item(key = "news") {
                        Column(Modifier.padding(top = 20.dp)) {
                            SectionTitle(section.label)
                            CoverItems(
                                news.limited(), key = { it.mangaId }, look = sectionLook, width = COMPACT_WIDTH, spacing = look.home.spacing.dp,
                                empty = "Cuando salgan capítulos nuevos de lo que lees, aparecerán aquí.",
                            ) { entry, modifier ->
                                MangaCoverCard(
                                    title = entry.title,
                                    coverUrl = entry.coverUrl,
                                    badge = kindOf(entry.originalLanguage),
                                    highlight = newBadgeText(newLabelCount(entry)),
                                    caption = entry.latestChapter?.let { "Cap. ${formatNumber(it)}" },
                                    onClick = { onOpenManga(entry.mangaId) },
                                    modifier = modifier,
                                    style = look.home,
                                )
                            }
                        }
                    }

                    HomeSection.UPDATES -> item(key = "updates") {
                        // Las extensiones no dan una lista común de novedades: lo de tus obras sale en "Nuevos capítulos".
                        Column(Modifier.padding(top = 20.dp)) {
                            SectionTitle(section.label, "Capítulos recién publicados en MangaDex")
                            CoverItems(
                                feed?.updates.orEmpty().limited(), key = { it.manga.id }, look = sectionLook, width = 112.dp, spacing = look.home.spacing.dp,
                                empty = if (feedState.loading) "Cargando…" else "Sin novedades por ahora.",
                            ) { update, modifier ->
                                MangaCoverCard(
                                    title = update.manga.title,
                                    coverUrl = update.manga.coverUrl,
                                    badge = update.manga.kind,
                                    caption = updateCaption(update),
                                    onClick = { onOpenManga(update.manga.id) },
                                    modifier = modifier,
                                    style = look.home,
                                )
                            }
                        }
                    }

                    HomeSection.GENRES -> if (genres.isNotEmpty()) {
                        item(key = "genres") { GenresSection(genres, feed, onOpenGenre) }
                    }
                }
            }

            item(key = "customize") {
                TextButton(
                    onClick = { customizing = true },
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                ) {
                    Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Personalizar inicio")
                }
            }
        }
    }

    if (customizing) {
        HomeLayoutDialog(
            order = settings.homeOrder,
            hidden = settings.homeHidden,
            onDismiss = { customizing = false },
            onSave = { order, hidden ->
                customizing = false
                viewModel.saveLayout(order, hidden)
            },
        )
    }
}

/** M5 §4.1: Inicio con la Biblioteca vacía: los primeros pasos, a un toque. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun StartCard(onOpenExplore: () -> Unit, onOpenExtensions: () -> Unit, onOpenTutorials: () -> Unit) {
    androidx.compose.material3.OutlinedCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).testTag(HOME_START_TAG)) {
        Column(Modifier.padding(14.dp)) {
            Text("Empieza aquí", style = MaterialTheme.typography.titleMedium)
            Text(
                "Tu Biblioteca está vacía. Busca una obra en Explorar o añade fuentes en " +
                    "Extensiones. Lo que leas aparecerá aquí para seguir donde lo dejaste.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                androidx.compose.material3.FilledTonalButton(onClick = onOpenExplore) { Text("Explorar") }
                androidx.compose.material3.OutlinedButton(onClick = onOpenExtensions) { Text("Extensiones") }
                androidx.compose.material3.OutlinedButton(onClick = onOpenTutorials) { Text("Tutoriales") }
            }
        }
    }
}

internal const val HOME_START_TAG = "home-start"

/** "Shiori" arriba a la izquierda; personalizar y extensiones a la derecha. */
@Composable
private fun HomeHeader(onImage: Boolean, onOpenExtensions: () -> Unit, onCustomize: () -> Unit, onOpenTutorials: () -> Unit = {}) {
    val content = if (onImage) Color.White else MaterialTheme.colorScheme.onSurface
    val colors = IconButtonDefaults.filledTonalIconButtonColors(
        containerColor = if (onImage) Color.Black.copy(alpha = 0.35f) else MaterialTheme.colorScheme.secondaryContainer,
        contentColor = content,
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 16.dp, end = 8.dp, top = 4.dp),
    ) {
        Text(
            "Shiori",
            style = MaterialTheme.typography.titleLarge.copy(shadow = if (onImage) TEXT_SHADOW else null),
            fontWeight = FontWeight.Bold,
            color = content,
            modifier = Modifier.weight(1f),
        )
        // Tutoriales y ayuda (birrete): siempre a mano, sin una pestaña más (revisión v1.0.89 §16).
        FilledTonalIconButton(
            onClick = onOpenTutorials,
            colors = colors,
            modifier = Modifier.testTag("home_tutorials"),
        ) {
            Icon(Icons.Outlined.School, contentDescription = "Tutoriales y ayuda")
        }
        FilledTonalIconButton(onClick = onCustomize, colors = colors) {
            Icon(Icons.Outlined.Tune, contentDescription = "Personalizar inicio")
        }
        FilledTonalIconButton(onClick = onOpenExtensions, colors = colors) {
            Icon(Icons.Filled.Add, contentDescription = "Extensiones")
        }
    }
}

// ---- Destacados ----

/** Ruleta de destacados: cambia sola cada pocos segundos y también se puede deslizar. */
@Composable
private fun FeaturedCarousel(
    items: List<Manga>,
    libraryIds: Set<String>,
    onOpenManga: (String) -> Unit,
    onToggleLibrary: (Manga) -> Unit,
) {
    val pagerState = rememberPagerState { items.size }
    AutoAdvance(pagerState, items.size)
    Box(Modifier.fillMaxWidth().height(CAROUSEL_HEIGHT)) {
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
            val manga = items[page]
            FeaturedPage(
                manga = manga,
                rank = page + 1,
                inLibrary = manga.id in libraryIds,
                onOpen = { onOpenManga(manga.id) },
                // Si ya está en la biblioteca, el botón abre la ficha (donde se cambia el estado).
                onToggleLibrary = { if (manga.id in libraryIds) onOpenManga(manga.id) else onToggleLibrary(manga) },
            )
        }
        PageDots(
            count = items.size,
            current = pagerState.currentPage,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp),
        )
    }
}

@Composable
private fun AutoAdvance(pagerState: PagerState, count: Int) {
    if (count < 2) return
    // Solo con la app a la vista: en segundo plano no se mueve nada.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val resumed by lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    if (!resumed.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) return
    // Se reinicia cada vez que la página se asienta, así no salta justo después de deslizar a mano.
    LaunchedEffect(pagerState.settledPage) {
        delay(6_000)
        if (!pagerState.isScrollInProgress) {
            pagerState.animateScrollToPage((pagerState.settledPage + 1) % count)
        }
    }
}

@Composable
private fun FeaturedPage(
    manga: Manga,
    rank: Int,
    inLibrary: Boolean,
    onOpen: () -> Unit,
    onToggleLibrary: () -> Unit,
) {
    val background = MaterialTheme.colorScheme.background
    Box(Modifier.fillMaxSize().clickable(onClick = onOpen)) {
        // La portada a pantalla completa, recortada por arriba (donde suele estar la cara).
        AsyncImage(
            model = manga.coverUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.55f),
                        0.25f to Color.Transparent,
                        0.5f to background.copy(alpha = 0.35f),
                        0.78f to background.copy(alpha = 0.92f),
                        1f to background,
                    ),
                ),
        )
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(color = MaterialTheme.colorScheme.primary, shape = RoundedCornerShape(6.dp)) {
                    Text(
                        "#$rank Destacado",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                manga.kind?.let { kind ->
                    Spacer(Modifier.width(6.dp))
                    Surface(color = Color.Black.copy(alpha = 0.45f), shape = RoundedCornerShape(6.dp)) {
                        Text(
                            kind,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                manga.title,
                style = MaterialTheme.typography.headlineSmall.copy(shadow = TEXT_SHADOW),
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (manga.genres.isNotEmpty()) {
                Text(
                    manga.genres.take(4).joinToString(" · "),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            if (manga.description.isNotBlank()) {
                Text(
                    manga.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onOpen) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Leer ahora")
                }
                FilledTonalButton(onClick = onToggleLibrary) {
                    Icon(
                        if (inLibrary) Icons.Filled.Check else Icons.Filled.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (inLibrary) "En mi lista" else "Mi lista")
                }
            }
        }
    }
}

@Composable
private fun PageDots(count: Int, current: Int, modifier: Modifier = Modifier) {
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = modifier) {
        repeat(count) { index ->
            Box(
                Modifier
                    .height(6.dp)
                    .width(if (index == current) 18.dp else 6.dp)
                    .clip(CircleShape)
                    .background(
                        if (index == current) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                    ),
            )
        }
    }
}

@Composable
private fun CarouselPlaceholder(message: String?, onRetry: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(CAROUSEL_HEIGHT)
            .background(MaterialTheme.colorScheme.surfaceContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (message == null) {
            CircularProgressIndicator()
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = onRetry) { Text("Reintentar") }
            }
        }
    }
}

// ---- Secciones ----

/** Título de sección (con subtítulo y acción opcionales) y una fila horizontal. */
@Composable
private fun Section(
    title: String,
    subtitle: String? = null,
    action: String? = null,
    onAction: () -> Unit = {},
    spacing: androidx.compose.ui.unit.Dp = 10.dp,
    content: LazyListScope.() -> Unit,
) {
    Column(Modifier.padding(top = 20.dp)) {
        SectionTitle(title, subtitle, action, onAction)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(spacing),
            content = content,
        )
    }
}

/** Secciones de Inicio que se ven en el modo mínimo (M9). */
private val MINIMAL_SECTIONS = setOf(HomeSection.CONTINUE, HomeSection.MY_LIST)

/**
 * M9: las portadas de una sección de Inicio en fila deslizable (de serie) o en cuadrícula, con el tamaño elegido.
 * [width] es el ancho de siempre de la tarjeta en la fila.
 */
@Composable
private fun <T> CoverItems(
    items: List<T>,
    key: (T) -> Any,
    look: com.mangamanhwa.app.data.HomeSectionLook,
    width: androidx.compose.ui.unit.Dp,
    spacing: androidx.compose.ui.unit.Dp,
    empty: String?,
    card: @Composable (T, Modifier) -> Unit,
) {
    if (items.isEmpty()) {
        if (empty != null) Box(Modifier.padding(horizontal = 16.dp)) { EmptyRowText(empty) }
        return
    }
    if (look.grid) {
        val columns = when (look.cover) { -1 -> 4; 1 -> 2; else -> 3 }
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(spacing)) {
            items.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(spacing)) {
                    row.forEach { card(it, Modifier.weight(1f)) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    } else {
        val scaled = width * when (look.cover) { -1 -> 0.8f; 1 -> 1.25f; else -> 1f }
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(spacing)) {
            items(items, key = key) { card(it, Modifier.width(scaled)) }
        }
    }
}

@Composable
private fun SectionTitle(title: String, subtitle: String? = null, action: String? = null, onAction: () -> Unit = {}) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(start = 16.dp, end = 4.dp, bottom = 8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .width(4.dp)
                        .height(18.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.primary),
                )
                Spacer(Modifier.width(8.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 12.dp, top = 2.dp),
                )
            }
        }
        if (action != null) {
            TextButton(onClick = onAction) {
                Text(action)
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp).padding(start = 4.dp))
            }
        }
    }
}

@Composable
private fun EmptyRowText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 16.dp),
    )
}

/** Tarjeta ancha de "Continuar leyendo": portada, capítulo y barra de progreso. */
@Composable
private fun ContinueCard(item: LastRead, onOpenManga: (String) -> Unit, onRead: (String, String) -> Unit) {
    val p = item.progress
    val fraction = if (p.completed) 1f else if (p.totalPages > 0) (p.lastPage + 1f) / p.totalPages else 0f
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .width(268.dp)
            .clip(RoundedCornerShape(12.dp))
            // Si se dejó a medias, se abre directamente donde se quedó.
            .clickable { if (p.completed) onOpenManga(p.mangaId) else onRead(p.mangaId, p.chapterId) },
    ) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = item.entry.coverUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .width(58.dp)
                    .height(82.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    item.entry.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    buildString {
                        append(p.chapterNumber?.let { "Cap. $it" } ?: "Capítulo único")
                        when {
                            p.completed -> append(" · terminado")
                            p.totalPages > 0 -> append(" · pág. ${p.lastPage + 1}/${p.totalPages}")
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
                LinearProgressIndicator(
                    progress = { fraction.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(4.dp).clip(CircleShape),
                    color = com.mangamanhwa.app.ui.theme.categoryColor(com.mangamanhwa.app.ui.theme.ThemeColor.PROGRESS),
                    drawStopIndicator = {},
                )
                Text(
                    if (p.completed) "Ver siguiente capítulo" else "Continuar",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

/** "Mi lista": cuántas obras hay en cada estado (como las listas de un tracker). */
@Composable
private fun MyListSection(summary: MyListSummary, onOpenLibrary: () -> Unit) {
    Column(Modifier.padding(top = 20.dp)) {
        SectionTitle("Mi lista", subtitle = "${summary.total} obras en tu biblioteca", action = "Abrir", onAction = onOpenLibrary)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(summary.byStatus, key = { it.first.name }) { (status, count) ->
                val color = statusColor(status)
                Surface(
                    color = color.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.width(118.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onOpenLibrary),
                ) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                        Text("$count", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = color)
                        Text(status.label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** "Descubrimiento inteligente": varias formas de encontrar algo nuevo que leer. */
@Composable
private fun DiscoverySection(
    state: DiscoveryState,
    onSelect: (Discovery) -> Unit,
    onRetry: () -> Unit,
    onOpenManga: (String) -> Unit,
    look: com.mangamanhwa.app.data.HomeSectionLook = com.mangamanhwa.app.data.HomeSectionLook(),
    style: com.mangamanhwa.app.data.CardStyle? = null,
) {
    Column(Modifier.padding(top = 20.dp)) {
        SectionTitle("Descubrimiento inteligente", subtitle = "${state.selected.hint} · con datos de MangaDex")
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(Discovery.entries, key = { it.name }) { kind ->
                FilterChip(
                    selected = state.selected == kind,
                    onClick = { onSelect(kind) },
                    label = { Text(kind.label) },
                    leadingIcon = if (kind == Discovery.SURPRISE && state.selected == kind) {
                        { Icon(Icons.Filled.Refresh, contentDescription = "Otra vez", modifier = Modifier.size(16.dp)) }
                    } else {
                        null
                    },
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        if (!state.loading && state.error == null && state.items.isNotEmpty()) {
            CoverItems(state.items, key = { it.id }, look = look, width = 112.dp, spacing = style?.spacing?.dp ?: 10.dp, empty = null) { manga, modifier ->
                MangaCoverCard(
                    title = manga.title,
                    coverUrl = manga.coverUrl,
                    badge = manga.kind,
                    caption = manga.genres.take(2).joinToString(" · ").ifEmpty { null },
                    onClick = { onOpenManga(manga.id) },
                    modifier = modifier,
                    style = style,
                )
            }
            return@Column
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            when {
                state.loading -> items(5) {
                    Box(
                        Modifier
                            .width(112.dp)
                            .aspectRatio(0.7f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    )
                }
                state.error != null -> item {
                    Column(Modifier.padding(vertical = 12.dp)) {
                        EmptyRowText(state.error)
                        TextButton(onClick = onRetry) { Text("Reintentar") }
                    }
                }
                state.items.isEmpty() -> item { EmptyRowText("No se encontró nada nuevo. Prueba otra opción.") }
                else -> items(state.items, key = { it.id }) { manga ->
                    MangaCoverCard(
                        title = manga.title,
                        coverUrl = manga.coverUrl,
                        badge = manga.kind,
                        caption = manga.genres.take(2).joinToString(" · ").ifEmpty { null },
                        onClick = { onOpenManga(manga.id) },
                        modifier = Modifier.width(112.dp),
                    )
                }
            }
        }
    }
}

/** Puesto del Top 10: número grande detrás de la portada. */
@Composable
private fun TopCard(rank: Int, manga: Manga, onClick: () -> Unit) {
    Box(Modifier.width(if (rank == 10) 168.dp else 150.dp).clickable(onClick = onClick)) {
        Text(
            "$rank",
            style = TextStyle(
                fontSize = 96.sp,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                shadow = TEXT_SHADOW,
            ),
            modifier = Modifier.align(Alignment.BottomStart).offset(y = 18.dp),
        )
        Column(Modifier.align(Alignment.TopEnd).width(104.dp)) {
            AsyncImage(
                model = manga.coverUrl,
                contentDescription = manga.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.7f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            )
            Text(
                manga.title,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/**
 * Accesos directos a los géneros más buscados (abre Explorar con ese género): tarjetas con la
 * portada de una obra de ese género de fondo, en dos filas que se deslizan de lado.
 */
@Composable
private fun GenresSection(genres: List<Genre>, feed: HomeFeed?, onOpenGenre: (Genre) -> Unit) {
    val shown = remember(genres) {
        FEATURED_GENRES.mapNotNull { name -> genres.firstOrNull { it.name.equals(name, ignoreCase = true) } }
            .ifEmpty { genres.filterNot { it.adult }.take(12) }
    }
    // Una portada distinta para cada género, de las obras que ya se cargaron en Inicio.
    val covers = remember(shown, feed) {
        val pool = feed?.let { f -> (f.trending + f.featured + f.updates.map { it.manga }).distinctBy { it.id } }
            .orEmpty()
            .filter { !it.coverUrl.isNullOrBlank() }
        val used = HashSet<String>()
        shown.associate { genre ->
            val match = pool.firstOrNull { m -> m.id !in used && m.genres.any { it.equals(genre.name, ignoreCase = true) } }
            match?.let { used += it.id }
            genre.id to match?.coverUrl
        }
    }
    Column(Modifier.padding(top = 20.dp)) {
        SectionTitle("Explorar por género")
        LazyHorizontalGrid(
            rows = GridCells.Fixed(2),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth().height(GENRE_CARD_HEIGHT * 2 + 10.dp),
        ) {
            gridItemsIndexed(shown, key = { _, genre -> genre.id }) { index, genre ->
                GenreCard(genre.name, covers[genre.id], GENRE_COLORS[index % GENRE_COLORS.size]) { onOpenGenre(genre) }
            }
        }
    }
}

@Composable
private fun GenreCard(name: String, coverUrl: String?, color: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        Modifier
            .width(GENRE_CARD_WIDTH)
            .height(GENRE_CARD_HEIGHT)
            .clip(shape)
            .background(Brush.linearGradient(listOf(color, color.copy(alpha = 0.55f))))
            .clickable(onClick = onClick),
    ) {
        if (coverUrl != null) {
            AsyncImage(
                model = coverUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize(),
            )
        }
        // Velo del color del género: la portada se intuye y el nombre se lee bien.
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    0f to color.copy(alpha = 0.95f),
                    0.55f to color.copy(alpha = 0.7f),
                    1f to color.copy(alpha = if (coverUrl != null) 0.15f else 0.5f),
                ),
            ),
        )
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset(x = 18.dp, y = (-18).dp)
                .size(56.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.12f)),
        )
        Text(
            name,
            style = MaterialTheme.typography.titleMedium.copy(shadow = TEXT_SHADOW),
            fontWeight = FontWeight.ExtraBold,
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
        )
    }
}

/** Elegir el orden de las secciones de Inicio y cuáles se ven. */
@Composable
private fun HomeLayoutDialog(
    order: List<HomeSection>,
    hidden: Set<HomeSection>,
    onDismiss: () -> Unit,
    onSave: (List<HomeSection>, Set<HomeSection>) -> Unit,
) {
    var current by remember { mutableStateOf(order) }
    var off by remember { mutableStateOf(hidden) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Personalizar inicio") },
        text = {
            Column {
                Text(
                    "Marca las secciones que quieres ver y ordénalas con las flechas.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                current.forEachIndexed { index, section ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = section !in off,
                            onCheckedChange = { on -> off = if (on) off - section else off + section },
                        )
                        Text(section.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        IconButton(
                            onClick = { current = current.toMutableList().apply { add(index - 1, removeAt(index)) } },
                            enabled = index > 0,
                        ) { Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Subir") }
                        IconButton(
                            onClick = { current = current.toMutableList().apply { add(index + 1, removeAt(index)) } },
                            enabled = index < current.lastIndex,
                        ) { Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Bajar") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(current, off) }) { Text("Guardar") } },
        dismissButton = {
            Row {
                TextButton(onClick = {
                    current = HomeSection.DEFAULT_ORDER
                    off = emptySet()
                }) { Text("Restablecer") }
                TextButton(onClick = onDismiss) { Text("Cancelar") }
            }
        },
    )
}

private fun updateCaption(update: RecentUpdate): String {
    val chapter = update.chapterNumber?.let { "Cap. $it" } ?: "Cap. único"
    val date = com.mangamanhwa.app.data.PubDates.parse(update.publishedAt)
    // Una fecha sin hora no dice «hace 3 h»: solo el día (hoy, ayer o hace N días).
    val ago = date?.let { d -> d.exactInstant(java.time.ZoneId.systemDefault())?.let(::timeAgo) ?: daysAgo(d.localDate(java.time.ZoneId.systemDefault())) }
    return if (ago != null) "$chapter · $ago" else chapter
}

/** "hoy", "ayer", "3 d" para una fecha sin hora. */
private fun daysAgo(date: java.time.LocalDate): String {
    val days = java.time.temporal.ChronoUnit.DAYS.between(date, java.time.LocalDate.now()).coerceAtLeast(0)
    return when (days) {
        0L -> "hoy"
        1L -> "ayer"
        else -> "$days d"
    }
}

/** "5 min", "3 h", "2 d" desde que salió (corto para que quepa bajo la portada). */
private fun timeAgo(instant: Instant): String {
    val d = Duration.between(instant, Instant.now()).coerceAtLeast(Duration.ZERO)
    return when {
        d.toMinutes() < 1 -> "ahora"
        d.toMinutes() < 60 -> "${d.toMinutes()} min"
        d.toHours() < 24 -> "${d.toHours()} h"
        else -> "${d.toDays()} d"
    }
}

private fun formatNumber(value: Double): String =
    if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()

private val CAROUSEL_HEIGHT = 440.dp

/** Secciones secundarias (Nuevos capítulos): portadas más pequeñas que las demás. */
private val COMPACT_WIDTH = 86.dp

private val TEXT_SHADOW = Shadow(color = Color.Black.copy(alpha = 0.6f), blurRadius = 8f)

/** Géneros que se muestran en "Explorar por género" (por su nombre en español). */
private val FEATURED_GENRES = listOf(
    "Acción", "Romance", "Fantasía", "Comedia", "Drama", "Isekai", "Vida escolar", "Artes marciales",
    "Misterio", "Terror", "Recuentos de la vida", "Aventura", "Ciencia ficción", "Deportes", "Sobrenatural", "Psicológico",
)

private val GENRE_CARD_WIDTH = 150.dp
private val GENRE_CARD_HEIGHT = 78.dp

private val GENRE_COLORS = listOf(
    Color(0xFFFF6B8B), Color(0xFF8C7CFF), Color(0xFF4FC3F7), Color(0xFF66BB6A),
    Color(0xFFFFB74D), Color(0xFFBA68C8), Color(0xFF4DB6AC), Color(0xFFF06292),
)
