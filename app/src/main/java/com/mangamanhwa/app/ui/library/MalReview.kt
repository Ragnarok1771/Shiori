package com.mangamanhwa.app.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.toMutableStateList
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mangamanhwa.app.data.mal.LinkReviewState
import com.mangamanhwa.app.data.mal.MalLinkCounts
import com.mangamanhwa.app.data.mal.MalSync
import com.mangamanhwa.app.data.mal.ReviewItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * M4 (complemento): lo que la Biblioteca necesita de MyAnimeList para «Revisar vinculaciones con MyAnimeList».
 * Una interfaz pequeña para poder probar la pantalla sin cuenta real.
 */
interface MalReviewSource {
    /** true solo con una cuenta de MyAnimeList conectada (sin cuenta, el botón no existe). */
    val connected: Flow<Boolean>
    val counts: Flow<MalLinkCounts>
    val state: StateFlow<LinkReviewState>
    fun start(): Boolean
    /** M4.3 §10: sigue una revisión detenida por donde iba. */
    fun resume(): Boolean = start()
    fun cancel()
    fun dismiss()
    /** M4.1: la última revisión (fecha y resultado), aunque se cerrara la app. */
    fun lastReview(): Pair<Long, String>? = null
    /** M4.1 §4: diagnóstico global para copiar (sin datos de la cuenta). */
    suspend fun globalDiagnosis(): String = ""
}

fun MalSync.reviewSource(): MalReviewSource = object : MalReviewSource {
    override val connected: Flow<Boolean> = client.account.map { it != null }
    override val counts: Flow<MalLinkCounts> = observeLinkCounts()
    override val state: StateFlow<LinkReviewState> = linkReview
    override fun start() = startReview()
    override fun resume() = startReview(resume = true)
    override fun cancel() = cancelReview()
    override fun dismiss() = dismissReview()
    override fun lastReview() = this@reviewSource.lastReview()
    override suspend fun globalDiagnosis() = this@reviewSource.globalDiagnosis()
}

const val MAL_REVIEW_CARD_TAG = "mal-review-card"
const val MAL_REVIEW_BUTTON_TAG = "mal-review-button"
const val MAL_REVIEW_PROGRESS_TAG = "mal-review-progress"
const val MAL_REVIEW_SUMMARY_TAG = "mal-review-summary"
const val MAL_REVIEW_LIST_TAG = "mal-revision-lista"
const val MAL_REVIEW_START_TAG = "mal-review-start"

/**
 * M4.2 §3: botón compacto de MyAnimeList arriba a la derecha de la barra de «Biblioteca» (antes, M4.1, junto a la búsqueda; sustituye a la tarjeta grande
 * de M4). Solo existe con una cuenta conectada; la insignia dice cuántas obras esperan que elijas. Abre el panel.
 */
@Composable
internal fun MalReviewButton(source: MalReviewSource, onOpenManga: (String) -> Unit) {
    val connected by source.connected.collectAsStateWithLifecycle(false)
    if (!connected) return
    val counts by source.counts.collectAsStateWithLifecycle(MalLinkCounts())
    val review by source.state.collectAsStateWithLifecycle()
    var panel by remember { mutableStateOf(false) }
    val label = "MyAnimeList: vinculaciones" + when {
        review.running -> ", revisión en curso"
        counts.toConfirm > 0 -> ", ${counts.toConfirm} por elegir"
        else -> ""
    }
    androidx.compose.material3.BadgedBox(
        badge = {
            when {
                review.running -> androidx.compose.material3.Badge()
                counts.toConfirm > 0 -> androidx.compose.material3.Badge { Text("${counts.toConfirm}") }
            }
        },
        modifier = Modifier.padding(end = 8.dp),
    ) {
        androidx.compose.material3.FilledTonalIconButton(
            onClick = { panel = true },
            modifier = Modifier.size(48.dp).testTag(MAL_REVIEW_BUTTON_TAG).semantics { contentDescription = label },
        ) { Text("MAL", style = MaterialTheme.typography.labelMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) }
    }
    if (panel) MalReviewPanel(source, counts, review, onOpenManga, onDismiss = { panel = false })
}

