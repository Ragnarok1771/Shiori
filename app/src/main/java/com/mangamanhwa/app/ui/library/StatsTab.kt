package com.mangamanhwa.app.ui.library

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mangamanhwa.app.ui.components.LoadingBox
import com.mangamanhwa.app.ui.components.statusColor
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val SPANISH = Locale.forLanguageTag("es")
private val FULL_DAY = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM 'de' yyyy", SPANISH)
private val MONTH = DateTimeFormatter.ofPattern("MMM", SPANISH)
private const val WEEKS = 53

const val STATS_PENDING_TAG = "stats-pending"
const val STATS_UP_TO_DATE_TAG = "stats-up-to-date"
const val STATS_UNKNOWN_TAG = "stats-unknown"
const val STATS_DOWNLOADS_TAG = "stats-downloads"
const val STATS_RATED_TAG = "stats-rated"
const val STATS_UNRATED_TAG = "stats-unrated"
const val STATS_SCROLL_TAG = "stats-scroll"
const val STATS_COMPLETED_TAG = "stats-completed"
const val STATS_REVIEWED_TAG = "stats-reviewed"
const val STATS_BOOKMARKED_TAG = "stats-bookmarked"
const val STATS_CHAPTERS_TAG = "stats-chapters"
const val STATS_TIME_TAG = "stats-time"

