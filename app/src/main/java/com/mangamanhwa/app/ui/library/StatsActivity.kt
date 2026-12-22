package com.mangamanhwa.app.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mangamanhwa.app.data.stats.Bucket
import com.mangamanhwa.app.data.stats.DayRange
import com.mangamanhwa.app.data.stats.Granularity
import com.mangamanhwa.app.data.stats.Periods
import com.mangamanhwa.app.data.stats.StatsPeriod
import com.mangamanhwa.app.ui.components.LoadingBox
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val ES = Locale.forLanguageTag("es")
private val D_MONTH = DateTimeFormatter.ofPattern("d MMM", ES)
private val D_MONTH_YEAR = DateTimeFormatter.ofPattern("d MMM yyyy", ES)
private val WEEKDAY = DateTimeFormatter.ofPattern("EEEE d MMM yyyy", ES)
private val MONTH_YEAR = DateTimeFormatter.ofPattern("MMMM yyyy", ES)

const val ACTIVITY_SCROLL_TAG = "activity-scroll"
const val ACTIVITY_CHART_TAG = "activity-chart"
internal fun periodTag(p: StatsPeriod) = "period:${p.name}"
internal fun barTag(i: Int) = "activity-bar:$i"

private fun day(d: LocalDate) = D_MONTH_YEAR.format(d).replace(".", "")

/** «21–22 dic 2026», «3 nov – 2 dic 2026», «22 dic 2026». */
internal fun rangeLabel(r: DayRange): String = when {
    r.from == r.to -> day(r.from)
    r.from.year == r.to.year && r.from.month == r.to.month -> "${r.from.dayOfMonth}–${day(r.to)}"
    r.from.year == r.to.year -> "${D_MONTH.format(r.from).replace(".", "")} – ${day(r.to)}"
    else -> "${day(r.from)} – ${day(r.to)}"
}

/** La etiqueta exacta de una barra («Lunes 21 dic 2026», «Semana 14–20 dic 2026», «Diciembre 2026»). */
internal fun bucketLabel(b: Bucket, g: Granularity): String = when (g) {
    Granularity.DAY -> WEEKDAY.format(b.from).replace(".", "").replaceFirstChar { it.uppercase() }
    Granularity.WEEK -> "Semana ${rangeLabel(DayRange(b.from, b.to))}"
    Granularity.MONTH -> MONTH_YEAR.format(b.from).replaceFirstChar { it.uppercase() } +
        if (b.from.dayOfMonth != 1 || b.to != b.to.withDayOfMonth(b.to.lengthOfMonth())) " (${rangeLabel(DayRange(b.from, b.to))})" else ""
}