/** El panel del botón: cifras de toda la Biblioteca, la última revisión, empezar/detener, resultados y diagnóstico. */
@Composable
private fun MalReviewPanel(
    source: MalReviewSource,
    counts: MalLinkCounts,
    review: LinkReviewState,
    onOpenManga: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var showSummary by remember { mutableStateOf(false) }
    var diagnosis by remember { mutableStateOf<String?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag(MAL_REVIEW_CARD_TAG),
        title = { Text("MyAnimeList") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${counts.total} obras en la Biblioteca · ${counts.linked} vinculadas · ${counts.unlinked} sin vincular" +
                    if (counts.toConfirm > 0) " · ${counts.toConfirm} por elegir" else "")
                source.lastReview()?.let { (at, line) ->
                    Text(
                        "Última revisión (${java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(java.util.Date(at))}): $line",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                // M4.3 §13: un solo resumen (el de la última revisión, con su fecha): antes salía otra vez debajo.
                if (review.running) {
                    Column(Modifier.testTag(MAL_REVIEW_PROGRESS_TAG)) {
                        Text(
                            reviewProgressText(review) + (review.current?.let { " · $it" } ?: ""),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val (done, total) = if (review.round > 1) review.roundDone to review.roundTotal else review.done to review.total
                        if (total > 0) {
                            LinearProgressIndicator(progress = { done / total.toFloat() }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
                        }
                        review.waitUntil?.let { at ->
                            Text(
                                "MyAnimeList pide esperar: sigue sola a las ${java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(at))}.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Text(
                    "Revisar busca todas las obras sin vincular con todos sus títulos. Solo identifica: no cambia tu fuente, progreso, descargas ni tu lista de MyAnimeList.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                when {
                    review.running -> FilledTonalButton(onClick = source::cancel, modifier = Modifier.fillMaxWidth()) { Text("Detener la revisión") }
                    review.canResume -> {
                        FilledTonalButton(onClick = { source.resume() }, modifier = Modifier.fillMaxWidth()) {
                            Text("Reanudar (faltan ${review.total - review.done})")
                        }
                        TextButton(onClick = { source.dismiss(); source.start() }, modifier = Modifier.fillMaxWidth().testTag(MAL_REVIEW_START_TAG)) { Text("Empezar de nuevo") }
                    }
                    else -> FilledTonalButton(
                        onClick = { source.dismiss(); source.start() },
                        modifier = Modifier.fillMaxWidth().testTag(MAL_REVIEW_START_TAG),
                    ) { Text(if (review.finished) "Revisar de nuevo" else "Revisar vinculaciones") }
                }
                if (review.finished || review.running) {
                    TextButton(onClick = { showSummary = true }, modifier = Modifier.fillMaxWidth()) { Text("Ver resultados") }
                }
                TextButton(
                    onClick = { scope.launch { diagnosis = source.globalDiagnosis() } },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Diagnóstico para copiar") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
    if (showSummary) {
        MalReviewSummary(review, onOpen = { showSummary = false; onDismiss(); onOpenManga(it) }, onDismiss = { showSummary = false })
    }
    diagnosis?.let { text ->
        com.mangamanhwa.app.ui.detail.DiagnosisDialog(text, onDismiss = { diagnosis = null }, title = "Diagnóstico de MyAnimeList")
    }
}

/** M4.3 §10: el avance («Revisando 3 de 40»; en las pasadas siguientes, cuántas incompletas se repiten). */
internal fun reviewProgressText(r: LinkReviewState): String =
    if (r.round > 1) "Pasada ${r.round} (solo las incompletas): ${r.roundDone} de ${r.roundTotal}"
    else "Revisando ${r.done} de ${r.total}"

/** Resumen con cifras reales que cuadran: previas + revisadas + sin revisar = total de la Biblioteca. */
internal fun reviewSummaryText(r: LinkReviewState): String = buildString {
    appendLine("${r.libraryTotal} obras en la Biblioteca")
    appendLine("${r.libraryTotal - r.total} ya estaban vinculadas")
    appendLine("${r.done} revisadas:")
    appendLine("  · ${r.linked.size} vinculadas automáticamente")
    appendLine("  · ${r.toConfirm.size} pendientes de que elijas")
    appendLine("  · ${r.notFound.size} sin coincidencias (búsqueda completa)")
    appendLine("  · ${r.incomplete.size} incompletas (se seguirán buscando)")
    appendLine("  · ${r.insufficient.size} con información insuficiente")
    appendLine("  · ${r.conflicts.size} en conflicto con otra obra")
    append("  · ${r.errors.size} con errores de consulta")
    if (r.total > r.done) append("\n${r.total - r.done} sin revisar (revisión detenida)")
}

@Composable
private fun MalReviewSummary(review: LinkReviewState, onOpen: (String) -> Unit, onDismiss: () -> Unit) {
    val open = androidx.compose.runtime.saveable.rememberSaveable(saver = androidx.compose.runtime.saveable.listSaver(
        save = { it.toList() }, restore = { it.toMutableStateList() },
    )) { mutableStateListOf<String>() }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag(MAL_REVIEW_SUMMARY_TAG),
        title = { Text("Revisión de vinculaciones") },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp).testTag(MAL_REVIEW_LIST_TAG), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                item {
                    Text(reviewSummaryText(review))
                    review.stopped?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp)) }
                    Text(
                        "Solo se identificaron obras: no se cambió tu fuente, progreso, descargas, colecciones ni tu lista de MyAnimeList.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                // M4.3 §13: cada grupo se abre para ver sus obras (toca una para ir a su ficha).
                section("Por confirmar (elige tú)", review.toConfirm, open, onOpen)
                section("Vinculadas ahora", review.linked, open, onOpen)
                section("Reparadas (ya estaban en tu cuenta)", review.repairedItems, open, onOpen)
                section("Sin coincidencias", review.notFound, open, onOpen)
                section("Información insuficiente (vincúlalas a mano)", review.insufficient, open, onOpen)
                section("Incompletas (se seguirán buscando)", review.incomplete, open, onOpen)
                section("En conflicto (ese número ya es de otra obra)", review.conflicts, open, onOpen)
                section("Errores de consulta", review.errors, open, onOpen)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}

private fun androidx.compose.foundation.lazy.LazyListScope.section(
    title: String,
    rows: List<ReviewItem>,
    open: androidx.compose.runtime.snapshots.SnapshotStateList<String>,
    onOpen: (String) -> Unit,
) {
    if (rows.isEmpty()) return
    val expanded = title in open
    item(key = "h:$title") {
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp).clickable { if (expanded) open.remove(title) else open.add(title) }.padding(vertical = 6.dp)
                .semantics { contentDescription = "$title: ${rows.size}. ${if (expanded) "Toca para cerrar" else "Toca para ver las obras"}" },
        ) {
            Text("${if (expanded) "▾" else "▸"} $title (${rows.size})", style = MaterialTheme.typography.titleSmall)
        }
    }
    if (!expanded) return
    items(rows, key = { title + it.workId }) { row ->
        Column(
            Modifier.fillMaxWidth().clickable { onOpen(row.workId) }.padding(vertical = 4.dp)
                .semantics { contentDescription = "${row.title}. ${row.detail}" },
        ) {
            Text(row.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (row.detail.isNotBlank()) {
                Text(row.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