/**
 * Resumen (M3 §13, M7 §2–3): todo sale de lo guardado en el teléfono. Cada obra cuenta una vez aunque tenga varias
 * fuentes o esté vinculada a MyAnimeList; lo que no se sabe se dice («sin dato», «—»), no se cuenta como 0. Tocar un
 * estado, un formato, un género o los pendientes abre la Biblioteca con ese grupo; lo descargado, Descargas.
 * Arriba, un selector con Resumen, Actividad (periodos, gráficos y clasificaciones) y Objetivos.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun StatsTab(
    viewModel: LibraryViewModel,
    onShowGroup: (LibraryGroup) -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenManga: (String) -> Unit = {},
) {
    val section by viewModel.statsSection.collectAsStateWithLifecycle()
    // M8.1 §1.6: un aviso de objetivo abre esta sección (Objetivos la señala y la quita).
    val goal by LibraryTabs.goal.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(goal) { if (goal != null) viewModel.setStatsSection(StatsSection.GOALS) }
    Column(Modifier.fillMaxSize()) {
        androidx.compose.material3.SingleChoiceSegmentedButtonRow(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp),
        ) {
            StatsSection.entries.forEachIndexed { i, s ->
                SegmentedButton(
                    selected = section == s,
                    onClick = { viewModel.setStatsSection(s) },
                    shape = androidx.compose.material3.SegmentedButtonDefaults.itemShape(i, StatsSection.entries.size),
                    modifier = Modifier.testTag(statsSectionTag(s)),
                ) { Text(s.label, maxLines = 1) }
            }
        }
        when (section) {
            StatsSection.SUMMARY -> SummarySection(viewModel, onShowGroup, onOpenDownloads)
            StatsSection.ACTIVITY -> ActivitySection(viewModel, onOpenManga)
            StatsSection.GOALS -> GoalsSection(viewModel)
        }
    }
}

internal fun statsSectionTag(s: StatsSection) = "stats-section:${s.name}"

@Composable
private fun SummarySection(
    viewModel: LibraryViewModel,
    onShowGroup: (LibraryGroup) -> Unit,
    onOpenDownloads: () -> Unit,
) {
    val stats by viewModel.stats.collectAsStateWithLifecycle()
    val activity by viewModel.activity.collectAsStateWithLifecycle()
    val summary = stats ?: return LoadingBox()
    val a = activity

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .testTag(STATS_SCROLL_TAG)
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
    ) {
        Card("Tu biblioteca · ${plural(summary.totalWorks, "obra", "obras")}") {
            Text(
                "Lo que sabe Shiori de tus obras, sin conexión. Toca un dato para ver esas obras.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            val pending = summary.pending ?: PendingSummary()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile(
                    "Por leer",
                    plural(pending.chapters, "capítulo", "capítulos"),
                    Modifier.weight(1f).testTag(STATS_PENDING_TAG),
                    footnote = "en ${plural(pending.works, "obra", "obras")}",
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    onClick = { onShowGroup(LibraryGroup.Pending(PendingFilter.WITH_PENDING)) },
                )
                StatTile(
                    "Al día",
                    plural(pending.upToDate, "obra", "obras"),
                    Modifier.weight(1f).testTag(STATS_UP_TO_DATE_TAG),
                    footnote = "sin capítulos por leer",
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    onClick = { onShowGroup(LibraryGroup.Pending(PendingFilter.UP_TO_DATE)) },
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile(
                    "Sin dato",
                    plural(pending.unknown, "obra", "obras"),
                    Modifier.weight(1f).testTag(STATS_UNKNOWN_TAG),
                    footnote = "no se sabe su último capítulo",
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    onClick = { onShowGroup(LibraryGroup.Pending(PendingFilter.UNKNOWN)) },
                )
                val downloads = summary.downloads ?: com.mangamanhwa.app.data.DownloadedSummary()
                StatTile(
                    "Descargado",
                    plural(downloads.chapters, "capítulo", "capítulos"),
                    Modifier.weight(1f).testTag(STATS_DOWNLOADS_TAG),
                    footnote = "${plural(downloads.works, "obra", "obras")} · ${com.mangamanhwa.app.ui.downloads.formatSize(downloads.bytes)}",
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    onClick = onOpenDownloads,
                )
            }
            // M3 §13: valoraciones propias (la principal de cada obra). La media es solo de las valoradas.
            val ratings = summary.ratings ?: RatingSummary()
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile(
                    "Valoradas",
                    plural(ratings.rated, "obra", "obras"),
                    Modifier.weight(1f).testTag(STATS_RATED_TAG),
                    footnote = ratings.average?.let { "media: ${com.mangamanhwa.app.data.ratings.formatScore(it)}" } ?: "aún sin media",
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    onClick = { onShowGroup(LibraryGroup.Rating(RatingFilter.RATED)) },
                )
                StatTile(
                    "Sin valorar",
                    plural(ratings.unrated, "obra", "obras"),
                    Modifier.weight(1f).testTag(STATS_UNRATED_TAG),
                    footnote = "no cuentan en la media",
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    onClick = { onShowGroup(LibraryGroup.Rating(RatingFilter.UNRATED)) },
                )
            }
            // M7 §3: terminadas, con reseña y con marcadores o notas (tocar abre esas obras).
            val completed = summary.byStatus.firstOrNull { it.first == com.mangamanhwa.app.data.ReadingStatus.COMPLETED }?.second ?: 0
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile(
                    "Terminadas",
                    plural(completed, "obra", "obras"),
                    Modifier.weight(1f).testTag(STATS_COMPLETED_TAG),
                    footnote = summary.completionRate?.let { "$it % de las que empiezas" } ?: "aún ninguna empezada",
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    onClick = { onShowGroup(LibraryGroup.Status(com.mangamanhwa.app.data.ReadingStatus.COMPLETED)) },
                )
                val reviewed = a?.reviewed.orEmpty()
                StatTile(
                    "Con reseña",
                    plural(reviewed.size, "obra", "obras"),
                    Modifier.weight(1f).testTag(STATS_REVIEWED_TAG),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    onClick = { if (reviewed.isNotEmpty()) onShowGroup(LibraryGroup.Works("Con reseña", reviewed)) },
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val marked = a?.bookmarked.orEmpty()
                StatTile(
                    "Con marcadores",
                    plural(marked.size, "obra", "obras"),
                    Modifier.weight(1f).testTag(STATS_BOOKMARKED_TAG),
                    footnote = "o notas de capítulo",
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    onClick = { if (marked.isNotEmpty()) onShowGroup(LibraryGroup.Works("Con marcadores o notas", marked)) },
                )
                StatTile(
                    "Días con Shiori",
                    summary.daysWithApp?.toString() ?: "—",
                    Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                )
            }
        }

        // M7 §3: lectura real (las importaciones no cuentan como actividad).
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile(
                "Capítulos leídos",
                a?.index?.origins?.total?.toString() ?: "—",
                Modifier.weight(1f).testTag(STATS_CHAPTERS_TAG),
                footnote = "cada uno una vez",
            )
            StatTile(
                "Tiempo leyendo",
                a?.let { formatDuration(it.totalMillis) } ?: "—",
                Modifier.weight(1f).testTag(STATS_TIME_TAG),
                footnote = a?.dailyAverage?.let { "media: ${formatDuration(it)}/día · ${formatDuration(it * 7)}/semana" },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile("Días leyendo", a?.activeDays?.toString() ?: "—", Modifier.weight(1f))
            StatTile(
                "Racha actual",
                a?.let { plural(it.currentStreak, "día", "días") } ?: "—",
                Modifier.weight(1f),
                footnote = a?.let { "Mejor: ${plural(it.bestStreak, "día", "días")}" },
            )
        }

        if (a != null) {
            val o = a.index.origins
            Card("De dónde vienen tus capítulos leídos") {
                Text(
                    "Solo los leídos en el lector son actividad (cuentan en periodos, gráficos y objetivos). " +
                        "Lo marcado a mano, lo importado de MyAnimeList y lo restaurado de una copia cuenta como leído, " +
                        "pero no se sabe cuándo se leyó.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                val max = maxOf(o.reader, o.manual, o.mal, o.restore, o.unknown)
                BarRow("En el lector", o.reader, max, com.mangamanhwa.app.ui.theme.categoryColor(com.mangamanhwa.app.ui.theme.ThemeColor.CHARTS))
                BarRow("A mano", o.manual, max, MaterialTheme.colorScheme.tertiary)
                BarRow("MyAnimeList", o.mal, max, MaterialTheme.colorScheme.secondary)
                BarRow("Copia restaurada", o.restore, max, MaterialTheme.colorScheme.secondary)
                if (o.unknown > 0) BarRow("Sin origen", o.unknown, max, MaterialTheme.colorScheme.outline)
                Spacer(Modifier.height(4.dp))
                val rereads = a.index.rereadsPerWork.values.sum()
                Text(
                    "Relecturas: $rereads" + (a.index.rereadSince?.let { " (desde ${dayLabel(it, a.today).lowercase()})" } ?: "") +
                        " · Sin conexión: ${a.index.offlineReads}" +
                        " · «Sin origen»: anteriores a esta versión.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Card("Por estado · ${plural(summary.totalWorks, "obra", "obras")}") {
            val max = summary.byStatus.maxOfOrNull { it.second } ?: 0
            summary.byStatus.forEach { (status, count) ->
                BarRow(status.label, count, max, statusColor(status)) { onShowGroup(LibraryGroup.Status(status)) }
            }
        }

        if (a != null && a.byPub.isNotEmpty()) {
            Card("Por estado de publicación") {
                val max = a.byPub.maxOf { it.second }
                a.byPub.forEach { (pub, count) ->
                    BarRow(pub.short, count, max, MaterialTheme.colorScheme.secondary) { onShowGroup(LibraryGroup.Pub(pub)) }
                }
            }
        }

        if (summary.byKind.isNotEmpty()) {
            Card("Por formato") {
                val max = summary.byKind.maxOf { it.second }
                summary.byKind.forEach { (kind, count) ->
                    val filter = KindFilter.entries.firstOrNull { it != KindFilter.ALL && it.label == kind }
                    BarRow(kind, count, max, MaterialTheme.colorScheme.tertiary) {
                        filter?.let { onShowGroup(LibraryGroup.Kind(it)) }
                    }
                }
            }
        }

        if (a != null && a.ratedSample > 0) {
            Card("Tus notas · ${plural(a.ratedSample, "obra valorada", "obras valoradas")}") {
                val max = a.ratingDistribution.maxOf { it.second }
                a.ratingDistribution.reversed().forEach { (n, count) ->
                    BarRow("$n", count, max, com.mangamanhwa.app.ui.theme.categoryColor(com.mangamanhwa.app.ui.theme.ThemeColor.CHARTS))
                }
                Text(
                    "Con la valoración principal de cada obra (la parte entera: 7,5 cuenta en el 7). Las sin valorar no aparecen.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Card("Géneros favoritos") {
            if (summary.topGenres.isEmpty()) {
                Text(
                    "Aparecerán cuando tengas obras en la biblioteca (se completan al abrir cada ficha).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                val max = summary.topGenres.maxOf { it.second }
                summary.topGenres.forEach { (genre, count) ->
                    BarRow(genre, count, max, com.mangamanhwa.app.ui.theme.categoryColor(com.mangamanhwa.app.ui.theme.ThemeColor.CHARTS)) { onShowGroup(LibraryGroup.Genre(genre)) }
                }
            }
        }
    }
}

@Composable
internal fun StatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    footnote: String? = null,
    color: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    onClick: (() -> Unit)? = null,
) {
    Surface(
        color = color,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.then(
            if (onClick != null) Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick) else Modifier,
        ),
    ) {
        Column(Modifier.padding(14.dp)) {
            // Hasta dos líneas: un número largo («1.234 capítulos») no se corta.
            Text(
                value,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (footnote != null) {
                Text(footnote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun Card(title: String, content: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
internal fun BarRow(label: String, count: Int, max: Int, color: Color, onClick: (() -> Unit)? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .then(if (onClick != null && count > 0) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 4.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, modifier = Modifier.width(120.dp))
        Box(
            Modifier
                .weight(1f)
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        ) {
            if (count > 0 && max > 0) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(count.toFloat() / max)
                        .clip(RoundedCornerShape(5.dp))
                        .background(color),
                )
            }
        }
        Text(
            count.toString(),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.width(40.dp).padding(start = 8.dp),
        )
    }
}

/**
 * Mapa de actividad del último año: una columna por semana (de lunes a domingo) y un color más intenso
 * cuantos más capítulos se leyeron ese día. Al tocar un día se ve el detalle.
 */