/**
 * M7 §4–6: un periodo (con su comparación con el anterior equivalente), el gráfico de barras con los valores exactos, el
 * mapa de actividad, las rachas y las clasificaciones. Tocar una obra abre su ficha.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ActivitySection(viewModel: LibraryViewModel, onOpenManga: (String) -> Unit) {
    val activity by viewModel.activity.collectAsStateWithLifecycle()
    val a = activity ?: return LoadingBox()
    var pickRange by remember { mutableStateOf(false) }

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .testTag(ACTIVITY_SCROLL_TAG)
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
    ) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StatsPeriod.entries.forEach { p ->
                FilterChip(
                    selected = a.choice.period == p,
                    onClick = {
                        if (p == StatsPeriod.CUSTOM) pickRange = true
                        else viewModel.setPeriod(a.choice.copy(period = p, granularity = null))
                    },
                    label = { Text(p.label) },
                    modifier = Modifier.testTag(periodTag(p)),
                )
            }
        }
        Text(
            rangeLabel(a.range) + " · " + plural(a.range.days, "día", "días"),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )

        val cmp = a.comparison
        val before = a.before
        val withPercent = cmp != null && !cmp.wholeDay
        fun delta(now: Long, prev: Long?, format: (Long) -> String = { it.toString() }): String? =
            prev?.let { "${Periods.delta(now, it, withPercent, format)} frente al anterior" }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile(
                "Capítulos leídos", a.now.chapters.toString(), Modifier.weight(1f),
                footnote = listOfNotNull(
                    a.now.rereads.takeIf { it > 0 }?.let { plural(it, "relectura", "relecturas") },
                    delta(a.now.chapters.toLong(), before?.chapters?.toLong()),
                ).joinToString(" · ").ifEmpty { null },
            )
            StatTile(
                "Tiempo", formatDuration(a.now.millis), Modifier.weight(1f),
                footnote = listOfNotNull(
                    "media: ${formatDuration(a.now.millis / a.range.days)}/día",
                    delta(a.now.millis, before?.millis) { formatDuration(it) },
                ).joinToString(" · "),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile(
                "Días con actividad", "${a.now.activeDays} de ${a.range.days}", Modifier.weight(1f),
                footnote = delta(a.now.activeDays.toLong(), before?.activeDays?.toLong()),
            )
            StatTile(
                "Obras terminadas", a.now.worksDone.toString(), Modifier.weight(1f),
                footnote = listOfNotNull(
                    plural(a.now.worksRead, "obra leída", "obras leídas"),
                    delta(a.now.worksDone.toLong(), before?.takeIf { a.compareWorksDone }?.worksDone?.toLong()),
                ).joinToString(" · "),
            )
        }
        Text(
            when {
                cmp == null -> "«Todo el historial» no tiene periodo anterior con el que comparar."
                before == null -> "Sin datos guardados de ${rangeLabel(cmp.range)}: no se compara (no sería un 0 real)."
                cmp.wholeDay -> "Comparado con ayer entero (${rangeLabel(cmp.range)}), sin porcentaje: hoy aún no ha terminado."
                else -> "Comparado con ${rangeLabel(cmp.range)}: la misma parte del periodo anterior."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Card(if (a.choice.showTime) "Tiempo leyendo" else "Capítulos leídos") {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(!a.choice.showTime, { viewModel.setPeriod(a.choice.copy(showTime = false)) }, { Text("Capítulos") })
                FilterChip(a.choice.showTime, { viewModel.setPeriod(a.choice.copy(showTime = true)) }, { Text("Tiempo") })
                Spacer(Modifier.width(8.dp))
                Granularity.entries.forEach { g ->
                    FilterChip(a.granularity == g, { viewModel.setPeriod(a.choice.copy(granularity = g)) }, { Text("Por ${g.label.lowercase()}") })
                }
            }
            Spacer(Modifier.height(8.dp))
            BarChart(a.buckets, a.granularity, a.choice.showTime)
        }

        Card("Mapa de actividad") {
            Text(
                "Un cuadro por día del último año: más intenso cuantos más capítulos (relecturas incluidas). " +
                    "Los días con solo tiempo de lectura se ven en el tono más suave.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            ActivityHeatmap(a.index, a.today)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("Racha actual", plural(a.currentStreak, "día", "días"), Modifier.weight(1f), footnote = "días seguidos leyendo")
            StatTile("Mejor racha", plural(a.bestStreak, "día", "días"), Modifier.weight(1f))
        }

        val timeNote = a.index.workTimeSince?.takeIf { it.isAfter(a.range.from) }?.let { "El tiempo por obra se guarda desde el ${day(it)}." }
            ?: if (a.index.workTimeSince == null) "El tiempo por obra se guarda desde esta versión." else null
        Ranking("Más capítulos en el periodo", a.mostChapters, onOpenManga, empty = "Ningún capítulo leído en el lector en este periodo.")
        Ranking("Más tiempo en el periodo", a.mostTime, onOpenManga, note = timeNote, empty = "Sin tiempo registrado por obra en este periodo.")
        Ranking("Actividad más reciente", a.recent, onOpenManga, empty = "Aún no hay lecturas registradas.")
        Ranking(
            "Mejor valoradas",
            a.bestRated,
            onOpenManga,
            note = "Con tu valoración principal · ${plural(a.ratedSample, "obra valorada", "obras valoradas")}; las sin valorar no cuentan.",
            empty = "Aún no has valorado ninguna obra.",
        )
        Ranking("Géneros más leídos en el periodo", a.genresRead, onOpenManga, empty = "Sin capítulos de obras con géneros en este periodo.")
        Ranking(
            "Géneros mejor valorados",
            a.genresRated,
            onOpenManga,
            note = "Media de tus notas en cada género; solo géneros con al menos $MIN_GENRE_SAMPLE obras valoradas (entre paréntesis, cuántas).",
            empty = "Hacen falta al menos $MIN_GENRE_SAMPLE obras valoradas de un mismo género.",
        )
        Ranking("Formatos más leídos en el periodo", a.formatsRead, onOpenManga, empty = "Sin capítulos leídos en este periodo.")
        Text(
            "Las clasificaciones incluyen solo obras de tu biblioteca.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (pickRange) {
        val today = a.today
        val state = rememberDateRangePickerState(
            initialSelectedStartDateMillis = a.choice.custom?.from?.let { it.toEpochDay() * 86_400_000L },
            initialSelectedEndDateMillis = a.choice.custom?.to?.let { it.toEpochDay() * 86_400_000L },
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis / 86_400_000L <= today.toEpochDay()
                override fun isSelectableYear(year: Int) = year <= today.year
            },
        )
        fun date(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
        DatePickerDialog(
            onDismissRequest = { pickRange = false },
            confirmButton = {
                TextButton(
                    enabled = state.selectedStartDateMillis != null,
                    onClick = {
                        val from = date(state.selectedStartDateMillis!!)
                        val to = state.selectedEndDateMillis?.let(::date) ?: from
                        viewModel.setPeriod(a.choice.copy(period = StatsPeriod.CUSTOM, custom = DayRange(from, to), granularity = null))
                        pickRange = false
                    },
                ) { Text("Aceptar") }
            },
            dismissButton = { TextButton(onClick = { pickRange = false }) { Text("Cancelar") } },
        ) {
            DateRangePicker(state, Modifier.weight(1f), title = { Text("Elige el periodo", Modifier.padding(start = 24.dp, top = 16.dp)) })
        }
    }
}

/**
 * Barras sin animación con su valor exacto: tocar una lo enseña debajo, y cada barra tiene su descripción para TalkBack.
 * Si no caben, se desplazan de lado (se abre al final, en lo más reciente).
 */
