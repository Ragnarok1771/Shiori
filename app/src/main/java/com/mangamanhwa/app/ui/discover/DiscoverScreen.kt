package com.mangamanhwa.app.ui.discover

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mangamanhwa.app.data.ComicKind
import com.mangamanhwa.app.data.discover.RecKind
import com.mangamanhwa.app.data.discover.Recommender
import com.mangamanhwa.app.ui.components.LoadingBox
import com.mangamanhwa.app.ui.components.MangaCoverCard
import com.mangamanhwa.app.ui.components.MessageBox

internal const val DISCOVER_HIDE_TAG = "discover-hide"
internal const val DISCOVER_GROUP_TAG = "discover-group"

/** Botones de la barra de Descubrir: presentación, «Tus gustos» y otra tanda. */
@Composable
fun androidx.compose.foundation.layout.RowScope.DiscoverActions(viewModel: DiscoverViewModel, onTaste: () -> Unit) {
    val layout by viewModel.layout.collectAsStateWithLifecycle()
    com.mangamanhwa.app.ui.library.LayoutPicker(layout, viewModel::setLayout)
    IconButton(onClick = onTaste) { Icon(Icons.Filled.Tune, contentDescription = "Tus gustos") }
    IconButton(onClick = viewModel::refresh) { Icon(Icons.Filled.Refresh, contentDescription = "Otras recomendaciones") }
}

