package com.mangamanhwa.app.ui.detail

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.mangamanhwa.app.data.calendar.Frequency
import com.mangamanhwa.app.data.calendar.PubStatus
import com.mangamanhwa.app.data.calendar.PublicationDiagnosis
import com.mangamanhwa.app.data.calendar.PublicationPattern
import com.mangamanhwa.app.data.calendar.TrackedWork
import java.time.DayOfWeek
import java.time.LocalDate

/** Resumen de una línea de la publicación de una obra (cabecera de la sección y la ficha). */
fun publicationSummary(work: TrackedWork): String = when {
    // M4: una obra terminada o cancelada sale del Calendario; se dice por qué, no «No se sigue».
    !work.inclusion.included && work.inclusion.level == com.mangamanhwa.app.data.calendar.CheckLevel.TRANSLATION ->
        "${work.pub.label} · se buscan capítulos traducidos"
    !work.inclusion.included && work.pub.ended -> work.pub.label
    !work.inclusion.included -> "No se sigue"
    // Como en el Calendario: estado desconocido pero con ritmo real de capítulos se queda en su día (M4.1 §5: misma etiqueta).
    work.inclusion.review && !work.keepsDay -> "Estado por confirmar"
    work.pub.paused -> work.pub.label
    work.next != null && work.frequency.hasDays && work.days.isNotEmpty() ->
        work.frequency.label + " · " + work.days.sorted().joinToString(", ") { PublicationPattern.dayName(it) } + kindSuffix(work) + confirmSuffix(work)
    work.next != null -> "${work.frequency.label} · ${PublicationDiagnosis.date(work.next)}" + kindSuffix(work) + confirmSuffix(work)
    work.frequency == Frequency.IRREGULAR -> "Sin día fijo"
    else -> "Sin fecha prevista"
}

private fun confirmSuffix(work: TrackedWork): String = if (work.inclusion.review) " · estado por confirmar" else ""

/** «(provisional)», «(estimada)»... según de dónde sale la fecha; nada si es habitual, manual u oficial. */
private fun kindSuffix(work: TrackedWork): String = when (work.kind) {
    com.mangamanhwa.app.data.calendar.ScheduleKind.ESTIMATED -> " (estimada)"
    com.mangamanhwa.app.data.calendar.ScheduleKind.PROVISIONAL -> " (provisional)"
    else -> ""
}

/**
 * Publicación de la obra (Anexo II §12-§18): estado original con su origen, traducción, si la sigue el
 * Calendario y por qué, ritmo con procedencia y confianza, y las correcciones a mano.
 */
