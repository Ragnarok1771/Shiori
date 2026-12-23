package com.mangamanhwa.app.data.stats

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** M7: lo guardado de la actividad, tal cual sale de la base de datos (unas pocas consultas, ninguna por obra). */
data class ActivityData(
    /** Primeras lecturas en el lector. */
    val reads: List<ReadMoment> = emptyList(),
    val rereads: List<ReadMoment> = emptyList(),
    val worksDone: List<ReadMoment> = emptyList(),
    val completed: List<CompletedRow> = emptyList(),
    val origins: List<OriginEvent> = emptyList(),
    /** Total por día (días desde 1970), también lo anterior a M7. */
    val timeByDay: Map<Long, Long> = emptyMap(),
    val workTime: List<ReadingTimeWorkEntity> = emptyList(),
    val reviewed: Set<String> = emptySet(),
    val bookmarked: Set<String> = emptySet(),
)

/** Capítulos que constan como leídos, cada uno una vez, según de dónde vienen (M7 §9). */
data class Origins(val reader: Int = 0, val manual: Int = 0, val mal: Int = 0, val restore: Int = 0, val unknown: Int = 0) {
    val total: Int get() = reader + manual + mal + restore + unknown
}

/** Lo que pasó en un periodo (solo actividad real; las importaciones no cuentan). */
data class PeriodStats(
    val days: Int = 0,
    val chapters: Int = 0,
    val rereads: Int = 0,
    val millis: Long = 0,
    val activeDays: Int = 0,
    val worksDone: Int = 0,
    val worksRead: Int = 0,
)

/** Todo calculado una vez por cada cambio de datos (fuera del hilo principal). */
class ActivityIndex(data: ActivityData, private val zone: ZoneId) {
    /** Por día: capítulos leídos en el lector (primeras lecturas y relecturas), tiempo y obras terminadas. */
    val daily: DailyActivity
    val rereadsByDay: Map<LocalDate, Int>
    /** Obras con algo leído (capítulos o tiempo) cada día. */
    val worksByDay: Map<LocalDate, Set<String>>
    val origins: Origins
    /** Capítulos leídos de cada obra (todos los orígenes; el mismo capítulo en dos fuentes cuenta una vez). */
    val completedPerWork: Map<String, Int>
    /** Capítulos terminados en el lector de cada obra (primeras lecturas y relecturas) y relecturas solas. */
    val readerPerWork: Map<String, Int>
    val rereadsPerWork: Map<String, Int>
    val timePerWork: Map<String, Long>
    val readsByWork: Map<String, List<Long>>
    /** Tiempo de cada obra por día (desde M7). */
    val timeByWorkDay: Map<String, Map<LocalDate, Long>>
    /** Primer día con algún dato de actividad (para saber si hay datos del periodo anterior). */
    val firstDay: LocalDate?
    /** Desde cuándo hay tiempo por obra y relecturas (M7); null = aún nada. */
    val workTimeSince: LocalDate?
    val rereadSince: LocalDate?
    /**
     * Primer día con algo que solo se registra desde M7 (tiempo por obra, relecturas, obras terminadas, orígenes): antes
     * no se apuntaban las obras terminadas, así que un periodo anterior no se puede comparar en eso.
     */
    val trackedSince: LocalDate?
    /** Lecturas en el lector (primeras y relecturas) de capítulos descargados (desde M7; antes no se sabía). */
    val offlineReads: Int