@Composable
fun DiscoverScreen(viewModel: DiscoverViewModel, onOpenManga: (String) -> Unit, tasteOpen: Boolean, onTasteClose: () -> Unit, onOpenTaste: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val layout by viewModel.layout.collectAsStateWithLifecycle()
    val formats by viewModel.chosenFormats.collectAsStateWithLifecycle()
    val genres by viewModel.chosenGenres.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val gridState = rememberLazyGridState()

    state.lastHidden?.let { (id, title) ->
        LaunchedEffect(id) {
            val r = snackbar.showSnackbar("«$title» no volverá a salir", actionLabel = "Deshacer", duration = SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) viewModel.unhide(id) else viewModel.clearUndo()
        }
    }
    // Al salir de la pestaña, el «Deshacer» pendiente se da por visto (no vuelve a salir al volver).
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { viewModel.clearUndo() } }
    if (tasteOpen) TasteDialog(viewModel, onTasteClose)

    Box(Modifier.fillMaxSize()) {
        when {
            state.loading && state.groups.isEmpty() -> LoadingBox()
            state.error != null && state.groups.isEmpty() ->
                MessageBox("${state.error}\nTu Biblioteca y lo descargado siguen disponibles sin conexión.", actionLabel = "Reintentar", onAction = viewModel::retry)
            else -> LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(layout.columns),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                // Con la Biblioteca vacía (y sin gustos elegidos): elegir por dónde empezar.
                if (state.isNew && formats.isEmpty() && genres.isEmpty()) item(key = "start", span = { GridItemSpan(maxLineSpan) }) {
                    OutlinedCard(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        Column(Modifier.padding(12.dp)) {
                            Text("Para empezar", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Tu Biblioteca está vacía: estas son obras muy valoradas. Dile a Shiori qué formatos y géneros te apetecen y " +
                                    "las recomendaciones se ajustarán; cuando añadas y valores obras, se basarán en ellas.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(onClick = onOpenTaste) { Text("Elegir mis gustos") }
                        }
                    }
                }
                if (state.groups.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        "No hay recomendaciones nuevas ahora mismo (las obras que ya tienes o que ocultaste no se repiten). Prueba «Otras recomendaciones» o cambia tus gustos.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                }
                state.groups.forEach { group ->
                    item(key = "h-${group.kind}", span = { GridItemSpan(maxLineSpan) }) {
                        Column(Modifier.padding(top = 12.dp).testTag(DISCOVER_GROUP_TAG)) {
                            Text(group.reason, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(explain(group.kind), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    items(group.items, key = { "${group.kind}-${it.id}" }) { manga ->
                        Column {
                            MangaCoverCard(
                                title = manga.title,
                                coverUrl = manga.coverUrl,
                                onClick = { onOpenManga(manga.id) },
                                badge = Recommender.kindOf(manga.originalLanguage)?.label,
                                caption = if (layout.isList) group.reason else null,
                                list = layout.isList,
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                if (layout.isList || layout.columns <= 2) {
                                    TextButton(onClick = { viewModel.hide(manga) }, modifier = Modifier.testTag(DISCOVER_HIDE_TAG)) { Text("No me interesa") }
                                } else {
                                    IconButton(onClick = { viewModel.hide(manga) }, modifier = Modifier.testTag(DISCOVER_HIDE_TAG)) {
                                        Icon(Icons.Outlined.ThumbDown, contentDescription = "No me interesa: ${manga.title}")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
}

private fun explain(kind: RecKind): String = when (kind) {
    RecKind.LIKED -> "Comparten géneros con una de las obras que mejor valoraste."
    RecKind.RECENT -> "Con los géneros de lo último que leíste."
    RecKind.GENRES -> "Con los géneros que más se repiten en tu Biblioteca y los que elegiste."
    RecKind.FORMAT -> "Añadidas a MangaDex en el último año, del formato que más lees o elegiste."
    RecKind.START -> "Las mejor valoradas en MangaDex, para empezar."
}

/** «Tus gustos»: formatos y géneros que cuentan más, y las obras ocultas (para volver a mostrarlas). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TasteDialog(viewModel: DiscoverViewModel, onClose: () -> Unit) {
    val savedFormats by viewModel.chosenFormats.collectAsStateWithLifecycle()
    val savedGenres by viewModel.chosenGenres.collectAsStateWithLifecycle()
    val genres by viewModel.genres.collectAsStateWithLifecycle()
    val hidden by viewModel.hidden.collectAsStateWithLifecycle()
    var formats by rememberSaveable { mutableStateOf(savedFormats.toList()) }
    var picked by rememberSaveable { mutableStateOf(savedGenres.toList()) }
    var showHidden by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Tus gustos") },
        text = {
            LazyColumn(Modifier.heightIn(max = 460.dp)) {
                item {
                    Text(
                        "Cuentan más que lo que Shiori deduce de tu Biblioteca. Todo se calcula en el móvil; no se envía a ningún servicio.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text("Formatos", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 10.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(ComicKind.MANGA, ComicKind.MANHWA, ComicKind.MANHUA).forEach { k ->
                            FilterChip(selected = k.name in formats, onClick = {
                                formats = if (k.name in formats) formats - k.name else formats + k.name
                            }, label = { Text(k.label) })
                        }
                    }
                    Text("Géneros", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 10.dp))
                    if (genres.isEmpty()) Text("Sin conexión: los géneros se cargan de MangaDex.", style = MaterialTheme.typography.bodySmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        genres.forEach { g ->
                            FilterChip(selected = g.id in picked, onClick = {
                                picked = if (g.id in picked) picked - g.id else picked + g.id
                            }, label = { Text(g.name) })
                        }
                    }
                    HorizontalDivider(Modifier.padding(vertical = 10.dp))
                    TextButton(onClick = { showHidden = !showHidden }, enabled = hidden.isNotEmpty()) {
                        Text(if (hidden.isEmpty()) "No has ocultado ninguna obra" else "Obras ocultas (${hidden.size})" + if (showHidden) " ▾" else " ▸")
                    }
                }
                if (showHidden) items(hidden.entries.reversed().toList(), key = { it.key }) { (id, title) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(title.ifBlank { id }, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = { viewModel.unhide(id) }) { Text("Mostrar") }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                viewModel.setTaste(formats.toSet(), picked.toSet())
                onClose()
            }) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancelar") } },
    )
}