@Composable
private fun BarChart(buckets: List<Bucket>, g: Granularity, showTime: Boolean) {
    var selected by remember(buckets, showTime) { mutableIntStateOf(buckets.lastIndex) }
    fun value(b: Bucket) = if (showTime) b.millis.toFloat() else b.chapters.toFloat()
    fun text(b: Bucket) = if (showTime) formatDuration(b.millis) else plural(b.chapters, "capítulo", "capítulos")
    val max = buckets.maxOfOrNull { value(it) }?.takeIf { it > 0 } ?: 1f
    val scroll = rememberScrollState()
    LaunchedEffect(scroll.maxValue, buckets.size) { scroll.scrollTo(scroll.maxValue) }
    val wide = buckets.size > 31
    val color = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val outline = MaterialTheme.colorScheme.onSurface

    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(140.dp)
            .testTag(ACTIVITY_CHART_TAG)
            .then(if (wide) Modifier.horizontalScroll(scroll) else Modifier),
    ) {
        buckets.forEachIndexed { i, b ->
            val label = "${bucketLabel(b, g)}: ${text(b)}"
            Box(
                contentAlignment = Alignment.BottomCenter,
                modifier = Modifier
                    .then(if (wide) Modifier.width(10.dp) else Modifier.weight(1f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(3.dp))
                    .background(if (i == selected) track.copy(alpha = 0.9f) else track.copy(alpha = 0.4f))
                    .clickable(role = Role.Button) { selected = i }
                    .semantics {
                        contentDescription = label
                        this.selected = i == selected
                    }
                    .testTag(barTag(i)),
            ) {
                val f = value(b) / max
                if (f > 0f) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(f.coerceAtLeast(0.02f))
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (i == selected) outline else color),
                    )
                }
            }
        }
    }
    Spacer(Modifier.height(6.dp))
    buckets.getOrNull(selected)?.let { b ->
        Text(
            "${bucketLabel(b, g)}: ${plural(b.chapters, "capítulo", "capítulos")} · ${formatDuration(b.millis)}",
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    Text(
        "Máximo: ${if (showTime) formatDuration(max.toLong()) else plural(max.toInt(), "capítulo", "capítulos")} · " +
            "Toca una barra para ver su valor exacto.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun Ranking(title: String, rows: List<RankRow>, onOpenManga: (String) -> Unit, note: String? = null, empty: String) {
    Card(title) {
        if (rows.isEmpty()) {
            Text(empty, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        rows.forEachIndexed { i, r ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (r.workId != null) Modifier.clickable(role = Role.Button) { onOpenManga(r.workId) } else Modifier)
                    .padding(vertical = 6.dp),
            ) {
                Text("${i + 1}.", style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(26.dp))
                Text(r.label, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(
                    r.value + (r.sample?.let { " ($it)" } ?: ""),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
        if (note != null) {
            Spacer(Modifier.height(4.dp))
            Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
