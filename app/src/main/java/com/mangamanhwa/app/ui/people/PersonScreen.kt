package com.mangamanhwa.app.ui.people

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.mangamanhwa.app.data.people.CreditRole
import com.mangamanhwa.app.data.people.PersonSearch

internal const val PERSON_LOCAL_TAG = "persona-biblioteca"
internal const val PERSON_REMOTE_TAG = "persona-fuera"
internal const val PERSON_SEARCH_BUTTON_TAG = "persona-buscar-fuera"
internal const val PERSON_COVERAGE_TAG = "persona-cobertura"

/**
 * M4: las obras de un autor o artista. Primero las de la Biblioteca (al momento, sin internet); las de otros
 * sitios solo al pulsar «Buscar en otros sitios», diciendo dónde se buscó y dónde no se puede.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PersonScreen(
    viewModel: PersonViewModel,
    onBack: () -> Unit,
    onOpenManga: (String) -> Unit,
    onSearchTitle: (String) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (viewModel.artOnly) "Dibujo de ${state.name}" else "Obras de ${state.name}", maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Atrás") }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (viewModel.artOnly) item {
                Text(
                    "Solo obras en las que dibuja. Las de fuentes que no dicen quién dibuja y quién escribe también se muestran.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (state.homonyms.size > 1) item {
                Column {
                    Text(
                        "En tu Biblioteca hay ${state.homonyms.size} personas con este nombre. Elige cuál:",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.homonyms.forEach { p ->
                            FilterChip(selected = p.id == state.selectedId, onClick = { viewModel.select(p.id) }, label = { Text(p.label) })
                        }
                    }
                }
            }
            item { SectionTitle("En tu Biblioteca") }
            if (state.local.isEmpty()) item {
                Text(
                    "Ninguna obra de tu Biblioteca tiene a esta persona entre sus autores guardados.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(state.local, key = { "l:" + it.workId }) { w ->
                WorkRow(w.title, w.coverUrl, roleText(w.role), null, Modifier.testTag(PERSON_LOCAL_TAG)) { onOpenManga(w.workId) }
            }
            item {
                Spacer(Modifier.height(8.dp))
                HorizontalDivider()
                Spacer(Modifier.height(8.dp))
                SectionTitle("En otros sitios")
            }
            when (val r = state.remote) {
                PersonViewModel.Remote.Idle -> item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Se busca en MangaDex, en MangaUpdates (solo datos) y en las fuentes de tu Biblioteca que permiten buscar por autor. No es una lista completa de sus obras.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(onClick = viewModel::searchElsewhere, modifier = Modifier.testTag(PERSON_SEARCH_BUTTON_TAG)) {
                            Text("Buscar en otros sitios")
                        }
                    }
                }
                PersonViewModel.Remote.Loading -> item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("Buscando…", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = viewModel::cancel) { Text("Cancelar") }
                    }
                }
                is PersonViewModel.Remote.Done -> {
                    item { Coverage(r.result) }
                    if (r.result.works.isEmpty()) item {
                        Text(
                            "No se encontraron otras obras en los sitios consultados.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(r.result.works, key = { "r:" + (it.openId ?: it.title) }) { w ->
                        val sub = listOfNotNull(
                            roleText(w.role),
                            w.year?.toString(),
                            w.where.joinToString(" · "),
                            w.who,
                            if (w.openId == null) "solo datos: toca para buscarla en Explorar" else null,
                        ).joinToString(" · ")
                        WorkRow(w.title, w.coverUrl, sub, null, Modifier.testTag(PERSON_REMOTE_TAG)) {
                            if (w.openId != null) onOpenManga(w.openId) else onSearchTitle(w.title)
                        }
                    }
                    item {
                        OutlinedButton(onClick = viewModel::retry) { Text("Volver a buscar") }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun Coverage(r: PersonSearch.Result) {
    val lines = buildList {
        if (r.searched.isNotEmpty()) add("Se buscó en: ${r.searched.joinToString(", ")}.")
        if (r.failed.isNotEmpty()) add("No respondieron: ${r.failed.joinToString(", ")}.")
        if (r.skipped.isNotEmpty()) add("No disponibles ahora: ${r.skipped.joinToString(", ")}.")
        if (r.noAuthorSearch.isNotEmpty()) add("No permiten buscar por autor: ${r.noAuthorSearch.joinToString(", ")}.")
        if (r.notTried > 0) add(if (r.notTried == 1) "1 fuente más de tu Biblioteca no se consultó (límite por búsqueda)." else "${r.notTried} fuentes más de tu Biblioteca no se consultaron (límite por búsqueda).")
        if (r.homonyms.isNotEmpty()) add("Hay varias personas con este nombre en ${r.homonyms.joinToString(", ")}: se indica de cuál es cada obra.")
        add("Puede haber más obras en sitios que no se consultaron.")
    }
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().testTag(PERSON_COVERAGE_TAG)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            lines.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun WorkRow(title: String, cover: String?, subtitle: String?, badge: String?, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(width = 48.dp, height = 68.dp).clip(RoundedCornerShape(8.dp))) {
            Surface(color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxSize()) {}
            if (cover != null) AsyncImage(model = cover, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3)
            }
            if (badge != null) Text(badge, style = MaterialTheme.typography.labelSmall)
        }
    }
}

internal fun roleText(role: CreditRole): String? = when (role) {
    CreditRole.STORY -> "Historia"
    CreditRole.ART -> "Arte"
    CreditRole.STORY_ART -> "Historia y arte"
    CreditRole.UNKNOWN -> null
}
