package com.mangamanhwa.app.ui.detail

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.mangamanhwa.app.data.mal.MalCandidate
import com.mangamanhwa.app.data.mal.MalEntry
import com.mangamanhwa.app.data.mal.MalRefs
import com.mangamanhwa.app.data.mal.MalSearchMode
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import com.mangamanhwa.app.data.works.TitleQueries
import com.mangamanhwa.app.data.mal.MalLinkEntity

/** "MyAnimeList: vinculada con …" en la ficha; al tocarla se puede elegir otra obra. */
@Composable
internal fun MalRow(link: MalLinkEntity?, showScore: Boolean = true, onClick: () -> Unit) {
    val text = when {
        link == null -> "MyAnimeList: se vinculará sola al sincronizar · Vincular ahora"
        link.malId == 0 && link.proposedMalId > 0 -> "MyAnimeList: por confirmar «${link.malTitle}» · Revisar"
        link.malId == 0 -> "MyAnimeList: no se encontró · Vincular a mano"
        link.syncedStatus == null && !link.dirty -> "MyAnimeList: ${link.malTitle} · vinculada (no consta aún en tu lista)"
        else -> "MyAnimeList: ${link.malTitle}" +
            (if (link.malChaptersRead > 0) " · ${link.malChaptersRead} caps. leídos" else "") +
            (if (showScore && link.malScore > 0) " · tu nota: ${link.malScore}/10" else "")
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 10.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Icon(Icons.Outlined.Link, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(text, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * La obra se parece a una entrada de MyAnimeList, pero la coincidencia es dudosa (varias con el mismo
 * título, u otro tipo de obra): no se envía nada hasta que el usuario diga si es esa.
 */
@Composable
internal fun MalProposal(link: MalLinkEntity, onConfirm: () -> Unit, onReject: () -> Unit, onChoose: () -> Unit, onLater: () -> Unit, error: String? = null) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp).testTag(MAL_PROPOSAL_TAG),
    ) {
        Column(Modifier.padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 4.dp)) {
            Text(
                "¿Es «${link.malTitle}» (nº ${link.proposedMalId}) en MyAnimeList?",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Text(
                "Hay más de una obra parecida. No se enviará nada a tu lista hasta que lo confirmes; si dices que sí, se añade a tu lista de MyAnimeList con tu estado de Shiori. " +
                    "La propuesta se queda aquí y en el panel de MyAnimeList hasta que respondas.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            // Si confirmar o rechazar falla (sin conexión, la propuesta cambió), se dice aquí mismo.
            error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 6.dp)) }
            // M4.4 §7.1: cuatro respuestas, en dos filas (en un móvil estrecho no caben en una).
            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = onReject) { Text("No es esta") }
                TextButton(onClick = onConfirm) { Text("Sí, vincular") }
            }
            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = onLater) { Text("Revisar después") }
                TextButton(onClick = onChoose) { Text("Elegir otra") }
            }
        }
    }
}

internal const val MAL_PROPOSAL_TAG = "mal-proposal"
internal const val MAL_RESEARCH_TAG = "mal-research"
internal const val MAL_NOTICE_TAG = "mal-notice"
internal const val MAL_DIAGNOSIS_TAG = "mal-diagnosis"
internal const val MAL_CONFLICT_TAG = "mal-conflict"
internal const val MAL_MOVE_TAG = "mal-move"
internal const val MAL_MOVE_CONFIRM_TAG = "mal-move-confirm"
internal const val MAL_RELINK_TAG = "mal-relink"
internal const val MAL_CHIPS_TAG = "mal-chips"

/**
 * Vincular o cambiar una vinculación: siempre se pregunta antes (M5.1 §4.2: también la primera vez), con la obra elegida
 * a la vista y la opción de abrirla en MyAnimeList. [current]: la vinculación que hay ahora, o null si no hay ninguna.
 */