@Composable
internal fun PublicationSection(
    work: TrackedWork,
    onSetStatus: (PubStatus?) -> Unit,
    onSetSchedule: (Frequency?, Set<DayOfWeek>, LocalDate?) -> Unit,
    onDiagnose: () -> Unit,
    catalogs: List<com.mangamanhwa.app.data.meta.ExternalMetaEntity> = emptyList(),
    dateSources: List<com.mangamanhwa.app.data.calendar.DateSourceEntity> = emptyList(),
    pendingDateSources: List<String> = emptyList(),
    dateSearch: com.mangamanhwa.app.data.MangaRepository.DateSearchProgress? = null,
    scheduleReview: String? = null,
    onReviewSchedule: () -> Unit = {},
    onSearchOther: () -> Unit = {},
    /** M8: la fila de seguimiento de la obra (fecha de regreso y excepciones de avisos). */
    tracking: com.mangamanhwa.app.data.calendar.WorkTrackingEntity? = null,
    onSetReturnDate: (LocalDate?) -> Unit = {},
    onSetNotices: (com.mangamanhwa.app.data.notices.WorkNoticeMode?, Long?) -> Unit = { _, _ -> },
) {
    var open by rememberSaveable { mutableStateOf(false) }
    var statusDialog by remember { mutableStateOf(false) }
    var scheduleDialog by remember { mutableStateOf(false) }
    var returnDialog by remember { mutableStateOf(false) }
    var noticesDialog by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).testTag("publication"),
    ) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Text("Publicación", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(
                    publicationSummary(work),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 4.dp),
                )
                Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, contentDescription = null)
            }
            AnimatedVisibility(open) {
                Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    // M4.1 §5: qué catálogo decide y cuándo se comprobó.
                    Line(
                        "Estado original",
                        "${work.pub.label} · decide ${work.pubOrigin.label}" +
                            (work.pubCheckedAt?.takeIf { it > 0 }?.let { " · comprobado " + PublicationDiagnosis.date(java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalDate()) } ?: ""),
                    )
                    work.pubNote?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    catalogs.forEach { c ->
                        Text(
                            catalogLine(c),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("publication_catalog"),
                        )
                    }
                    Line("Lectura", work.personal.label)
                    Line("Traducción", work.translation.label + (work.translationDetail?.let { " · $it" } ?: ""))
                    Line(if (work.inclusion.included) "En el Calendario" else "Fuera del Calendario", work.inclusion.reason)
                    Line(
                        "Ritmo",
                        publicationSummary(work).takeIf { work.inclusion.included } ?: work.frequency.label,
                    )
                    Text(
                        "${work.kind.label} · ${work.scheduleOrigin.label} · confianza ${work.confidence.label.lowercase()}. ${work.scheduleReason}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    work.scheduleChange?.let {
                        Text(
                            "Cambio de programación: $it",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("publication_schedule_change"),
                        )
                    }
                    tracking?.returnDate?.let { day ->
                        Line("Regreso anunciado", PublicationDiagnosis.date(LocalDate.ofEpochDay(day)) + " · puesto por ti (no es un dato de catálogo)")
                    }
                    noticeExceptionText(tracking)?.let { Line("Avisos de esta obra", it) }
                    work.altSource?.let { source ->
                        Text(
                            "Encontrado en otra fuente vinculada: capítulo ${work.altChapter?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() } ?: "?"} en $source (la fuente activa no cambia).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { statusDialog = true }, modifier = Modifier.testTag("publication_status")) { Text("Corregir estado") }
                        TextButton(onClick = { scheduleDialog = true }, modifier = Modifier.testTag("publication_schedule")) {
                            Text(if (work.manualSchedule) "Cambiar programación" else "Programar a mano")
                        }
                        if (work.manualSchedule) {
                            TextButton(onClick = { onSetSchedule(null, emptySet(), null) }) { Text("Volver a automático") }
                        }
                        TextButton(onClick = { returnDialog = true }, modifier = Modifier.testTag("publication_return")) {
                            Text(if (tracking?.returnDate != null) "Cambiar fecha de regreso" else "Fecha de regreso anunciada")
                        }
                        TextButton(onClick = { noticesDialog = true }, modifier = Modifier.testTag("publication_notices")) { Text("Avisos de esta obra") }
                    }
                    DateSearchBlock(work, dateSources, pendingDateSources, dateSearch, scheduleReview, onReviewSchedule, onSearchOther)
                    OutlinedButton(onClick = onDiagnose, modifier = Modifier.testTag("publication_diagnose")) {
                        Text("Diagnóstico de publicaciones")
                    }
                }
            }
        }
    }
    if (statusDialog) {
        PubStatusDialog(
            current = work.pub.takeIf { work.pubOrigin == com.mangamanhwa.app.data.calendar.Origin.MANUAL },
            onDismiss = { statusDialog = false },
            onChoose = {
                statusDialog = false
                onSetStatus(it)
            },
        )
    }
    if (returnDialog) {
        ReturnDateDialog(
            current = tracking?.returnDate?.let(LocalDate::ofEpochDay),
            onDismiss = { returnDialog = false },
            onSave = {
                returnDialog = false
                onSetReturnDate(it)
            },
        )
    }
    if (noticesDialog) {
        WorkNoticesDialog(
            tracking = tracking,
            onDismiss = { noticesDialog = false },
            onSave = { mode, muted ->
                noticesDialog = false
                onSetNotices(mode, muted)
            },
        )
    }
    if (scheduleDialog) {
        ScheduleDialog(
            work = work,
            onDismiss = { scheduleDialog = false },
            onSave = { f, d, r ->
                scheduleDialog = false
                onSetSchedule(f, d, r)
            },
        )
    }
}

/**
 * Búsqueda de fechas (revisión de la v1.0.89 §6): qué fuentes se consultaron y qué dieron, cuáles faltan,
 * «Revisar programación» con su progreso y, si ninguna fuente vinculada basta, buscar otras (sin vincularlas).
 */