@Composable
internal fun ActivityHeatmap(index: com.mangamanhwa.app.data.stats.ActivityIndex, today: LocalDate) {
    val start = remember(today) { today.minusDays((today.dayOfWeek.value - 1).toLong()).minusWeeks((WEEKS - 1).toLong()) }
    var selected by remember(today) { mutableStateOf(today) }
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val empty = MaterialTheme.colorScheme.surfaceContainerHighest
    val accent = com.mangamanhwa.app.ui.theme.categoryColor(com.mangamanhwa.app.ui.theme.ThemeColor.CHARTS)
    val outline = MaterialTheme.colorScheme.onSurface
    val levels = listOf(empty, accent.copy(alpha = 0.3f), accent.copy(alpha = 0.5f), accent.copy(alpha = 0.75f), accent)

    val cell = 14.dp
    val gap = 3.dp
    val left = 22.dp
    val top = 18.dp
    val scroll = rememberScrollState()
    LaunchedEffect(scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }

    fun levelOf(day: LocalDate): Int {
        val chapters = index.daily.chapters[day] ?: 0
        val time = index.daily.millis[day] ?: 0
        return if (chapters == 0 && time > 0) 1 else activityLevel(chapters)
    }

    Row {
        // Días de la semana fijos a la izquierda.
        Canvas(Modifier.size(width = left, height = top + (cell + gap) * 7)) {
            listOf(0 to "L", 2 to "X", 4 to "V", 6 to "D").forEach { (row, text) ->
                val y = (top + (cell + gap) * row).toPx()
                drawText(textMeasurer, text, Offset(0f, y), style = labelStyle)
            }
        }
        Box(Modifier.horizontalScroll(scroll)) {
            Canvas(
                Modifier
                    .size(width = (cell + gap) * WEEKS, height = top + (cell + gap) * 7)
                    .pointerInput(start) {
                        detectTapGestures { offset ->
                            val step = with(density) { (cell + gap).toPx() }
                            val col = (offset.x / step).toInt()
                            val row = ((offset.y - with(density) { top.toPx() }) / step).toInt()
                            if (col in 0 until WEEKS && row in 0..6 && offset.y >= with(density) { top.toPx() }) {
                                val day = start.plusDays(col * 7L + row)
                                if (!day.isAfter(today)) selected = day
                            }
                        }
                    },
            ) {
                val step = (cell + gap).toPx()
                val size = cell.toPx()
                val topPx = top.toPx()
                var lastMonth = -1
                for (col in 0 until WEEKS) {
                    val weekStart = start.plusDays(col * 7L)
                    // Nombre del mes en la primera semana que empieza en él.
                    if (weekStart.monthValue != lastMonth) {
                        if (col < WEEKS - 2) {
                            drawText(
                                textMeasurer,
                                MONTH.format(weekStart).trimEnd('.'),
                                Offset(col * step, 0f),
                                style = labelStyle,
                            )
                        }
                        lastMonth = weekStart.monthValue
                    }
                    for (row in 0..6) {
                        val day = weekStart.plusDays(row.toLong())
                        if (day.isAfter(today)) continue
                        val topLeft = Offset(col * step, topPx + row * step)
                        drawRoundRect(
                            color = levels[levelOf(day)],
                            topLeft = topLeft,
                            size = Size(size, size),
                            cornerRadius = CornerRadius(3.dp.toPx()),
                        )
                        if (day == selected) {
                            drawRoundRect(
                                color = outline,
                                topLeft = topLeft,
                                size = Size(size, size),
                                cornerRadius = CornerRadius(3.dp.toPx()),
                                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5.dp.toPx()),
                            )
                        }
                    }
                }
            }
        }
    }

    Spacer(Modifier.height(8.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        val chapters = index.daily.chapters[selected] ?: 0
        val time = index.daily.millis[selected] ?: 0
        val rereads = index.rereadsByDay[selected] ?: 0
        val detail = buildString {
            append(FULL_DAY.format(selected).replaceFirstChar { it.uppercase() })
            append(": ")
            append(plural(chapters, "capítulo", "capítulos"))
            if (rereads > 0) append(" (").append(plural(rereads, "relectura", "relecturas")).append(")")
            if (time > 0) append(" · ").append(formatDuration(time))
        }
        Text(detail, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
    Spacer(Modifier.height(6.dp))
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Text("Menos", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(3.dp))
        levels.forEach { color ->
            Box(
                Modifier
                    .size(12.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(color),
            )
        }
        Spacer(Modifier.width(3.dp))
        Text("Más", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

