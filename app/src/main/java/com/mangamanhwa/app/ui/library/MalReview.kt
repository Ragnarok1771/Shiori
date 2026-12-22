package com.mangamanhwa.app.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.verticalScroll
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
    /** M4.4 §6: comprobar las vinculaciones que ya existen (no cambia ninguna). */
    val check: StateFlow<com.mangamanhwa.app.data.mal.LinkCheckState> get() = IDLE_CHECK
    fun startCheck(): Boolean = false
    fun cancelCheck() {}
    /** M5 §3.2: con la sincronización automática, lo que se vincula se sincroniza (con tus preferencias). */
    val autoSync: Boolean get() = false
}

private val IDLE_CHECK = kotlinx.coroutines.flow.MutableStateFlow(com.mangamanhwa.app.data.mal.LinkCheckState())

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
    override val check = linkCheck
    override fun startCheck() = startLinkCheck()
    override fun cancelCheck() = cancelLinkCheck()
    override val autoSync get() = this@reviewSource.autoSync
}

const val MAL_REVIEW_CARD_TAG = "mal-review-card"
const val MAL_REVIEW_BUTTON_TAG = "mal-review-button"
const val MAL_REVIEW_PROGRESS_TAG = "mal-review-progress"
const val MAL_REVIEW_SUMMARY_TAG = "mal-review-summary"
const val MAL_REVIEW_LIST_TAG = "mal-revision-lista"
const val MAL_REVIEW_START_TAG = "mal-review-start"
const val MAL_CHECK_START_TAG = "mal-check-start"
const val MAL_REVIEW_SYNC_NOTE_TAG = "mal-review-sync-note"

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
        review.running -> ", búsqueda de coincidencias en curso"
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
    var showCheck by remember { mutableStateOf(false) }
    var diagnosis by remember { mutableStateOf<String?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag(MAL_REVIEW_CARD_TAG),
        title = { Text("MyAnimeList") },
        text = {
            // Con las dos operaciones (M5 §3.1) no cabe en un móvil pequeño: se desplaza en vez de cortar los últimos botones.
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${counts.total} obras en la Biblioteca · ${counts.linked} vinculadas · ${counts.unlinked} sin vincular" +
                    if (counts.toConfirm > 0) " · ${counts.toConfirm} por elegir" else "")
                // M4.4 §9: el resto, plegado (un solo resumen arriba).
                var details by remember { mutableStateOf(false) }
                TextButton(onClick = { details = !details }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (details) "▾ Menos detalles" else "▸ Más detalles")
                }
                if (details) Text(countsDetailText(counts, System.currentTimeMillis()), style = MaterialTheme.typography.bodySmall)
                // M5 §3.1: dos operaciones distintas, cada una con su grupo de obras y su recuento.
                androidx.compose.material3.HorizontalDivider(Modifier.padding(vertical = 4.dp))
                Text("Buscar coincidencias (${counts.unlinked} ${if (counts.unlinked == 1) "pendiente" else "pendientes"})", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Busca obras de la Biblioteca que todavía no tienen una vinculación con MyAnimeList.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
                } else {
                    source.lastReview()?.let { (at, line) ->
                        Text(
                            "Última búsqueda de coincidencias (${java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(java.util.Date(at))}): $line",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    reviewSyncNote(source.autoSync),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag(MAL_REVIEW_SYNC_NOTE_TAG),
                )
                when {
                    review.running -> FilledTonalButton(onClick = source::cancel, modifier = Modifier.fillMaxWidth()) { Text("Detener la búsqueda") }
                    review.canResume -> {
                        FilledTonalButton(onClick = { source.resume() }, modifier = Modifier.fillMaxWidth()) {
                            Text("Reanudar (faltan ${review.total - review.done})")
                        }
                        TextButton(onClick = { source.dismiss(); source.start() }, modifier = Modifier.fillMaxWidth().testTag(MAL_REVIEW_START_TAG)) { Text("Empezar de nuevo") }
                    }
                    else -> FilledTonalButton(
                        onClick = { source.dismiss(); source.start() },
                        enabled = counts.unlinked > 0 || review.finished,
                        modifier = Modifier.fillMaxWidth().testTag(MAL_REVIEW_START_TAG),
                    ) { Text(if (review.finished) "Buscar coincidencias de nuevo" else "Buscar coincidencias") }
                }
                if (review.finished || review.running) {
                    TextButton(onClick = { showSummary = true }, modifier = Modifier.fillMaxWidth()) { Text("Ver resultados de la búsqueda") }
                }
                LinkCheckBlock(source, counts.linked, onShow = { showCheck = true })
                TextButton(
                    onClick = { scope.launch { diagnosis = source.globalDiagnosis() } },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Diagnóstico para copiar") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
    if (showSummary) {
        MalReviewSummary(review, source.autoSync, onOpen = { showSummary = false; onDismiss(); onOpenManga(it) }, onDismiss = { showSummary = false })
    }
    diagnosis?.let { text ->
        com.mangamanhwa.app.ui.detail.DiagnosisDialog(text, onDismiss = { diagnosis = null }, title = "Diagnóstico de MyAnimeList")
    }
    if (showCheck) {
        val check by source.check.collectAsStateWithLifecycle()
        val open = remember { mutableStateListOf("Para revisar") }
        AlertDialog(
            onDismissRequest = { showCheck = false },
            title = { Text("Comprobación de vinculaciones existentes") },
            text = {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    item { Text(checkSummaryText(check)) }
                    section("Para revisar", check.suspects, open) { showCheck = false; onDismiss(); onOpenManga(it) }
                }
            },
            confirmButton = { TextButton(onClick = { showCheck = false }) { Text("Cerrar") } },
        )
    }
}

/** M4.4 §6: empezar, detener y ver la comprobación de las vinculaciones que ya existen. */
@Composable
private fun LinkCheckBlock(source: MalReviewSource, linked: Int, onShow: () -> Unit) {
    val check by source.check.collectAsStateWithLifecycle()
    androidx.compose.material3.HorizontalDivider(Modifier.padding(vertical = 4.dp))
    Text("Comprobar vinculaciones existentes ($linked ${if (linked == 1) "vinculada" else "vinculadas"})", style = MaterialTheme.typography.titleSmall)
    Text(
        "Analiza posibles vinculaciones incorrectas entre las obras que ya tienen un identificador de MyAnimeList: formato, país, autores, " +
            "títulos, secuelas o el mismo número en dos obras. Revisa todas las vinculadas, sin mirar los filtros de la Biblioteca. " +
            "Nunca cambia una vinculación ni envía nada a tu lista de MyAnimeList.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (check.running) {
        Text(checkSummaryText(check) + (check.current?.let { " · $it" } ?: ""), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (check.total > 0) LinearProgressIndicator(progress = { check.done / check.total.toFloat() }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
        FilledTonalButton(onClick = source::cancelCheck, modifier = Modifier.fillMaxWidth()) { Text("Detener la comprobación") }
    } else {
        if (check.done > 0) Text(checkSummaryText(check), style = MaterialTheme.typography.bodySmall)
        FilledTonalButton(onClick = { source.startCheck() }, enabled = linked > 0, modifier = Modifier.fillMaxWidth().testTag(MAL_CHECK_START_TAG)) {
            Text(if (check.finished || check.cancelled) "Comprobar de nuevo las vinculaciones" else "Comprobar vinculaciones existentes")
        }
    }
    if (check.done > 0) TextButton(onClick = onShow, modifier = Modifier.fillMaxWidth()) { Text("Ver la comprobación (${check.suspects.size} para revisar)") }
}

/** M4.4 §9: lo que no cabe en el resumen: sincronización, lista remota y vinculaciones para revisar. */
internal fun countsDetailText(c: MalLinkCounts, now: Long): String = buildString {
    val fmt = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT)
    appendLine("Por confirmar: ${c.toConfirm}")
    appendLine("Pendientes de sincronizar: ${c.pending}" + if (c.syncErrors > 0) " (${c.syncErrors} con error al enviar)" else "")
    appendLine("Última sincronización: " + if (c.lastSync > 0) fmt.format(java.util.Date(c.lastSync)) else "nunca")
    val remote = when {
        c.lastSync <= 0 -> "sin comprobar (aún no se ha sincronizado)"
        now - c.lastSync > 24 * 3_600_000L -> "${c.inRemoteList} de ${c.linked} (desactualizado: según la sincronización del ${fmt.format(java.util.Date(c.lastSync))})"
        else -> "${c.inRemoteList} de ${c.linked}"
    }
    appendLine("Vinculadas en tu lista de MyAnimeList: $remote")
    append("Vinculaciones para revisar: " + if (c.checked) "${c.needsReview}" else "sin comprobar (usa «Comprobar vinculaciones existentes»)")
}

internal fun checkSummaryText(c: com.mangamanhwa.app.data.mal.LinkCheckState): String = buildString {
    append("Vinculaciones existentes: ${c.done} de ${c.total} comprobadas")
    if (c.suspects.isNotEmpty()) append(" · ${c.suspects.size} para revisar")
    if (c.repaired > 0) append(" · ${c.repaired} " + if (c.repaired == 1) "resto de una vinculación anterior retirado" else "restos de vinculaciones anteriores retirados")
    if (c.online > 0) append(" · ${c.online} por consultar en MyAnimeList")
    if (c.cancelled && !c.running) append(". Detenida: lo comprobado se conserva.")
    else if (c.finished) append(". Ninguna vinculación se ha cambiado.")
}

/** M4.3 §10: el avance («Revisando 3 de 40»; en las pasadas siguientes, cuántas incompletas se repiten). */
internal fun reviewProgressText(r: LinkReviewState): String =
    if (r.round > 1) "Obras sin vincular, pasada ${r.round} (solo las incompletas): ${r.roundDone} de ${r.roundTotal}"
    else "Buscando coincidencias en las obras sin vincular: ${r.done} de ${r.total}"

/**
 * M5 §3.2: qué pasa con tu lista de MyAnimeList al buscar coincidencias (antes decía que nunca se tocaba, pero desde M4.4
 * lo que se vincula se sincroniza si la sincronización automática está activada).
 */
internal fun reviewSyncNote(autoSync: Boolean): String =
    "Solo identifica: no cambia tu fuente, progreso ni descargas. " + if (autoSync) {
        "Con la sincronización automática activada, las obras que se vinculen se sincronizarán con tu lista de MyAnimeList " +
            "según tus preferencias: «Añadir obras nuevas», las obras que quitaste de tu lista, los conflictos y las vinculaciones que rechazaste se respetan."
    } else {
        "La sincronización automática está desactivada: las vinculaciones nuevas se quedan en Shiori hasta que sincronices a mano."
    }

/** Resumen con cifras reales que cuadran: previas + revisadas + sin revisar = total de la Biblioteca. */
internal fun reviewSummaryText(r: LinkReviewState): String = buildString {
    appendLine("Búsqueda de coincidencias (obras sin vincular)")
    appendLine("${r.libraryTotal} obras en la Biblioteca")
    appendLine("${r.libraryTotal - r.total} ya estaban vinculadas (no se buscan)")
    appendLine("${r.done} de ${r.total} sin vincular procesadas:")
    appendLine("  · ${r.linked.size} vinculadas automáticamente")
    appendLine("  · ${r.toConfirm.size} pendientes de que elijas")
    appendLine("  · ${r.notFound.size} sin coincidencias (búsqueda completa)")
    appendLine("  · ${r.incomplete.size} incompletas (se seguirán buscando)")
    appendLine("  · ${r.insufficient.size} con información insuficiente")
    appendLine("  · ${r.conflicts.size} en conflicto con otra obra")
    append("  · ${r.errors.size} con errores de consulta")
    if (r.total > r.done) append("\n${r.total - r.done} sin procesar (búsqueda detenida)")
}

@Composable
private fun MalReviewSummary(review: LinkReviewState, autoSync: Boolean, onOpen: (String) -> Unit, onDismiss: () -> Unit) {
    val syncAfterReview = if (autoSync) "Las vinculadas ahora se sincronizan con tu lista de MyAnimeList según tus preferencias."
    else "Las vinculadas ahora se quedan en Shiori hasta que sincronices (la sincronización automática está desactivada)."
    val open = androidx.compose.runtime.saveable.rememberSaveable(saver = androidx.compose.runtime.saveable.listSaver(
        save = { it.toList() }, restore = { it.toMutableStateList() },
    )) { mutableStateListOf<String>() }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag(MAL_REVIEW_SUMMARY_TAG),
        title = { Text("Búsqueda de coincidencias") },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp).testTag(MAL_REVIEW_LIST_TAG), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                item {
                    Text(reviewSummaryText(review))
                    review.stopped?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp)) }
                    Text(
                        "Solo se identificaron obras: no se cambió tu fuente, progreso, descargas ni colecciones. " + syncAfterReview,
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
