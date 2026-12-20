package com.mangamanhwa.app.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mangamanhwa.app.data.calendar.PubStatus

/*
 * M3 §8: los filtros que no caben en las dos filas de siempre (géneros, publicación, capítulos pendientes,
 * descargas) van en "Más filtros". Los que están puestos se ven siempre debajo, cada uno con su X, y
 * "Quitar filtros" los quita todos de una vez (la búsqueda y el orden se quedan).
 */

/** "Más filtros (N)", "Quitar filtros" y los filtros puestos, cada uno con su X. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MoreFiltersRow(
    filters: LibraryFilters,
    onOpen: () -> Unit,
    onClear: () -> Unit,
    onGenre: (String, Boolean) -> Unit,
    onPub: (PubStatus?) -> Unit,
    onPending: (PendingFilter) -> Unit,
    onDownloads: (DownloadFilter) -> Unit,
    onRating: (RatingFilter) -> Unit = {},
    onRemovePerson: (String) -> Unit = {},
) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = onOpen, modifier = Modifier.testTag(MORE_FILTERS_TAG)) {
                Icon(Icons.Filled.FilterList, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (filters.extraCount > 0) "Más filtros (${filters.extraCount})" else "Más filtros")
            }
            Spacer(Modifier.weight(1f))
            if (filters.anyFilter) {
                TextButton(onClick = onClear, modifier = Modifier.testTag(CLEAR_FILTERS_TAG)) { Text("Quitar filtros") }
            }
        }
        val chips = buildList {
            filters.pub?.let { add("Publicación: ${it.label}" to { onPub(null) }) }
            if (filters.pending != PendingFilter.ANY) add(filters.pending.chip to { onPending(PendingFilter.ANY) })
            if (filters.downloads != DownloadFilter.ANY) add(filters.downloads.chip to { onDownloads(DownloadFilter.ANY) })
            if (filters.rating != RatingFilter.ANY) add(filters.rating.chip to { onRating(RatingFilter.ANY) })
            filters.genres.sorted().forEach { genre -> add(genre to { onGenre(genre, false) }) }
            filters.people.forEach { p -> add(p.chip to { onRemovePerson(p.id) }) }
        }
        if (chips.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().testTag(ACTIVE_FILTERS_TAG)) {
                chips.forEach { (label, remove) ->
                    InputChip(
                        selected = true,
                        onClick = remove,
                        label = { Text(label) },
                        trailingIcon = { Icon(Icons.Filled.Close, contentDescription = "Quitar $label", modifier = Modifier.size(18.dp)) },
                    )
                }
            }
        }
    }
}

/** Hoja con los demás filtros, con cuántas obras de la Biblioteca tienen cada opción. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun MoreFiltersSheet(
    filters: LibraryFilters,
    counts: LibraryCounts,
    resultCount: Int,
    onGenre: (String, Boolean) -> Unit,
    onPub: (PubStatus?) -> Unit,
    onPending: (PendingFilter) -> Unit,
    onDownloads: (DownloadFilter) -> Unit,
    onRating: (RatingFilter) -> Unit = {},
    onClear: () -> Unit,
    onDismiss: () -> Unit,
    onPickPerson: () -> Unit = {},
    onRemovePerson: (String) -> Unit = {},
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
      // Los botones de abajo quedan siempre a la vista aunque la lista de filtros sea larga.
      Column(Modifier.fillMaxWidth().navigationBarsPadding().testTag(MORE_FILTERS_SHEET_TAG)) {
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Text("Más filtros", style = MaterialTheme.typography.titleLarge)
            Text(
                "Solo con lo guardado en el teléfono: no se busca nada en internet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Section("Estado de publicación")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice("Cualquiera", filters.pub == null) { onPub(null) }
                PubStatus.entries.filter { (counts.byPub[it] ?: 0) > 0 || it == filters.pub }.forEach { status ->
                    Choice("${status.label} (${counts.byPub[status] ?: 0})", filters.pub == status) { onPub(status) }
                }
            }

            Section("Capítulos pendientes")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PendingFilter.entries.forEach { option ->
                    val label = if (option == PendingFilter.ANY) option.label else "${option.label} (${counts.byPending[option] ?: 0})"
                    Choice(label, filters.pending == option) { onPending(option) }
                }
            }
            Text(
                "Según la numeración de su fuente: del siguiente al tuyo hasta el último que se conoce.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Section("Tu valoración")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RatingFilter.entries.forEach { option ->
                    val label = if (option == RatingFilter.ANY) option.label else "${option.label} (${counts.byRating[option] ?: 0})"
                    Choice(label, filters.rating == option) { onRating(option) }
                }
            }
            Text(
                "Con la valoración principal de cada obra en Shiori (no la de MyAnimeList). «Sin valorar» no cuenta como nota baja.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Section("Descargas")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DownloadFilter.entries.forEach { option ->
                    val label = if (option == DownloadFilter.ANY) option.label else "${option.label} (${counts.byDownloads[option] ?: 0})"
                    Choice(label, filters.downloads == option) { onDownloads(option) }
                }
            }

            // M4: autor o artista. Se elige en una ventana aparte (con su buscador) y aquí se ven los elegidos.
            Section("Autor o artista")
            if (filters.people.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    filters.people.forEach { p ->
                        InputChip(
                            selected = true,
                            onClick = { onRemovePerson(p.id) },
                            label = { Text(p.chip) },
                            trailingIcon = { Icon(Icons.Filled.Close, contentDescription = "Quitar ${p.chip}", modifier = Modifier.size(18.dp)) },
                        )
                    }
                }
                Text(
                    "Se muestran las obras de cualquiera de las personas elegidas.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedButton(onClick = onPickPerson, modifier = Modifier.testTag(PERSON_PICK_TAG)) {
                Text(if (filters.people.isEmpty()) "Elegir autor o artista" else "Añadir otra persona")
            }
            if (counts.withoutCredits > 0) {
                Text(
                    if (counts.withoutCredits == 1) "1 obra no tiene datos de autor guardados: no sale al filtrar por autor (no es que sea de otra persona). Se completan al abrir su ficha."
                    else "${counts.withoutCredits} obras no tienen datos de autor guardados: no salen al filtrar por autor (no es que sean de otra persona). Se completan al abrir su ficha.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag(NO_CREDITS_TAG),
                )
            }

            Section("Géneros")
            if (counts.genres.isEmpty()) {
                Text(
                    "Tus obras aún no tienen géneros guardados.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    "Se muestran las obras que tienen todos los géneros elegidos.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Los elegidos siempre aparecen, aunque ya no los tenga ninguna obra.
                    val shown = counts.genres + filters.genres.filter { g -> counts.genres.none { it.first == g } }.map { it to 0 }
                    shown.forEach { (genre, count) ->
                        val on = genre in filters.genres
                        Choice("$genre ($count)", on) { onGenre(genre, !on) }
                    }
                }
            }

        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 16.dp),
        ) {
            TextButton(onClick = onClear, enabled = filters.anyFilter) { Text("Quitar filtros") }
            Spacer(Modifier.weight(1f))
            Button(onClick = onDismiss) { Text(if (resultCount == 1) "Ver 1 obra" else "Ver $resultCount obras") }
        }
      }
    }
}

@Composable
private fun Section(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        leadingIcon = if (selected) {
            { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
        } else {
            null
        },
    )
}

internal const val MORE_FILTERS_TAG = "more_filters"
internal const val CLEAR_FILTERS_TAG = "clear_filters"
internal const val ACTIVE_FILTERS_TAG = "active_filters"
internal const val MORE_FILTERS_SHEET_TAG = "more_filters_sheet"


internal const val PERSON_PICK_TAG = "filtro-autor"
internal const val NO_CREDITS_TAG = "sin-datos-autor"
internal const val PERSON_ROW_TAG = "persona"

/**
 * M4: elegir un autor o artista de la Biblioteca. Se escribe parte del nombre (sin acentos, en cualquier
 * orden, con o sin guiones) y se elige; si la fuente distingue el papel, se puede pedir solo como autor
 * (historia) o solo como artista (arte). Todo con lo guardado en el teléfono: nada se busca en internet.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PersonPickerDialog(
    index: com.mangamanhwa.app.data.people.PeopleIndex,
    chosen: List<PersonFilter>,
    onPick: (PersonFilter) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf("") }
    val shown = androidx.compose.runtime.remember(index, query) {
        if (query.isBlank()) index.people.sortedByDescending { it.works }.take(30) else index.suggest(query, 30)
    }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Autor o artista") },
        text = {
            Column(Modifier.fillMaxWidth()) {
                androidx.compose.material3.OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    label = { Text("Nombre") },
                    modifier = Modifier.fillMaxWidth().testTag("buscar-persona"),
                )
                Spacer(Modifier.size(8.dp))
                when {
                    index.people.isEmpty() -> Text(
                        "Tus obras aún no tienen autores guardados. Se guardan al abrir sus fichas, al vincularlas con MyAnimeList y al revisar sus datos de publicación.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    shown.isEmpty() -> Text("Nadie de tu Biblioteca se llama así.", style = MaterialTheme.typography.bodyMedium)
                }
                androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                    items(shown.size, key = { shown[it].id }) { i ->
                        val person = shown[i]
                        val already = chosen.firstOrNull { it.id == person.id }
                        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag(PERSON_ROW_TAG)) {
                            Text(person.label, style = MaterialTheme.typography.titleSmall)
                            val roles = person.roles.filter { it != com.mangamanhwa.app.data.people.CreditRole.UNKNOWN }
                                .joinToString(", ") { it.label.lowercase() }.ifEmpty { "papel desconocido" }
                            Text(
                                (if (person.works == 1) "1 obra" else "${person.works} obras") + " · " + roles,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                val scopes = buildList {
                                    add(com.mangamanhwa.app.data.people.RoleScope.ANY)
                                    if (person.roles.any { it.writes }) add(com.mangamanhwa.app.data.people.RoleScope.STORY)
                                    if (person.roles.any { it.draws }) add(com.mangamanhwa.app.data.people.RoleScope.ART)
                                }
                                scopes.forEach { scope ->
                                    FilterChip(
                                        selected = already?.scope == scope,
                                        onClick = { onPick(PersonFilter(person.id, person.name, scope)) },
                                        label = { Text(scope.label) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Listo") } },
    )
}