@Composable
internal fun MalRelinkDialog(current: String?, next: MalEntry, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag(MAL_RELINK_TAG),
        title = { Text(if (current == null) "¿Vincular con esta obra?" else "¿Cambiar la vinculación?") },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(
                        model = next.coverUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(48.dp, 68.dp).clip(RoundedCornerShape(6.dp)),
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(next.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(next.altTitles.firstOrNull(), next.numChapters.takeIf { it > 0 }?.let { "$it caps." }, "nº ${next.id}").joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                TextButton(onClick = { runCatching { uri.openUri("https://myanimelist.net/manga/${next.id}") } }) { Text("Abrir en MyAnimeList") }
                Text(
                    (if (current == null) "Quedará vinculada y se usarán sus datos. "
                    else "Ahora está vinculada con «$current». Pasará a estar vinculada con esta y se usarán sus datos. ") +
                        "No cambia tu fuente de lectura, tu progreso ni tus descargas. Se añade a tu lista de MyAnimeList con tu estado de Shiori" +
                        (if (current == null) "." else "; la anterior sigue en tu lista."),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text(if (current == null) "Vincular" else "Cambiar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

/** Buscar en MyAnimeList y elegir con qué obra se vincula esta. */
@Composable
internal fun MalLinkDialog(
    initialQuery: String,
    results: List<MalCandidate>?,
    searching: Boolean,
    error: String?,
    onSearch: (String, MalSearchMode) -> Unit,
    onPick: (MalEntry, alias: String?) -> Unit,
    onDismiss: () -> Unit,
    /** M4: «Volver a buscar coincidencias» con todos los títulos conocidos (solo en obras sin vincular). */
    onResearch: (() -> Unit)? = null,
    notice: String? = null,
    /** M4.1 §4: ver y copiar el diagnóstico de la búsqueda de esta obra. */
    onDiagnosis: (() -> Unit)? = null,
    /** M4.2 §1.7: el número encontrado ya es de otra obra: qué hacer (nada cambia sin que lo elijas). */
    conflict: com.mangamanhwa.app.data.mal.MalConflict? = null,
    onOpenOther: (() -> Unit)? = null,
    onMoveHere: (() -> Unit)? = null,
    /** M4.3 §11: títulos conocidos de la obra; tocar uno lo busca. */
    chips: List<com.mangamanhwa.app.data.mal.TitleChip> = emptyList(),
) {
    var confirmMove by rememberSaveable { mutableStateOf(false) }
    if (confirmMove && conflict != null && onMoveHere != null) {
        AlertDialog(
            onDismissRequest = { confirmMove = false },
            title = { Text("¿Pasar la vinculación a esta obra?") },
            text = {
                Text(
                    "«${conflict.otherTitle}» dejará de estar vinculada con «${conflict.malTitle.ifBlank { "nº ${conflict.malId}" }}» y esta obra quedará vinculada. " +
                        "La otra conserva su progreso, historial, descargas y todo lo demás. Ahora no se envía nada a MyAnimeList; después esta obra se sincroniza como cualquier otra vinculada.",
                )
            },
            confirmButton = { TextButton(onClick = { confirmMove = false; onMoveHere() }, modifier = Modifier.testTag(MAL_MOVE_CONFIRM_TAG)) { Text("Pasar aquí") } },
            dismissButton = { TextButton(onClick = { confirmMove = false }) { Text("Cancelar") } },
        )
    }
    // M4.3 §11: el título inicial llega cuando se conocen los títulos de la obra (el campo se pone con él).
    var query by rememberSaveable(initialQuery) { mutableStateOf(initialQuery) }
    // Lo último que se buscó (lo que se guardaría como alias).
    var searched by rememberSaveable(initialQuery) { mutableStateOf(initialQuery) }
    var saveAlias by rememberSaveable { mutableStateOf(false) }
    var mode by rememberSaveable { mutableStateOf(MalSearchMode.TITLE) }
    var searchedMode by rememberSaveable { mutableStateOf(MalSearchMode.TITLE) }
    val search = { searched = query; searchedMode = mode; onSearch(query, mode) }
    // Solo un título escrito se puede guardar como otro título de la obra (no un número ni un enlace).
    val canSaveAlias = searchedMode == MalSearchMode.TITLE && MalRefs.link(searched) == null &&
        MalRefs.explicitId(searched) == null && searched.trim().length >= 3 && "://" !in searched &&
        TitleQueries.norm(searched) != TitleQueries.norm(initialQuery) && TitleQueries.norm(searched).length >= 3
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Vincular con MyAnimeList") },
        text = {
            Column {
                if (conflict != null) {
                    androidx.compose.material3.OutlinedCard(Modifier.fillMaxWidth().padding(bottom = 10.dp).testTag(MAL_CONFLICT_TAG)) {
                        Column(Modifier.padding(12.dp)) {
                            Text("Conflicto de vinculación", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "La coincidencia encontrada, «${conflict.malTitle.ifBlank { "nº ${conflict.malId}" }}» (nº ${conflict.malId}), ya está vinculada a «${conflict.otherTitle}»" +
                                    (if (conflict.otherInLibrary) ", que está en tu Biblioteca." else ", que quitaste de la Biblioteca.") +
                                    " Revisa las dos fichas. Si la otra es la misma obra, puedes recuperarla (ábrela y añádela a la Biblioteca) o pasar la vinculación aquí; si no, deja esto como está.",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                            if (onOpenOther != null) TextButton(onClick = onOpenOther) { Text("Ver la ficha de «${conflict.otherTitle}»") }
                            if (onMoveHere != null) TextButton(onClick = { confirmMove = true }, enabled = !searching, modifier = Modifier.testTag(MAL_MOVE_TAG)) { Text("Pasar la vinculación a esta obra") }
                        }
                    }
                }
                if (onResearch != null) {
                    androidx.compose.material3.FilledTonalButton(
                        onClick = onResearch,
                        enabled = !searching,
                        modifier = Modifier.fillMaxWidth().testTag(MAL_RESEARCH_TAG),
                    ) { Text("Volver a buscar coincidencias") }
                    Text(
                        "Busca con todos los títulos que Shiori conoce de la obra (también los alternativos). Si la coincidencia es segura se vincula y, con la sincronización automática, se sincroniza con tu lista según tus opciones de MyAnimeList; si hay dudas, eliges tú.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
                    )
                }
                // Título (lo normal), número o enlace: así "86" se busca como título y no como número.
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(bottom = 8.dp).testTag("mal_mode")) {
                    MalSearchMode.entries.forEachIndexed { index, option ->
                        SegmentedButton(
                            selected = mode == option,
                            onClick = {
                                if (mode != option) {
                                    // El título de la ficha no sirve como número ni como enlace.
                                    if (option != MalSearchMode.TITLE && query == initialQuery) query = ""
                                    if (option == MalSearchMode.TITLE && query.isBlank()) query = initialQuery
                                    mode = option
                                }
                            },
                            shape = SegmentedButtonDefaults.itemShape(index, MalSearchMode.entries.size),
                        ) { Text(option.label, maxLines = 1) }
                    }
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    label = { Text(mode.label) },
                    trailingIcon = {
                        IconButton(onClick = search) { Icon(Icons.Outlined.Search, contentDescription = "Buscar") }
                    },
                    keyboardOptions = KeyboardOptions(
                        imeAction = ImeAction.Search,
                        keyboardType = when (mode) {
                            MalSearchMode.ID -> KeyboardType.Number
                            MalSearchMode.LINK -> KeyboardType.Uri
                            MalSearchMode.TITLE -> KeyboardType.Text
                        },
                    ),
                    keyboardActions = KeyboardActions(onSearch = { search() }),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (mode == MalSearchMode.TITLE && chips.size > 1) {
                    androidx.compose.foundation.lazy.LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp).testTag(MAL_CHIPS_TAG),
                    ) {
                        items(chips, key = { it.kind + it.title }) { chip ->
                            androidx.compose.material3.FilterChip(
                                selected = TitleQueries.norm(chip.title) == TitleQueries.norm(searched),
                                onClick = { query = chip.title; search() },
                                enabled = !searching,
                                label = { Text("${chip.kind}: ${chip.title}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                modifier = Modifier.widthIn(max = 260.dp),
                            )
                        }
                    }
                }
                Text(
                    mode.hint + " Nada se vincula solo: toca la obra correcta.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
                if (canSaveAlias && !results.isNullOrEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { saveAlias = !saveAlias }) {
                        Checkbox(checked = saveAlias, onCheckedChange = { saveAlias = it })
                        Text("Guardar «${searched.trim()}» como otro título de esta obra", style = MaterialTheme.typography.bodySmall)
                    }
                }
                Spacer(Modifier.size(8.dp))
                if (notice != null && !searching) {
                    Text(notice, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 6.dp).testTag(MAL_NOTICE_TAG))
                }
                if (onDiagnosis != null && !searching) {
                    TextButton(onClick = onDiagnosis, modifier = Modifier.testTag(MAL_DIAGNOSIS_TAG)) { Text("Ver diagnóstico de la búsqueda") }
                }
                when {
                    searching -> Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(24.dp))
                        Spacer(Modifier.size(12.dp))
                        Text("Buscando coincidencias…", style = MaterialTheme.typography.bodyMedium)
                    }
                    error != null -> Text(error, color = MaterialTheme.colorScheme.error)
                    results != null && results.isEmpty() -> Text(
                        if (searchedMode == MalSearchMode.TITLE && searched.trim().length < 3) {
                            "Sin resultados. MyAnimeList no busca textos de menos de 3 letras: escribe el título completo " +
                                "(por ejemplo «86 Eighty-Six») o busca por su número o su enlace."
                        } else {
                            "Sin resultados. Prueba con el título en inglés o japonés, o busca por su número o su enlace de MyAnimeList."
                        },
                    )
                    results != null && results.isNotEmpty() && !searching -> Text(
                        "Toca la correcta: antes de vincularla la verás y podrás confirmarla.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                when {
                    searching || error != null || results == null || results.isEmpty() -> Unit
                    else -> LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.heightIn(max = 360.dp),
                    ) {
                        items(results, key = { it.entry.id }) { candidate ->
                            val entry = candidate.entry
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onPick(entry, searched.trim().takeIf { canSaveAlias && saveAlias }) }
                                    .padding(4.dp),
                            ) {
                                AsyncImage(
                                    model = entry.coverUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(40.dp, 56.dp).clip(RoundedCornerShape(6.dp)),
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(entry.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    val extra = listOfNotNull(
                                        entry.altTitles.firstOrNull(),
                                        entry.numChapters.takeIf { it > 0 }?.let { "$it caps." },
                                        "nº ${entry.id}",
                                    ).joinToString(" · ")
                                    if (extra.isNotEmpty()) {
                                        Text(
                                            extra,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (candidate.via.isNotEmpty()) {
                                        Text(
                                            candidate.via,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}

internal const val MAL_MANAGE_TAG = "mal_manage"
internal const val MAL_NOT_MINE_TAG = "mal_not_mine"

/**
 * M4.4 §5: «Gestionar vinculación con MyAnimeList». Qué entrada es (portada, títulos y datos de MyAnimeList), por qué se
 * vinculó, abrirla en MyAnimeList, cambiarla por otra o decir «Esta no es mi obra». Tras eso, [notMine] dice qué se retiró y
 * ofrece aparte (con su propia confirmación) quitarla de tu lista de MyAnimeList si pudo llegar a ella.
 */
@Composable
internal fun MalManageDialog(
    link: MalLinkEntity,
    meta: com.mangamanhwa.app.data.mal.MalMetaEntity?,
    reason: String?,
    notMine: com.mangamanhwa.app.data.mal.NotMine?,
    removed: String?,
    error: String?,
    onChange: () -> Unit,
    onNotMine: () -> Unit,
    onRemoveFromList: (Int) -> Unit,
    onSearchAgain: () -> Unit,
    onDismiss: () -> Unit,
) {
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    var confirmNotMine by rememberSaveable { mutableStateOf(false) }
    var confirmRemove by rememberSaveable { mutableStateOf(false) }
    if (notMine != null) {
        val name = notMine.malTitle.ifBlank { "nº ${notMine.malId}" }
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Vinculación retirada") },
            text = {
                Column {
                    Text(
                        "Esta obra ya no está vinculada con «$name» (nº ${notMine.malId}) y no se te volverá a proponer. " +
                            "Tu lectura, la Biblioteca, tus títulos y la portada elegida a mano siguen igual.",
                    )
                    if (notMine.mayBeInList && removed == null) {
                        Text(
                            "«$name» puede seguir en tu lista de MyAnimeList: Shiori no la ha quitado. Puedes quitarla aparte.",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        TextButton(onClick = { confirmRemove = true }) { Text("Quitarla de mi lista de MyAnimeList…") }
                    }
                    removed?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }
                }
            },
            confirmButton = { TextButton(onClick = onSearchAgain) { Text("Buscar la correcta") } },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
        )
        if (confirmRemove) {
            AlertDialog(
                onDismissRequest = { confirmRemove = false },
                title = { Text("¿Quitar «$name» de tu lista de MyAnimeList?") },
                text = { Text("Se borra esa entrada de tu cuenta de MyAnimeList (su estado, capítulos y nota allí). En Shiori no cambia nada.") },
                confirmButton = { TextButton(onClick = { confirmRemove = false; onRemoveFromList(notMine.malId) }) { Text("Quitar de mi lista") } },
                dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Cancelar") } },
            )
        }
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Vinculación con MyAnimeList") },
        text = {
            LazyColumn(Modifier.testTag(MAL_MANAGE_TAG)) {
                item {
                    Row {
                        meta?.picture?.let { pic ->
                            AsyncImage(
                                model = pic,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.width(64.dp).heightIn(min = 90.dp, max = 90.dp).clip(RoundedCornerShape(8.dp)),
                            )
                            Spacer(Modifier.width(12.dp))
                        }
                        Column {
                            Text(meta?.title ?: link.malTitle, style = MaterialTheme.typography.titleSmall)
                            Text("nº ${link.malId}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            val facts = listOfNotNull(
                                meta?.mediaType?.replace('_', ' '),
                                meta?.numChapters?.takeIf { it > 0 }?.let { "$it caps." },
                                meta?.authorList?.takeIf { it.isNotEmpty() }?.joinToString(", "),
                            )
                            if (facts.isNotEmpty()) Text(facts.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                meta?.altTitleList?.takeIf { it.isNotEmpty() }?.let { alts ->
                    item { Text("También: " + alts.take(8).joinToString(" · "), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }
                }
                reason?.let { item { Text("Por qué: $it", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) } }
                error?.let { item { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) } }
                item {
                    Column(Modifier.padding(top = 8.dp)) {
                        TextButton(onClick = { runCatching { uri.openUri("https://myanimelist.net/manga/${link.malId}") } }) { Text("Abrir en MyAnimeList") }
                        TextButton(onClick = onChange) { Text("Cambiar por otra") }
                        TextButton(onClick = { confirmNotMine = true }, modifier = Modifier.testTag(MAL_NOT_MINE_TAG)) {
                            Text("Esta no es mi obra", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
    if (confirmNotMine) {
        AlertDialog(
            onDismissRequest = { confirmNotMine = false },
            title = { Text("¿Esta no es tu obra?") },
            text = {
                Text(
                    "Shiori dejará de vincularla con «${link.malTitle.ifBlank { "nº ${link.malId}" }}» y no te la volverá a proponer. " +
                        "Se retiran los títulos, autores y datos que venían solo de esa entrada. Tu lectura, la Biblioteca, tus títulos " +
                        "y la portada elegida a mano no cambian. En tu lista de MyAnimeList no se cambia nada.",
                )
            },
            confirmButton = { TextButton(onClick = { confirmNotMine = false; onNotMine() }) { Text("No es mi obra") } },
            dismissButton = { TextButton(onClick = { confirmNotMine = false }) { Text("Cancelar") } },
        )
    }
}
