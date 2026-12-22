package com.mangamanhwa.app.ui.library

import com.mangamanhwa.app.data.stats.ActivityData
import com.mangamanhwa.app.data.stats.ActivityIndex
import com.mangamanhwa.app.data.stats.Bucket
import com.mangamanhwa.app.data.stats.Charts
import com.mangamanhwa.app.data.stats.Comparison
import com.mangamanhwa.app.data.stats.DayRange
import com.mangamanhwa.app.data.stats.Granularity
import com.mangamanhwa.app.data.stats.PeriodStats
import com.mangamanhwa.app.data.stats.Periods
import com.mangamanhwa.app.data.stats.StatsPeriod
import java.time.LocalDate
import java.time.ZoneId

/** M7 §2: las tres partes de Biblioteca › Resumen. */
enum class StatsSection(val label: String) { SUMMARY("Resumen"), ACTIVITY("Actividad"), GOALS("Objetivos") }

/** El periodo elegido en «Actividad» (se recuerda mientras la app está abierta). null en [granularity] = la natural. */
data class PeriodChoice(
    val period: StatsPeriod = StatsPeriod.WEEK,
    val custom: DayRange? = null,
    val granularity: Granularity? = null,
    /** El gráfico enseña tiempo en vez de capítulos. */
    val showTime: Boolean = false,
)

/** Una fila de una clasificación: [workId] abre la ficha (null en géneros y formatos). [sample]: cuántas obras cuentan. */
data class RankRow(val label: String, val value: String, val workId: String? = null, val sample: Int? = null)

/** Todo lo que enseñan «Resumen» (la parte de actividad) y «Actividad», calculado de una vez fuera del hilo principal. */
data class ActivityView(
    val today: LocalDate,
    val index: ActivityIndex,
    val choice: PeriodChoice,
    val range: DayRange,
    val now: PeriodStats,
    /** El periodo anterior equivalente; [before] es null si no hay datos guardados de entonces (no se compara con 0). */
    val comparison: Comparison?,
    val before: PeriodStats?,
    /** Las obras terminadas se apuntan desde M7: sin datos del periodo anterior no se comparan. */
    val compareWorksDone: Boolean,
    val granularity: Granularity,
    val buckets: List<Bucket>,
    val currentStreak: Int,
    val bestStreak: Int,
    val activeDays: Int,
    val totalMillis: Long,
    /** Media por día desde el primer día con datos (null si no hay ninguno). */
    val dailyAverage: Long?,
    val mostChapters: List<RankRow>,
    val mostTime: List<RankRow>,
    val recent: List<RankRow>,
    val bestRated: List<RankRow>,
    val ratedSample: Int,
    val genresRead: List<RankRow>,
    val genresRated: List<RankRow>,
    val formatsRead: List<RankRow>,
    /** Notas propias de 1 a 10 (la parte entera de la principal): cuántas obras en cada una. */
    val ratingDistribution: List<Pair<Int, Int>>,
    val reviewed: Set<String>,
    val bookmarked: Set<String>,
    /** Obras por estado real de publicación (las «por confirmar» al final). */
    val byPub: List<Pair<com.mangamanhwa.app.data.calendar.PubStatus, Int>>,
)

internal const val TOP = 5

/** Mínimo de obras valoradas para clasificar un género por su nota (con una sola, la «media» sería esa obra). */
const val MIN_GENRE_SAMPLE = 2