@Composable
private fun DateSearchBlock(
    work: TrackedWork,
    sources: List<com.mangamanhwa.app.data.calendar.DateSourceEntity>,
    pending: List<String>,
    progress: com.mangamanhwa.app.data.MangaRepository.DateSearchProgress?,
    review: String?,
    onReview: () -> Unit,
    onSearchOther: () -> Unit,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    if (sources.isNotEmpty()) {
        Text("Fechas por fuente", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp))
        sources.forEach { d ->
            val result = com.mangamanhwa.app.data.calendar.DateSourceResult.from(d.result)
            Text(
                "${d.name}: ${result?.label ?: d.result}" + (if (d.dates > 0) " · ${d.dates} con fecha" else "") + (d.note?.let { " · $it" } ?: ""),
                style = MaterialTheme.typography.bodySmall,
                color = if (result?.failed == true) MaterialTheme.colorScheme.error else muted,
                modifier = Modifier.testTag("date_source"),
            )
        }
    }
    if (pending.isNotEmpty()) {
        Text("Sin consultar todavía: ${pending.joinToString(", ")}", style = MaterialTheme.typography.bodySmall, color = muted)
    }
    review?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("schedule_review")) }
    if (progress != null) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            androidx.compose.material3.CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Text(
                "Revisando ${progress.current ?: "fuentes"}…" + if (progress.total > 1) " (${progress.done + 1} de ${progress.total})" else "",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
    val noSchedule = !work.manualSchedule && work.next == null
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = onReview, enabled = progress == null, modifier = Modifier.testTag("publication_review")) {
            Text(if (noSchedule) "Ampliar búsqueda de fechas" else "Revisar programación")
        }
        // Ninguna fuente vinculada da lo necesario: buscar otras (se elige qué hacer; nada se vincula solo).
        if (noSchedule && pending.isEmpty() && sources.none { it.result == com.mangamanhwa.app.data.calendar.DateSourceResult.DATES.name && it.dates >= 4 }) {
            TextButton(onClick = onSearchOther, modifier = Modifier.testTag("publication_search_other")) { Text("Buscar en otras fuentes") }
        }
    }
}

@Composable
private fun Line(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        Text(value, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun ChoiceRow(text: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().selectable(selected, onClick = onClick).padding(vertical = 2.dp),
    ) {
        RadioButton(selected, onClick = null)
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 8.dp))
    }
}

/** Corrección manual del estado de publicación (manda sobre MyAnimeList y la fuente). */
@Composable
internal fun PubStatusDialog(current: PubStatus?, onDismiss: () -> Unit, onChoose: (PubStatus?) -> Unit) {
    var choice by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Estado de publicación") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                Text(
                    "Lo que elijas manda sobre MyAnimeList y la fuente. No cambia tu estado de lectura ni MyAnimeList.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ChoiceRow("Automático (MyAnimeList o la fuente)", choice == null) { choice = null }
                PubStatus.entries.filter { it != PubStatus.UNKNOWN }.forEach { s ->
                    ChoiceRow(s.label, choice == s) { choice = s }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onChoose(choice) }) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

/**
 * Programación a mano (Anexo II §18): frecuencia, días y, si hace falta, fecha de referencia. Manda sobre
 * la detección, pero no prueba que haya salido nada (no avisa por sí sola).
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun ScheduleDialog(work: TrackedWork, onDismiss: () -> Unit, onSave: (Frequency, Set<DayOfWeek>, LocalDate?) -> Unit) {
    var frequency by remember { mutableStateOf(if (work.manualSchedule) work.frequency else Frequency.WEEKLY) }
    var days by remember { mutableStateOf(work.days) }
    var reference by remember { mutableStateOf(LocalDate.now()) }
    val needsDays = frequency == Frequency.WEEKLY || frequency == Frequency.BIWEEKLY
    val needsReference = frequency == Frequency.BIWEEKLY || frequency == Frequency.MONTHLY
    val valid = !needsDays || days.isNotEmpty()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Programación de la obra") },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "Manda sobre la detección automática, pero no prueba que haya salido un capítulo: el aviso solo llega cuando sale de verdad.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Frequency.MANUAL.forEach { f -> ChoiceRow(f.label, frequency == f) { frequency = f } }
                if (needsDays) {
                    Text("Días", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DayOfWeek.entries.forEach { d ->
                            FilterChip(
                                selected = d in days,
                                onClick = { days = if (d in days) days - d else days + d },
                                label = { Text(PublicationPattern.dayName(d).take(3)) },
                            )
                        }
                    }
                }
                if (needsReference) {
                    Text("Fecha de referencia (un día en que salió o saldrá)", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { reference = reference.minusDays(1) }) { Text("−") }
                        Text(PublicationPattern.dayName(reference.dayOfWeek) + " " + PublicationDiagnosis.date(reference))
                        TextButton(onClick = { reference = reference.plusDays(1) }) { Text("+") }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    val chosenDays = when {
                        needsDays -> days
                        else -> emptySet()
                    }
                    onSave(frequency, chosenDays, reference.takeIf { needsReference })
                },
            ) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

/** Una línea por catálogo consultado, con su atribución (MangaUpdates exige citarlo). */
internal fun catalogLine(c: com.mangamanhwa.app.data.meta.ExternalMetaEntity): String {
    val name = com.mangamanhwa.app.data.calendar.Origin.from(c.service).label
    if (c.externalId == null) return "$name: sin datos (${c.error ?: c.matchNote ?: "no consultado"})."
    val identity = when (com.mangamanhwa.app.data.calendar.Confidence.from(c.identity)) {
        com.mangamanhwa.app.data.calendar.Confidence.HIGH -> "identidad confirmada"
        com.mangamanhwa.app.data.calendar.Confidence.MEDIUM -> "identidad probable"
        else -> "identidad dudosa: no se usa"
    }
    val status = com.mangamanhwa.app.data.calendar.PubStatus.from(c.status)?.label ?: "estado no indicado"
    return "$name: $status ($identity" + (c.totalChapters?.let { ", $it capítulos" } ?: "") + "). " +
        if (c.service == com.mangamanhwa.app.data.calendar.Origin.MANGAUPDATES.name) com.mangamanhwa.app.data.meta.MangaUpdatesApi.ATTRIBUTION + "." else ""
}

