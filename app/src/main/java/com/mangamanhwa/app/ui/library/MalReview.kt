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
import androidx.compose.runtime.mutableStateOf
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
    fun cancel()
    fun dismiss()
}

fun MalSync.reviewSource(): MalReviewSource = object : MalReviewSource {
    override val connected: Flow<Boolean> = client.account.map { it != null }
    override val counts: Flow<MalLinkCounts> = observeLinkCounts()
    override val state: StateFlow<LinkReviewState> = linkReview
    override fun start() = startReview()
    override fun cancel() = cancelReview()
    override fun dismiss() = dismissReview()
}

const val MAL_REVIEW_CARD_TAG = "mal-review-card"
const val MAL_REVIEW_BUTTON_TAG = "mal-review-button"
const val MAL_REVIEW_PROGRESS_TAG = "mal-review-progress"
const val MAL_REVIEW_SUMMARY_TAG = "mal-review-summary"
const val MAL_REVIEW_LIST_TAG = "mal-revision-lista"

/**
 * La tarjeta de la pestaña Biblioteca: totales de vinculación de TODA la Biblioteca (sin filtros) y el botón
 * «Revisar vinculaciones con MyAnimeList». No se muestra nada si no hay cuenta conectada.
 */
@Composable
internal fun MalReviewCard(source: MalReviewSource, onOpenManga: (String) -> Unit) {
    val connected by source.connected.collectAsStateWithLifecycle(false)
    if (!connected) return
    val counts by source.counts.collectAsStateWithLifecycle(MalLinkCounts())
    val review by source.state.collectAsStateWithLifecycle()
    var showSummary by remember { mutableStateOf(false) }
    if (counts.total == 0 && !review.running && !review.finished) return

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().testTag(MAL_REVIEW_CARD_TAG),
    ) {
        Column(Modifier.padding(12.dp)) {
            val summary = "MyAnimeList: ${counts.total} obras · ${counts.linked} vinculadas · ${counts.unlinked} sin vincular" +
                if (counts.toConfirm > 0) " · ${counts.toConfirm} por confirmar" else ""
            Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.size(8.dp))
            when {
                review.running -> {
                    Column(Modifier.testTag(MAL_REVIEW_PROGRESS_TAG)) {
                        Text(
                            "Revisando ${review.done} de ${review.total}" + (review.current?.let { " · $it" } ?: ""),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (review.total > 0) {
                            LinearProgressIndicator(
                                progress = { review.done / review.total.toFloat() },
                                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            )
                        }
                        Text(
                            "${review.linked.size} vinculadas · ${review.toConfirm.size} dudosas · ${review.notFound.size} no encontradas · ${review.errors.size} errores",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                            TextButton(onClick = source::cancel) { Text("Cancelar") }
                        }
                    }
                }
                review.finished -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { showSummary = true }) { Text("Ver resultado de la revisión") }
                    TextButton(onClick = source::dismiss) { Text("Cerrar") }
                }
                else -> FilledTonalButton(
                    onClick = { source.start() },
                    modifier = Modifier.fillMaxWidth().testTag(MAL_REVIEW_BUTTON_TAG),
                ) { Text("Revisar vinculaciones con MyAnimeList") }
            }
        }
    }
    if (showSummary) {
        MalReviewSummary(review, onOpen = { showSummary = false; onOpenManga(it) }, onDismiss = { showSummary = false })
    }
}

/** Resumen con cifras reales que cuadran: previas + revisadas + sin revisar = total de la Biblioteca. */
internal fun reviewSummaryText(r: LinkReviewState): String = buildString {
    appendLine("${r.libraryTotal} obras en la Biblioteca")
    appendLine("${r.libraryTotal - r.total} ya estaban vinculadas")
    appendLine("${r.done} revisadas:")
    appendLine("  · ${r.linked.size} vinculadas automáticamente")
    appendLine("  · ${r.toConfirm.size} pendientes de confirmación")
    appendLine("  · ${r.notFound.size} sin coincidencias")
    append("  · ${r.errors.size} con errores de consulta")
    if (r.total > r.done) append("\n${r.total - r.done} sin revisar (revisión detenida)")
}

@Composable
private fun MalReviewSummary(review: LinkReviewState, onOpen: (String) -> Unit, onDismiss: () -> Unit) {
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
                section("Por confirmar (toca para abrir la ficha y elegir)", review.toConfirm, onOpen)
                section("Vinculadas", review.linked, onOpen)
                section("No encontradas", review.notFound, onOpen)
                section("Errores de conexión", review.errors, onOpen)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}

private fun androidx.compose.foundation.lazy.LazyListScope.section(title: String, rows: List<ReviewItem>, onOpen: (String) -> Unit) {
    if (rows.isEmpty()) return
    item { Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 10.dp)) }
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