    init {
        val chapters = HashMap<LocalDate, Int>()
        val rereads = HashMap<LocalDate, Int>()
        val works = HashMap<LocalDate, MutableSet<String>>()
        val readerPerWork = HashMap<String, Int>()
        val rereadsPerWork = HashMap<String, Int>()
        val readsByWork = HashMap<String, MutableList<Long>>()
        data.reads.forEach { r ->
            val d = dayOf(r.at, zone)
            chapters.merge(d, 1, Int::plus)
            works.getOrPut(d) { HashSet() } += r.mangaId
            readerPerWork.merge(r.mangaId, 1, Int::plus)
            readsByWork.getOrPut(r.mangaId) { ArrayList() } += r.at
        }
        data.rereads.forEach { r ->
            val d = dayOf(r.at, zone)
            chapters.merge(d, 1, Int::plus)
            rereads.merge(d, 1, Int::plus)
            works.getOrPut(d) { HashSet() } += r.mangaId
            readerPerWork.merge(r.mangaId, 1, Int::plus)
            rereadsPerWork.merge(r.mangaId, 1, Int::plus)
            readsByWork.getOrPut(r.mangaId) { ArrayList() } += r.at
        }
        val timePerWork = HashMap<String, Long>()
        val timeByWorkDay = HashMap<String, MutableMap<LocalDate, Long>>()
        data.workTime.forEach { t ->
            if (t.millis <= 0) return@forEach
            val d = LocalDate.ofEpochDay(t.day)
            timePerWork.merge(t.mangaId, t.millis, Long::plus)
            timeByWorkDay.getOrPut(t.mangaId) { HashMap() }.merge(d, t.millis, Long::plus)
            works.getOrPut(d) { HashSet() } += t.mangaId
        }
        this.timeByWorkDay = timeByWorkDay
        val done = HashMap<LocalDate, MutableSet<String>>()
        data.worksDone.forEach { done.getOrPut(dayOf(it.at, zone)) { HashSet() } += it.mangaId }
        val millis = data.timeByDay.filterValues { it > 0 }.mapKeys { LocalDate.ofEpochDay(it.key) }
        daily = DailyActivity(
            chapters, millis, done,
            readsAt = (data.reads.map { it.at } + data.rereads.map { it.at }).sorted(),
            doneAt = data.worksDone.map { it.mangaId to it.at },
            zone = zone,
        )
        rereadsByDay = rereads
        worksByDay = works
        this.readerPerWork = readerPerWork
        this.rereadsPerWork = rereadsPerWork
        this.timePerWork = timePerWork
        this.readsByWork = readsByWork

        // El mismo capítulo (obra + número) en dos fuentes cuenta una vez: cambiar de fuente no duplica.
        val firstOrigin = HashMap<String, OriginEvent>()
        data.origins.forEach { e -> if ((firstOrigin[e.chapterId]?.at ?: Long.MAX_VALUE) > e.at) firstOrigin[e.chapterId] = e }
        val groups = HashMap<Pair<String, Any>, Pair<Boolean, OriginEvent?>>()
        data.completed.forEach { c ->
            val key = c.mangaId to (c.chapterNumber?.toDoubleOrNull() ?: c.chapterId)
            val origin = firstOrigin[c.chapterId]
            val prev = groups[key]
            groups[key] = if (prev == null) {
                c.reader to origin
            } else {
                (prev.first || c.reader) to listOfNotNull(prev.second, origin).minByOrNull { it.at }
            }
        }
        var reader = 0; var manual = 0; var mal = 0; var restore = 0; var unknown = 0
        val perWork = HashMap<String, Int>()
        groups.forEach { (key, value) ->
            perWork.merge(key.first, 1, Int::plus)
            when {
                value.first -> reader++
                value.second?.kind == ActivityKind.MANUAL.name -> manual++
                value.second?.kind == ActivityKind.MAL.name -> mal++
                value.second?.kind == ActivityKind.RESTORE.name -> restore++
                else -> unknown++
            }
        }
        origins = Origins(reader, manual, mal, restore, unknown)
        completedPerWork = perWork

        firstDay = (chapters.keys + millis.keys).minOrNull()
        workTimeSince = data.workTime.minOfOrNull { it.day }?.let(LocalDate::ofEpochDay)
        rereadSince = data.rereads.minOfOrNull { it.at }?.let { dayOf(it, zone) }
        trackedSince = listOfNotNull(
            workTimeSince, rereadSince,
            data.worksDone.minOfOrNull { it.at }?.let { dayOf(it, zone) },
            data.origins.minOfOrNull { it.at }?.let { dayOf(it, zone) },
        ).minOrNull()
        offlineReads = data.reads.count { it.offline } + data.rereads.count { it.offline }
    }

    fun period(from: LocalDate, to: LocalDate): PeriodStats {
        var chapters = 0; var rereads = 0; var millis = 0L; var active = 0
        val done = HashSet<String>()
        val read = HashSet<String>()
        var d = from
        while (!d.isAfter(to)) {
            chapters += daily.chapters[d] ?: 0
            rereads += rereadsByDay[d] ?: 0
            millis += daily.millis[d] ?: 0
            if (daily.active(d)) active++
            daily.worksDone[d]?.let(done::addAll)
            worksByDay[d]?.let(read::addAll)
            d = d.plusDays(1)
        }
        return PeriodStats((to.toEpochDay() - from.toEpochDay() + 1).toInt(), chapters, rereads, millis, active, done.size, read.size)
    }