fun buildActivityView(
    data: ActivityData,
    items: List<LibraryItem>,
    choice: PeriodChoice,
    today: LocalDate,
    zone: ZoneId,
): ActivityView {
    val index = ActivityIndex(data, zone)
    val range = Periods.range(choice.period, today, choice.custom, index.firstDay)
    val now = index.period(range.from, range.to)
    val comparison = Periods.previous(choice.period, range)
    val before = comparison?.takeIf { Periods.hasData(it.range, index.firstDay) }?.let { index.period(it.range.from, it.range.to) }
    val granularity = choice.granularity ?: Charts.natural(range)
    val byId = items.associateBy { it.entry.mangaId }
    fun title(id: String) = byId[id]?.entry?.title

    // Rachas: días seguidos con actividad real (capítulos o tiempo). La actual sigue viva si se leyó hoy o ayer.
    val active = (index.daily.chapters.filterValues { it > 0 }.keys + index.daily.millis.keys).toSortedSet()
    var best = 0
    var run = 0
    var previous: LocalDate? = null
    active.forEach { d ->
        run = if (previous?.plusDays(1) == d) run + 1 else 1
        best = maxOf(best, run)
        previous = d
    }
    var current = 0
    var cursor = if (today in active) today else today.minusDays(1)
    while (cursor in active) { current++; cursor = cursor.minusDays(1) }

    val totalMillis = index.daily.millis.values.sum()
    val dailyAverage = index.firstDay?.let { totalMillis / (today.toEpochDay() - it.toEpochDay() + 1).coerceAtLeast(1) }

    val perWork = index.perWorkIn(range.from, range.to).filterKeys { title(it) != null }
    val mostChapters = perWork.entries.filter { it.value.first > 0 }
        .sortedWith(compareByDescending<Map.Entry<String, Pair<Int, Long>>> { it.value.first }.thenBy { title(it.key) })
        .take(TOP).map { RankRow(title(it.key)!!, plural(it.value.first, "capítulo", "capítulos"), it.key) }
    val mostTime = perWork.entries.filter { it.value.second > 0 }
        .sortedWith(compareByDescending<Map.Entry<String, Pair<Int, Long>>> { it.value.second }.thenBy { title(it.key) })
        .take(TOP).map { RankRow(title(it.key)!!, formatDuration(it.value.second), it.key) }
    val lastActivity = HashMap<String, LocalDate>()
    index.readsByWork.forEach { (w, times) -> times.maxOrNull()?.let { lastActivity.merge(w, com.mangamanhwa.app.data.stats.dayOf(it, zone), ::maxOf) } }
    index.timeByWorkDay.forEach { (w, days) -> days.keys.maxOrNull()?.let { lastActivity.merge(w, it, ::maxOf) } }
    val recent = lastActivity.entries.filter { title(it.key) != null }
        .sortedWith(compareByDescending<Map.Entry<String, LocalDate>> { it.value }.thenBy { title(it.key) })
        .take(TOP).map { RankRow(title(it.key)!!, dayLabel(it.value, today), it.key) }

    // Valoraciones (M3): solo las valoradas y con la nota principal; las sin valorar no son un 0.
    val rated = items.filter { it.score != null }
    val bestRated = rated.sortedWith(compareByDescending<LibraryItem> { it.score }.thenBy { it.normTitle })
        .take(TOP).map { RankRow(it.entry.title, com.mangamanhwa.app.data.ratings.formatScore(it.score!!), it.entry.mangaId) }
    val genreScores = HashMap<String, MutableList<Double>>()
    val genreChapters = HashMap<String, Int>()
    val genreLabel = HashMap<String, String>()
    items.forEach { item ->
        cleanGenres(item.entry.genreList).forEach { g ->
            val key = g.lowercase()
            genreLabel.putIfAbsent(key, g)
            item.score?.let { genreScores.getOrPut(key) { ArrayList() } += it }
            perWork[item.entry.mangaId]?.first?.takeIf { it > 0 }?.let { genreChapters.merge(key, it, Int::plus) }
        }
    }
    val genresRead = genreChapters.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        .take(TOP).map { RankRow(genreLabel.getValue(it.key), plural(it.value, "capítulo", "capítulos")) }
    val genresRated = genreScores.entries.filter { it.value.size >= MIN_GENRE_SAMPLE }
        .map { (k, v) -> Triple(k, v.average(), v.size) }
        .sortedWith(compareByDescending<Triple<String, Double, Int>> { it.second }.thenByDescending { it.third }.thenBy { it.first })
        .take(TOP).map { (k, avg, n) -> RankRow(genreLabel.getValue(k), com.mangamanhwa.app.data.ratings.formatScore(Math.round(avg * 100) / 100.0), sample = n) }
    val formatChapters = HashMap<String, Int>()
    perWork.forEach { (w, v) ->
        if (v.first > 0) {
            val label = KindFilter.entries.first { it != KindFilter.ALL && it.accepts(byId[w]?.format) }.label
            formatChapters.merge(label, v.first, Int::plus)
        }
    }
    val formatsRead = formatChapters.entries.sortedByDescending { it.value }.map { RankRow(it.key, plural(it.value, "capítulo", "capítulos")) }
    val distribution = (1..10).map { n -> n to rated.count { it.score!!.toInt().coerceIn(1, 10) == n } }

    return ActivityView(
        today = today,
        index = index,
        choice = choice,
        range = range,
        now = now,
        comparison = comparison,
        before = before,
        compareWorksDone = comparison != null && Periods.hasData(comparison.range, index.trackedSince),
        granularity = granularity,
        buckets = Charts.buckets(index, range, granularity),
        currentStreak = current,
        bestStreak = best,
        activeDays = active.size,
        totalMillis = totalMillis,
        dailyAverage = dailyAverage,
        mostChapters = mostChapters,
        mostTime = mostTime,
        recent = recent,
        bestRated = bestRated,
        ratedSample = rated.size,
        genresRead = genresRead,
        genresRated = genresRated,
        formatsRead = formatsRead,
        ratingDistribution = distribution,
        reviewed = data.reviewed.filterTo(HashSet()) { it in byId },
        bookmarked = data.bookmarked.filterTo(HashSet()) { it in byId },
        byPub = items.groupingBy { it.pub }.eachCount().entries
            .sortedWith(compareBy<Map.Entry<com.mangamanhwa.app.data.calendar.PubStatus, Int>> { it.key == com.mangamanhwa.app.data.calendar.PubStatus.UNKNOWN || it.key == com.mangamanhwa.app.data.calendar.PubStatus.DISPUTED }.thenByDescending { it.value })
            .map { it.key to it.value },
    )
}

internal fun plural(n: Int, one: String, many: String) = if (n == 1) "1 $one" else "$n $many"
