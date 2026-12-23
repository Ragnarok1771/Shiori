package com.mangamanhwa.app.ui.notices

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.mangamanhwa.app.data.local.LibraryEntity
import com.mangamanhwa.app.data.notices.Delivery
import com.mangamanhwa.app.data.notices.Evidence
import com.mangamanhwa.app.data.notices.NoticeCenter
import com.mangamanhwa.app.data.notices.NoticeEntity
import com.mangamanhwa.app.data.notices.NoticeKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Lo que pidió un aviso de Android al tocarlo (M8 §2.11): la app lo atiende esté abierta, en segundo plano o cerrada. */
object NoticeLinks {
    /** El aviso tocado y si se pulsó «Leer». */
    val pending = MutableStateFlow<Pair<String, Boolean>?>(null)
    /** El aviso agrupado: abrir el centro. */
    val openCenter = MutableStateFlow(false)
}

/** La campana del Calendario con los avisos sin leer (M8 §2.6: sin pestaña nueva). */
@Composable
fun NoticeBell(unread: Int, onClick: () -> Unit) {
    val label = if (unread == 0) "Avisos" else "Avisos: $unread sin leer"
    IconButton(onClick = onClick, modifier = Modifier.testTag("notice_bell").semantics { contentDescription = label }) {
        BadgedBox(badge = { if (unread > 0) Badge { Text(if (unread > 99) "99+" else unread.toString()) } }) {
            Icon(Icons.Outlined.Notifications, contentDescription = null)
        }
    }
}

/**
 * M8 §2.6: el centro de avisos. Todo lo que Shiori avisó o habría avisado (también lo que no salió en Android, con el
 * motivo), con filtros por tipo. Borrar un aviso no cambia el progreso ni hace que se vuelva a avisar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoticesScreen(
    center: NoticeCenter,
    library: Flow<List<LibraryEntity>>,
    onBack: () -> Unit,
    onOpen: (NoticeEntity) -> Unit,
) {
    val notices by center.observe().collectAsStateWithLifecycle(emptyList())
    val works by library.collectAsStateWithLifecycle(emptyList())
    val byId = remember(works) { works.associateBy { it.mangaId } }
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    var onlyUnread by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf<NoticeEntity?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val shown = notices.filter { (filter == null || it.kind == filter) && (!onlyUnread || it.readAt == null) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Avisos") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") } },
                actions = {
                    IconButton(onClick = { scope.launch { center.markAllRead() } }, enabled = notices.any { it.readAt == null }) {
                        Icon(Icons.Outlined.DoneAll, "Marcar todos como leídos")
                    }
                    TextButton(onClick = { confirmClear = true }, enabled = shown.isNotEmpty()) { Text("Borrar") }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(selected = onlyUnread, onClick = { onlyUnread = !onlyUnread }, label = { Text("Sin leer") })
                FilterChip(selected = filter == null, onClick = { filter = null }, label = { Text("Todos") })
                NoticeKind.entries.filter { k -> notices.any { it.kind == k.name } }.forEach { k ->
                    FilterChip(selected = filter == k.name, onClick = { filter = if (filter == k.name) null else k.name }, label = { Text(k.short) })
                }
            }
            if (shown.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(
                        if (notices.isEmpty()) "Aún no hay avisos. Aquí quedan todos (también los que no salieron en Android y por qué)."
                        else "No hay avisos con estos filtros.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(Modifier.fillMaxSize().testTag("notice_list")) {
                    items(shown, key = { it.id }) { n ->
                        NoticeRow(n, n.workId?.let(byId::get), onClick = { onOpen(n) }, onMore = { menu = n })
                        HorizontalDivider()
                    }
                }
            }
        }
    }
    menu?.let { n ->
        AlertDialog(
            onDismissRequest = { menu = null },
            title = { Text(n.title) },
            text = { Text(details(n), style = MaterialTheme.typography.bodySmall) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { if (n.readAt == null) center.markRead(listOf(n.id)) else center.markUnread(n.id) }
                    menu = null
                }) { Text(if (n.readAt == null) "Marcar como leído" else "Marcar como no leído") }
            },
            dismissButton = {
                TextButton(onClick = {
                    scope.launch { center.delete(listOf(n.id)) }
                    menu = null
                }) { Text("Borrar") }
            },
        )
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("¿Borrar ${shown.size} avisos?") },
            text = { Text("Solo se quitan del historial: no cambia tu progreso ni se vuelve a avisar de lo mismo.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { center.delete(shown.map { it.id }) }
                    confirmClear = false
                }) { Text("Borrar") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun NoticeRow(n: NoticeEntity, work: LibraryEntity?, onClick: () -> Unit, onMore: () -> Unit) {
    val unread = n.readAt == null
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp).testTag("notice:${n.id}"),
        verticalAlignment = Alignment.Top,
    ) {
        Surface(Modifier.size(width = 44.dp, height = 62.dp).clip(RoundedCornerShape(6.dp)), color = MaterialTheme.colorScheme.surfaceVariant) {
            if (work?.coverUrl != null) AsyncImage(work.coverUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                (n.kindOf?.label ?: "Aviso") + " · " + whenText(n.createdAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(n.title, style = MaterialTheme.typography.titleSmall, fontWeight = if (unread) FontWeight.Bold else FontWeight.Normal)
            Text(n.body, style = MaterialTheme.typography.bodySmall)
            val extra = listOfNotNull(
                Evidence.from(n.evidence)?.label,
                n.origin?.let { "Origen: $it" },
                Delivery.from(n.delivery).takeIf { it != Delivery.POSTED }?.let { d -> d.label + (n.note?.let { ": $it" } ?: "") },
            )
            if (extra.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(extra.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (unread) Badge(Modifier.padding(top = 6.dp).semantics { contentDescription = "Sin leer" })
        IconButton(onClick = onMore) { Icon(Icons.Outlined.MoreVert, "Opciones del aviso") }
    }
}

private val FORMAT = DateTimeFormatter.ofPattern("dd/MM HH:mm")

private fun whenText(at: Long): String = FORMAT.format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()))

private fun details(n: NoticeEntity): String = buildList {
    add(n.body)
    if (n.chapterKeys.isNotEmpty()) add("Capítulos: ${n.chapterKeys.joinToString(", ")}")
    Evidence.from(n.evidence)?.let { add("Dato: ${it.label}") }
    n.origin?.let { add("Origen: $it") }
    add("Fecha: ${whenText(n.createdAt)}")
    val d = Delivery.from(n.delivery)
    add("En Android: ${d.label}" + (n.note?.let { " ($it)" } ?: "") + (n.deliveredAt?.let { " · ${whenText(it)}" } ?: ""))
}.joinToString("\n")