    private fun inRange(d: LocalDate, from: LocalDate, to: LocalDate) = !d.isBefore(from) && !d.isAfter(to)

    /** Capítulos terminados en el lector y tiempo de cada obra entre [from] y [to] (para «actividad reciente»). */
    fun perWorkIn(from: LocalDate, to: LocalDate): Map<String, Pair<Int, Long>> {
        val out = HashMap<String, Pair<Int, Long>>()
        (readsByWork.keys + timeByWorkDay.keys).forEach { work ->
            val n = readsByWork[work].orEmpty().count { inRange(dayOf(it, zone), from, to) }
            val ms = timeByWorkDay[work].orEmpty().entries.sumOf { (d, v) -> if (inRange(d, from, to)) v else 0L }
            if (n > 0 || ms > 0) out[work] = n to ms
        }
        return out
    }

    /** Días en que se leyó [work] (capítulos terminados en el lector o tiempo registrado). */
    fun daysOf(work: String): Set<LocalDate> =
        readsByWork[work].orEmpty().mapTo(HashSet()) { dayOf(it, zone) }.apply { addAll(timeByWorkDay[work].orEmpty().keys) }
}

enum class StatsPeriod(val label: String) {
    TODAY("Hoy"),
    WEEK("Esta semana"),
    MONTH("Este mes"),
    YEAR("Este año"),
    LAST7("Últimos 7 días"),
    LAST30("Últimos 30 días"),
    ALL("Todo el historial"),
    CUSTOM("Personalizado"),
}

data class DayRange(val from: LocalDate, val to: LocalDate) {
    val days: Int get() = (to.toEpochDay() - from.toEpochDay() + 1).toInt()
}

/** El periodo anterior con el que se compara y cómo ([wholeDay]: «hoy» frente a ayer entero, sin porcentaje). */
data class Comparison(val range: DayRange, val wholeDay: Boolean = false)

object Periods {
    fun range(period: StatsPeriod, today: LocalDate, custom: DayRange?, firstDay: LocalDate?): DayRange = when (period) {
        StatsPeriod.TODAY -> DayRange(today, today)
        StatsPeriod.WEEK -> DayRange(today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)), today)
        StatsPeriod.MONTH -> DayRange(today.withDayOfMonth(1), today)
        StatsPeriod.YEAR -> DayRange(today.withDayOfYear(1), today)
        StatsPeriod.LAST7 -> DayRange(today.minusDays(6), today)
        StatsPeriod.LAST30 -> DayRange(today.minusDays(29), today)
        StatsPeriod.ALL -> DayRange(minOf(firstDay ?: today, today), today)
        StatsPeriod.CUSTOM -> custom ?: DayRange(today, today)
    }

    /**
     * El periodo anterior equivalente: la misma parte transcurrida (este mes hasta el día 22 frente al mes anterior hasta
     * el 22). null en «Todo el historial».
     */
    fun previous(period: StatsPeriod, range: DayRange): Comparison? = when (period) {
        StatsPeriod.TODAY -> Comparison(DayRange(range.from.minusDays(1), range.from.minusDays(1)), wholeDay = true)
        StatsPeriod.WEEK -> Comparison(DayRange(range.from.minusWeeks(1), range.to.minusWeeks(1)))
        StatsPeriod.MONTH -> range.from.minusMonths(1).let { Comparison(DayRange(it, minOf(range.to.minusMonths(1), it.with(TemporalAdjusters.lastDayOfMonth())))) }
        StatsPeriod.YEAR -> Comparison(DayRange(range.from.minusYears(1), range.to.minusYears(1)))
        StatsPeriod.ALL -> null
        StatsPeriod.LAST7, StatsPeriod.LAST30, StatsPeriod.CUSTOM ->
            Comparison(DayRange(range.from.minusDays(range.days.toLong()), range.from.minusDays(1)))
    }

    /** Hay datos del periodo anterior: algo guardado en él o antes (si no, compararlo con 0 engañaría). */
    fun hasData(previous: DayRange, firstDay: LocalDate?): Boolean = firstDay != null && !previous.to.isBefore(firstDay)

    /** «+3 (+25 %)», «−2», «igual»; sin porcentaje si el anterior es 0 o es «ayer entero». */
    fun delta(now: Long, before: Long, withPercent: Boolean, format: (Long) -> String = { it.toString() }): String {
        val diff = now - before
        // Una diferencia que no se ve con el formato (menos de un minuto) es «igual».
        if (diff == 0L || format(kotlin.math.abs(diff)) == format(0)) return "igual"
        val sign = if (diff > 0) "+" else "−"
        val base = sign + format(kotlin.math.abs(diff))
        if (!withPercent || before <= 0) return base
        val pct = kotlin.math.abs(kotlin.math.round(diff * 100.0 / before).toLong())
        return if (pct == 0L) base else "$base ($sign$pct %)"
    }
}

