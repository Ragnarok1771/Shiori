package com.mangamanhwa.app.data

import com.mangamanhwa.app.data.calendar.Frequency
import com.mangamanhwa.app.data.calendar.PublicationPattern
import com.mangamanhwa.app.data.calendar.ReleaseEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

/**
 * M4.3 §17: «Sin día fijo» (irregular) solo cuando el historial real lo es: pocas publicaciones son «sin datos
 * suficientes», y los avisos o extras sin número subidos en un día suelto no rompen un ritmo semanal.
 */
class CalendarM43Test {
    private val zone = ZoneId.of("Europe/Madrid")
    private val today = LocalDate.of(2026, 12, 18) // viernes
    private val now = today.atTime(20, 0).atZone(zone).toInstant()

    private fun at(daysAgo: Long): Long = today.minusDays(daysAgo).atTime(18, 0).atZone(zone).toInstant().toEpochMilli()

    private fun row(key: String, number: Double?, daysAgo: Long) =
        ReleaseEntity("w|$key", "w", key, number, at(daysAgo), at(daysAgo), false, "UPLOADED_ES")

    private fun estimate(rows: List<ReleaseEntity>) = PublicationPattern.estimate(PublicationPattern.observations(rows), now, zone)

    @Test fun twoReleasesAreNotIrregularButNotEnough() {
        val r = estimate(listOf(row("2", 2.0, 0), row("1", 1.0, 11)))
        assertEquals(Frequency.UNKNOWN, r.frequency)
        assertTrue(r.reason, r.reason.contains("no basta"))
    }

    @Test fun threeWeeklyReleasesOnDifferentDaysAreNotEnoughEither() {
        val r = estimate(listOf(row("3", 3.0, 0), row("2", 2.0, 6), row("1", 1.0, 14)))
        assertEquals(Frequency.UNKNOWN, r.frequency)
    }

    @Test fun aNoticeOnAnotherDayDoesNotBreakAWeeklyRhythm() {
        val weekly = (0L..5L).map { w -> row("${10 - w}", (10 - w).toDouble(), w * 7) }
        val notices = listOf(row("aviso-1", null, 3), row("extra", null, 17))
        val r = estimate(weekly + notices)
        assertEquals(Frequency.WEEKLY, r.frequency)
        assertEquals(setOf(DayOfWeek.FRIDAY), r.days)
    }

    @Test fun withoutNumbersEverywhereNothingIsDropped() {
        // Fuentes que no dan números: se usan todos (si no, no quedaría historial).
        val rows = (0L..5L).map { w -> row("c$w", null, w * 7) }
        assertEquals(Frequency.WEEKLY, estimate(rows).frequency)
    }

    @Test fun aReallyIrregularHistoryStaysIrregular() {
        val gaps = listOf(0L, 3, 12, 14, 29, 33, 50, 61, 64, 80)
        val r = estimate(gaps.mapIndexed { i, d -> row("${gaps.size - i}", (gaps.size - i).toDouble(), d) })
        assertEquals(Frequency.IRREGULAR, r.frequency)
    }

}
