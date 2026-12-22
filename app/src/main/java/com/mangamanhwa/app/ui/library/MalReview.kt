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
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.outlined.Search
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
    /** M5.1 §4.2: las obras sin vincular, con su motivo (para «Buscar coincidencias»). */
    val pending: Flow<List<com.mangamanhwa.app.data.mal.PendingWork>> get() = kotlinx.coroutines.flow.flowOf(emptyList())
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
    override val pending = observePending()
}

const val MAL_REVIEW_CARD_TAG = "mal-review-card"
const val MAL_REVIEW_BUTTON_TAG = "mal-review-button"
const val MAL_REVIEW_PROGRESS_TAG = "mal-review-progress"
const val MAL_REVIEW_SUMMARY_TAG = "mal-review-summary"
const val MAL_REVIEW_LIST_TAG = "mal-revision-lista"
const val MAL_REVIEW_START_TAG = "mal-review-start"
const val MAL_CHECK_START_TAG = "mal-check-start"
const val MAL_REVIEW_SYNC_NOTE_TAG = "mal-review-sync-note"
const val MAL_PENDING_OPEN_TAG = "mal-pending-open"
const val MAL_PENDING_LIST_TAG = "mal-pending-list"

/**
 * M4.2 §3: botón compacto de MyAnimeList arriba a la derecha de la barra de «Biblioteca» (antes, M4.1, junto a la búsqueda; sustituye a la tarjeta grande
 * de M4). Solo existe con una cuenta conectada; la insignia dice cuántas obras esperan que elijas. Abre el panel.
 */
@Composable
internal fun MalReviewButton(
    source: MalReviewSource,
    /** M5.1 §4.2: abrir una obra pendiente con su búsqueda manual de MyAnimeList ya abierta. */
    onSearchManga: (String) -> Unit = {},
    onOpenManga: (String) -> Unit,
) {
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
    if (panel) MalReviewPanel(source, counts, review, onOpenManga, onSearchManga, onDismiss = { panel = false })
}

/**
 * M5.1 §4: el panel del botón: las cifras de toda la Biblioteca y tres operaciones, cada una con su nombre y número,
 * un desplegable cerrado que dice qué hace y su botón debajo, con su propio avance y resultado. Lo demás (sincronización
 * y diagnóstico) va plegado al final.
 */