enum class Granularity(val label: String) { DAY("Día"), WEEK("Semana"), MONTH("Mes") }

/** Una barra de un gráfico: su intervalo y sus valores exactos. */
data class Bucket(val from: LocalDate, val to: LocalDate, val chapters: Int, val millis: Long)

object Charts {
    /** La granularidad que cabe bien: días hasta 31 días, semanas hasta ~6 meses, meses después. */
    fun natural(range: DayRange): Granularity = when {
        range.days <= 31 -> Granularity.DAY
        range.days <= 190 -> Granularity.WEEK
        else -> Granularity.MONTH
    }

    fun buckets(index: ActivityIndex, range: DayRange, g: Granularity): List<Bucket> {
        val out = ArrayList<Bucket>()
        var start = range.from
        while (!start.isAfter(range.to)) {
            val end = minOf(
                range.to,
                when (g) {
                    Granularity.DAY -> start
                    Granularity.WEEK -> start.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
                    Granularity.MONTH -> start.with(TemporalAdjusters.lastDayOfMonth())
                },
            )
            val p = index.period(start, end)
            out += Bucket(start, end, p.chapters, p.millis)
            start = end.plusDays(1)
        }
        return out
    }
}

/** M7 §7: lo guardado de una obra (solo se pide al desplegar «Tus estadísticas» en su ficha). */
data class WorkActivity(
    val reads: List<Long> = emptyList(),
    val rereads: List<Long> = emptyList(),
    val time: List<ReadingTimeWorkEntity> = emptyList(),
    val completed: List<CompletedRow> = emptyList(),
    val lastOpened: Long? = null,
)

/** Lo que muestra «Tus estadísticas» de una obra; null = sin datos fiables (no se muestra). */
data class WorkStats(
    val firstRead: LocalDate?,
    val lastRead: Long?,
    /** Capítulos leídos (todos los orígenes; el mismo capítulo en dos fuentes cuenta una vez). */
    val chaptersRead: Int,
    val readerChapters: Int,
    val rereads: Int,
    val millis: Long,
    val timeSince: LocalDate?,
    val days: Int,
    val last30Chapters: Int,
    val last30Millis: Long,
) {
    companion object {
        fun of(a: WorkActivity, today: LocalDate, zone: ZoneId): WorkStats {
            val readDays = (a.reads + a.rereads).mapTo(HashSet()) { dayOf(it, zone) }
            a.time.filter { it.millis > 0 }.forEach { readDays += LocalDate.ofEpochDay(it.day) }
            val from30 = today.minusDays(29)
            val numbers = a.completed.mapTo(HashSet()) { it.chapterNumber?.toDoubleOrNull() ?: it.chapterId }
            return WorkStats(
                firstRead = (a.reads + a.rereads).minOrNull()?.let { dayOf(it, zone) },
                lastRead = a.lastOpened,
                chaptersRead = numbers.size,
                readerChapters = a.reads.size,
                rereads = a.rereads.size,
                millis = a.time.sumOf { it.millis },
                timeSince = a.time.minOfOrNull { it.day }?.let(LocalDate::ofEpochDay),
                days = readDays.size,
                last30Chapters = (a.reads + a.rereads).count { !dayOf(it, zone).isBefore(from30) },
                last30Millis = a.time.filter { !LocalDate.ofEpochDay(it.day).isBefore(from30) }.sumOf { it.millis },
            )
        }
    }
}