/** M8 §2.7: cómo avisa esta obra (null = como todas). */
internal fun noticeExceptionText(t: com.mangamanhwa.app.data.calendar.WorkTrackingEntity?, now: Long = System.currentTimeMillis()): String? {
    t ?: return null
    val parts = listOfNotNull(
        com.mangamanhwa.app.data.notices.WorkNoticeMode.from(t.noticeMode)?.label,
        t.mutedUntil?.takeIf { it > now }?.let {
            com.mangamanhwa.app.data.notices.NoticePolicy.blockedReason(com.mangamanhwa.app.data.notices.NoticeKind.CHAPTERS, com.mangamanhwa.app.data.notices.NoticePrefs(), null, it, now)
        },
    )
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

/** M8: fecha de regreso que tú sabes (anuncio de la editorial, por ejemplo). Se marca como puesta por ti. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ReturnDateDialog(current: LocalDate?, onDismiss: () -> Unit, onSave: (LocalDate?) -> Unit) {
    val state = androidx.compose.material3.rememberDatePickerState(
        initialSelectedDateMillis = current?.atStartOfDay(java.time.ZoneOffset.UTC)?.toInstant()?.toEpochMilli(),
    )
    androidx.compose.material3.DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                onSave(state.selectedDateMillis?.let { java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneOffset.UTC).toLocalDate() })
            }) { Text("Guardar") }
        },
        dismissButton = {
            Row {
                if (current != null) TextButton(onClick = { onSave(null) }) { Text("Quitar") }
                TextButton(onClick = onDismiss) { Text("Cancelar") }
            }
        },
    ) {
        androidx.compose.material3.DatePicker(state, title = { Text("Regreso anunciado", Modifier.padding(16.dp)) })
    }
}

/** M8 §2.7: excepción de avisos de la obra y silencio temporal o hasta que la reactives. */
@Composable
private fun WorkNoticesDialog(
    tracking: com.mangamanhwa.app.data.calendar.WorkTrackingEntity?,
    onDismiss: () -> Unit,
    onSave: (com.mangamanhwa.app.data.notices.WorkNoticeMode?, Long?) -> Unit,
) {
    val now = remember { System.currentTimeMillis() }
    var mode by remember { mutableStateOf(com.mangamanhwa.app.data.notices.WorkNoticeMode.from(tracking?.noticeMode)) }
    var muted by remember { mutableStateOf(tracking?.mutedUntil?.takeIf { it > now }) }
    val day = 24 * 3_600_000L
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Avisos de esta obra") },
        text = {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                ChoiceRow("Como el resto (Ajustes)", mode == null) { mode = null }
                com.mangamanhwa.app.data.notices.WorkNoticeMode.entries.forEach { m -> ChoiceRow(m.label, mode == m) { mode = m } }
                Spacer(Modifier.height(8.dp))
                Text("Silenciar", style = MaterialTheme.typography.titleSmall)
                ChoiceRow("No", muted == null) { muted = null }
                ChoiceRow("7 días", muted != null && muted != com.mangamanhwa.app.data.notices.NoticePolicy.MUTED_FOREVER && muted!! <= now + 8 * day) { muted = now + 7 * day }
                ChoiceRow("30 días", muted != null && muted != com.mangamanhwa.app.data.notices.NoticePolicy.MUTED_FOREVER && muted!! > now + 8 * day) { muted = now + 30 * day }
                ChoiceRow("Hasta que lo reactive", muted == com.mangamanhwa.app.data.notices.NoticePolicy.MUTED_FOREVER) {
                    muted = com.mangamanhwa.app.data.notices.NoticePolicy.MUTED_FOREVER
                }
                Text(
                    "Silenciada, todo se sigue comprobando y apuntando en el historial de avisos; solo no sale en Android.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(mode, muted) }) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