@Composable
private fun MalReviewPanel(
    source: MalReviewSource,
    counts: MalLinkCounts,
    review: LinkReviewState,
    onOpenManga: (String) -> Unit,
    onSearchManga: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var showSummary by remember { mutableStateOf(false) }
    var showCheck by remember { mutableStateOf(false) }
    var showPending by remember { mutableStateOf(false) }
    var diagnosis by remember { mutableStateOf<String?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val check by source.check.collectAsStateWithLifecycle()
    val small = MaterialTheme.typography.bodySmall
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag(MAL_REVIEW_CARD_TAG),
        title = { Text("MyAnimeList") },
        text = {
            // En un móvil normal caben las tres; con letra grande, se desplaza en vez de cortar.
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "${counts.total} obras · ${counts.linked} vinculadas · ${counts.unlinked} pendientes" +
                        if (counts.toConfirm > 0) " · ${counts.toConfirm} por elegir" else "",
                    style = MaterialTheme.typography.bodyMedium,
                )

                // 1. Vincular automáticamente.
                Operation(
                    title = "Vincular automáticamente (${counts.unlinked})",
                    details = "Busca y vincula las obras pendientes que pueda identificar con seguridad.\n\n" +
                        "Prueba todos los títulos de cada obra (principal, alternativos, originales, internacionales y los de " +
                        "otras fuentes vinculadas) junto con autores, formato y país. Las coincidencias seguras se vinculan; las " +
                        "dudosas quedan por elegir en «Ver resultados». Respeta tus vinculaciones manuales y lo que rechazaste.\n\n" +
                        reviewSyncNote(source.autoSync),
                    detailsTag = MAL_REVIEW_SYNC_NOTE_TAG,
                ) {
                    if (review.running) {
                        Column(Modifier.testTag(MAL_REVIEW_PROGRESS_TAG)) {
                            Text(reviewProgressText(review) + (review.current?.let { " · $it" } ?: ""), style = small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val (done, total) = if (review.round > 1) review.roundDone to review.roundTotal else review.done to review.total
                            if (total > 0) LinearProgressIndicator(progress = { done / total.toFloat() }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
                            review.waitUntil?.let { at ->
                                Text("MyAnimeList pide esperar: sigue sola a las ${java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(at))}.", style = small, color = muted)
                            }
                        }
                    } else {
                        source.lastReview()?.let { (at, line) ->
                            Text(
                                "Última vez (${java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(java.util.Date(at))}): $line",
                                style = small, color = muted, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    when {
                        review.running -> OpButton("Detener", onClick = source::cancel)
                        review.canResume -> {
                            OpButton("Reanudar (faltan ${review.total - review.done})", onClick = { source.resume() })
                            TextButton(onClick = { source.dismiss(); source.start() }, modifier = Modifier.fillMaxWidth().testTag(MAL_REVIEW_START_TAG)) { Text("Empezar de nuevo") }
                        }
                        else -> OpButton(
                            "Vincular automáticamente",
                            enabled = counts.unlinked > 0,
                            tag = MAL_REVIEW_START_TAG,
                            onClick = { source.dismiss(); source.start() },
                        )
                    }
                    if (review.finished || review.running) {
                        TextButton(onClick = { showSummary = true }, modifier = Modifier.fillMaxWidth()) { Text("Ver resultados") }
                    }
                }

                // 2. Buscar coincidencias (a mano, desde un solo sitio).
                Operation(
                    title = "Buscar coincidencias (${counts.unlinked})",
                    details = "Revisa y vincula manualmente las obras pendientes.\n\n" +
                        "Abre la lista de las obras sin vincular con el motivo de cada una. Al tocar una, se abre su búsqueda: por " +
                        "sus títulos conocidos, un texto tuyo, el número o el enlace de MyAnimeList. Antes de vincular ves la obra " +
                        "elegida, puedes abrirla en MyAnimeList y confirmas. Una obra que no esté en MyAnimeList puede quedarse sin vincular.",
                ) {
                    OpButton("Revisar pendientes", enabled = counts.unlinked > 0, tag = MAL_PENDING_OPEN_TAG, onClick = { showPending = true })
                }

                // 3. Comprobar vinculaciones (preventiva).
                Operation(
                    title = "Comprobar vinculaciones (${counts.linked})",
                    details = "Detecta posibles errores en las obras que ya están vinculadas.\n\n" +
                        "Compara formato, autores, país, títulos, novelas frente a adaptaciones, secuelas y precuelas, números repetidos " +
                        "y datos que quedaron de vinculaciones anteriores. Nunca cambia ni quita la vinculación vigente, no quita obras y " +
                        "no envía nada a tu lista de MyAnimeList: cualquier corrección la decides tú desde la ficha.\n\n" +
                        "Por dentro sí limpia restos de vinculaciones anteriores (números antiguos y los títulos que se sabe que venían " +
                        "solo de ellos); si no se sabe de dónde viene un dato, lo conserva.",
                ) {
                    if (check.running) {
                        Text(checkSummaryText(check) + (check.current?.let { " · $it" } ?: ""), style = small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (check.total > 0) LinearProgressIndicator(progress = { check.done / check.total.toFloat() }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
                        OpButton("Detener", onClick = source::cancelCheck)
                    } else {
                        if (check.done > 0) Text(checkSummaryText(check), style = small, color = muted)
                        OpButton("Comprobar vinculaciones", enabled = counts.linked > 0, tag = MAL_CHECK_START_TAG, onClick = { source.startCheck() })
                    }
                    if (check.done > 0) TextButton(onClick = { showCheck = true }, modifier = Modifier.fillMaxWidth()) { Text("Ver la comprobación (${check.suspects.size} para revisar)") }
                }

                androidx.compose.material3.HorizontalDivider(Modifier.padding(vertical = 4.dp))
                Fold("Sincronización y diagnóstico") {
                    Text(countsDetailText(counts, System.currentTimeMillis()), style = small, color = muted)
                    TextButton(onClick = { scope.launch { diagnosis = source.globalDiagnosis() } }, modifier = Modifier.fillMaxWidth()) { Text("Diagnóstico para copiar") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
    if (showSummary) {
        MalReviewSummary(review, source.autoSync, onOpen = { showSummary = false; onDismiss(); onOpenManga(it) }, onDismiss = { showSummary = false })
    }
    if (showPending) {
        PendingDialog(source, onSearch = { id -> showPending = false; onDismiss(); onSearchManga(id) }, onDismiss = { showPending = false })
    }
    diagnosis?.let { text ->
        com.mangamanhwa.app.ui.detail.DiagnosisDialog(text, onDismiss = { diagnosis = null }, title = "Diagnóstico de MyAnimeList")
    }
    if (showCheck) {
        val open = remember { mutableStateListOf("Para revisar") }
        AlertDialog(
            onDismissRequest = { showCheck = false },
            title = { Text("Comprobación de vinculaciones") },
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

/** Una operación del panel: su nombre con el número, «Más detalles» (cerrado al abrir) y debajo su avance y botones. */
@Composable
private fun Operation(title: String, details: String, detailsTag: String? = null, content: @Composable () -> Unit) {
    androidx.compose.material3.HorizontalDivider(Modifier.padding(vertical = 4.dp))
    Text(title, style = MaterialTheme.typography.titleSmall)
    Fold("Más detalles") {
        Text(
            details,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = if (detailsTag != null) Modifier.testTag(detailsTag) else Modifier,
        )
    }
    content()
}

/** Desplegable compacto: «▸ título» cerrado; al tocarlo, «▾ título» y su contenido. */
@Composable
private fun Fold(title: String, content: @Composable () -> Unit) {
    var open by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 40.dp).clickable { open = !open }
            .semantics { contentDescription = "$title. " + if (open) "Abierto: toca para cerrar" else "Cerrado: toca para abrir" },
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        Text(
            (if (open) "▾ " else "▸ ") + title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
    }
    if (open) content()
}

@Composable
private fun OpButton(label: String, enabled: Boolean = true, tag: String? = null, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().let { if (tag != null) it.testTag(tag) else it },
    ) { Text(label) }
}

/**
 * M5.1 §4.2: «Revisar pendientes»: todas las obras sin vincular, con portada, título y por qué siguen así. Tocar una abre
 * su ficha con la búsqueda manual de MyAnimeList (la misma de la ficha: título, número o enlace, con confirmación).
 */
@Composable
private fun PendingDialog(source: MalReviewSource, onSearch: (String) -> Unit, onDismiss: () -> Unit) {
    // null hasta el primer dato: no se dice «0» ni «no queda ninguna» antes de leerlas.
    val loaded by source.pending.collectAsStateWithLifecycle(null)
    val rows = loaded.orEmpty()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (loaded == null) "Obras pendientes" else "Obras pendientes (${rows.size})") },
        text = {
            if (loaded == null) {
                Text("Cargando…")
            } else if (rows.isEmpty()) {
                Text("No queda ninguna obra sin vincular.")
            } else {
                LazyColumn(Modifier.heightIn(max = 440.dp).testTag(MAL_PENDING_LIST_TAG), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(rows, key = { it.workId }) { row ->
                        val why = listOf(row.state.label, row.reason).filter { it.isNotBlank() }.joinToString(" · ")
                        Row(
                            Modifier.fillMaxWidth().clickable { onSearch(row.workId) }.padding(vertical = 4.dp)
                                .semantics(mergeDescendants = true) { contentDescription = "${row.title}. $why. Toca para buscarla en MyAnimeList" },
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        ) {
                            coil3.compose.AsyncImage(
                                model = row.coverUrl,
                                contentDescription = null,
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                modifier = Modifier.size(36.dp, 52.dp).clip(RoundedCornerShape(6.dp)),
                            )
                            Spacer(Modifier.size(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(row.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(why, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            androidx.compose.material3.Icon(
                                androidx.compose.material.icons.Icons.Outlined.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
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
    append("Vinculaciones para revisar: " + if (c.checked) "${c.needsReview}" else "sin comprobar (usa «Comprobar vinculaciones»)")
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
