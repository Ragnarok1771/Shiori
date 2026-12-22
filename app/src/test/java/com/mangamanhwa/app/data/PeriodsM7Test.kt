package com.mangamanhwa.app.data

import com.mangamanhwa.app.data.stats.ActivityData
import com.mangamanhwa.app.data.stats.ActivityIndex
import com.mangamanhwa.app.data.stats.Charts
import com.mangamanhwa.app.data.stats.CompletedRow
import com.mangamanhwa.app.data.stats.DayRange
import com.mangamanhwa.app.data.stats.Granularity
import com.mangamanhwa.app.data.stats.OriginEvent
import com.mangamanhwa.app.data.stats.Periods
import com.mangamanhwa.app.data.stats.ReadMoment
import com.mangamanhwa.app.data.stats.ReadingTimeWorkEntity
import com.mangamanhwa.app.data.stats.StatsPeriod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** M7 §4–5: periodos, comparaciones equivalentes y gráficos con resultados conocidos. */
class PeriodsM7Test {
    private val zone = ZoneId.of("America/Santiago")
    private val today = LocalDate.of(2026, 12, 22) // martes
    private fun ms(day: LocalDate, h: Int = 12) = day.atTime(h, 0).atZone(zone).toInstant().toEpochMilli()

    @Test fun rangesAndEquivalentComparisons() {
        val week = Periods.range(StatsPeriod.WEEK, today, null, null)
        assertEquals(DayRange(LocalDate.of(2026, 12, 21), today), week)
        assertEquals(DayRange(LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 15)), Periods.previous(StatsPeriod.WEEK, week)!!.range)
        val month = Periods.range(StatsPeriod.MONTH, today, null, null)
        assertEquals(DayRange(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 22)), Periods.previous(StatsPeriod.MONTH, month)!!.range)
        // 31 de marzo frente a febrero: hasta el último día de febrero, no más allá.
        val march = Periods.range(StatsPeriod.MONTH, LocalDate.of(2027, 3, 31), null, null)
        assertEquals(DayRange(LocalDate.of(2027, 2, 1), LocalDate.of(2027, 2, 28)), Periods.previous(StatsPeriod.MONTH, march)!!.range)
        val year = Periods.range(StatsPeriod.YEAR, today, null, null)
        assertEquals(DayRange(LocalDate.of(2025, 1, 1), LocalDate.of(2025, 12, 22)), Periods.previous(StatsPeriod.YEAR, year)!!.range)
        val last7 = Periods.range(StatsPeriod.LAST7, today, null, null)
        assertEquals(DayRange(LocalDate.of(2026, 12, 9), LocalDate.of(2026, 12, 15)), Periods.previous(StatsPeriod.LAST7, last7)!!.range)
        val custom = DayRange(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 10))
        assertEquals(DayRange(LocalDate.of(2026, 11, 21), LocalDate.of(2026, 11, 30)), Periods.previous(StatsPeriod.CUSTOM, custom)!!.range)
        assertTrue(Periods.previous(StatsPeriod.TODAY, Periods.range(StatsPeriod.TODAY, today, null, null))!!.wholeDay)
        assertNull(Periods.previous(StatsPeriod.ALL, DayRange(today, today)))
    }

    @Test fun noMisleadingPercentages() {
        assertEquals("+5", Periods.delta(5, 0, withPercent = true))
        assertEquals("+5 (+100 %)", Periods.delta(10, 5, withPercent = true))
        assertEquals("−3 (−30 %)", Periods.delta(7, 10, withPercent = true))
        assertEquals("igual", Periods.delta(4, 4, withPercent = true))
        assertEquals("+2", Periods.delta(6, 4, withPercent = false))
        // Un porcentaje que se redondea a 0 no se muestra (nunca «−0 %»), y menos de un minuto de tiempo es «igual».
        assertEquals("+1", Periods.delta(1001, 1000, withPercent = true))
        assertEquals("igual", Periods.delta(70_000, 60_000, withPercent = true) { "${it / 60_000} min" })
        // Sin datos guardados del periodo anterior no se compara (no es «0»).
        assertFalse(Periods.hasData(DayRange(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 22)), LocalDate.of(2026, 12, 1)))
        assertTrue(Periods.hasData(DayRange(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 22)), LocalDate.of(2026, 11, 20)))
        assertFalse(Periods.hasData(DayRange(today, today), null))
    }

    private val data = ActivityData(
        reads = listOf(ReadMoment("w1", ms(today)), ReadMoment("w1", ms(today.minusDays(1))), ReadMoment("w2", ms(today.minusDays(40)))),
        rereads = listOf(ReadMoment("w1", ms(today))),
        timeByDay = mapOf(today.toEpochDay() to 600_000L, today.minusDays(40).toEpochDay() to 120_000L),
        workTime = listOf(ReadingTimeWorkEntity(today.toEpochDay(), "w1", 600_000L)),
        completed = listOf(
            CompletedRow("w1", "a-1", "1", true), CompletedRow("w1", "b-1", "1.0", false), CompletedRow("w1", "a-2", "2", false),
            CompletedRow("w2", "c-1", "1", false), CompletedRow("w2", "c-x", null, false),
        ),
        origins = listOf(OriginEvent("a-2", "MANUAL", 5), OriginEvent("c-1", "MAL", 3), OriginEvent("c-1", "MANUAL", 9)),
    )

    @Test fun periodStatsAndOrigins() {
        val i = ActivityIndex(data, zone)
        val p = i.period(today, today)
        assertEquals(2, p.chapters)
        assertEquals(1, p.rereads)
        assertEquals(600_000L, p.millis)
        assertEquals(1, p.activeDays)
        assertEquals(1, p.worksRead)
        // El capítulo 1 de w1 en dos fuentes cuenta una vez (y como leído en el lector).
        assertEquals(1, i.origins.reader)
        assertEquals(1, i.origins.manual)
        assertEquals("el primer origen manda", 1, i.origins.mal)
        assertEquals(1, i.origins.unknown)
        assertEquals(4, i.origins.total)
        assertEquals(2, i.completedPerWork["w1"])
        assertEquals(today.minusDays(40), i.firstDay)
        assertEquals(today, i.workTimeSince)
    }

    @Test fun bucketsHaveExactValues() {
        val i = ActivityIndex(data, zone)
        val range = Periods.range(StatsPeriod.LAST7, today, null, null)
        assertEquals(Granularity.DAY, Charts.natural(range))
        val days = Charts.buckets(i, range, Granularity.DAY)
        assertEquals(7, days.size)
        assertEquals(2, days.last().chapters)
        assertEquals(1, days[days.size - 2].chapters)
        val weeks = Charts.buckets(i, range, Granularity.WEEK)
        // 16–20 (miércoles–domingo) y 21–22.
        assertEquals(listOf(LocalDate.of(2026, 12, 16), LocalDate.of(2026, 12, 21)), weeks.map { it.from })
        assertEquals(3, weeks.sumOf { it.chapters })
        assertEquals(Granularity.MONTH, Charts.natural(Periods.range(StatsPeriod.YEAR, today, null, null)))
        val months = Charts.buckets(i, Periods.range(StatsPeriod.YEAR, today, null, null), Granularity.MONTH)
        assertEquals(12, months.size)
        assertEquals(1, months[10].chapters)
        assertEquals(120_000L, months[10].millis)
    }

    @Test fun worksDoneAreNotComparedWithDaysBeforeTheyWereRecorded() {
        // Lecturas de hace 40 días (antes de M7) y una obra terminada hoy: el periodo anterior tiene capítulos que
        // comparar, pero no obras terminadas (antes no se apuntaban; un 0 ahí no sería real).
        val d = ActivityData(
            reads = listOf(ReadMoment("w1", ms(today.minusDays(40))), ReadMoment("w1", ms(today))),
            worksDone = listOf(ReadMoment("w1", ms(today))),
        )
        val v = com.mangamanhwa.app.ui.library.buildActivityView(d, emptyList(), com.mangamanhwa.app.ui.library.PeriodChoice(StatsPeriod.LAST30), today, zone)
        assertTrue(v.before != null)
        assertFalse(v.compareWorksDone)
        val later = d.copy(worksDone = d.worksDone + ReadMoment("w2", ms(today.minusDays(50))))
        assertTrue(com.mangamanhwa.app.ui.library.buildActivityView(later, emptyList(), com.mangamanhwa.app.ui.library.PeriodChoice(StatsPeriod.LAST30), today, zone).compareWorksDone)
    }

    @Test fun emptyLibraryHasNoData() {
        val i = ActivityIndex(ActivityData(), zone)
        assertNull(i.firstDay)
        assertEquals(0, i.origins.total)
        assertEquals(0, i.period(today.minusDays(6), today).chapters)
        assertEquals(DayRange(today, today), Periods.range(StatsPeriod.ALL, today, null, i.firstDay))
    }
}
