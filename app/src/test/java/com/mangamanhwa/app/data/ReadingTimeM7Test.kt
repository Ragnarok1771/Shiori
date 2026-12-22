package com.mangamanhwa.app.data

import com.mangamanhwa.app.data.stats.splitByDay
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** M7 §9: el tiempo de una lectura se reparte entre los días que cruza, con resultados conocidos. */
class ReadingTimeM7Test {
    private val santiago = ZoneId.of("America/Santiago")
    private fun at(zone: ZoneId, y: Int, mo: Int, d: Int, h: Int, mi: Int) =
        LocalDateTime.of(y, mo, d, h, mi).atZone(zone).toInstant().toEpochMilli()
    private fun day(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).toEpochDay()

    @Test fun sessionAcrossMidnightIsSplit() {
        // Diez minutos empezando cinco antes de medianoche: cinco para cada día.
        val start = at(santiago, 2026, 6, 10, 23, 55)
        val parts = splitByDay(start, start + 10 * 60_000, santiago)
        assertEquals(listOf(day(2026, 6, 10) to 300_000L, day(2026, 6, 11) to 300_000L), parts)
    }

    @Test fun newYearSessionGoesToBothYears() {
        val start = at(santiago, 2026, 12, 31, 23, 50)
        val parts = splitByDay(start, start + 20 * 60_000, santiago)
        assertEquals(listOf(day(2026, 12, 31) to 600_000L, day(2027, 1, 1) to 600_000L), parts)
    }

    @Test fun chileSpringForwardMidnightDoesNotExist() {
        // 2026-09-06: en Chile continental las 0:00 pasan a la 1:00 (el día empieza a la 1:00).
        val start = at(santiago, 2026, 9, 5, 23, 50)
        val parts = splitByDay(start, start + 20 * 60_000, santiago)
        // 10 minutos reales el día 5 (hasta las 0:00 = 1:00) y 10 el día 6: el total no cambia.
        assertEquals(listOf(day(2026, 9, 5) to 600_000L, day(2026, 9, 6) to 600_000L), parts)
        assertEquals(20 * 60_000L, parts.sumOf { it.second })
    }

    @Test fun chileFallBackRepeatedHourCountsRealTime() {
        // 2026-04-04 a las 24:00 los relojes vuelven a las 23:00: la hora se repite y el día 4 dura 25 horas.
        val start = at(santiago, 2026, 4, 4, 22, 30)
        val oneHourReal = 3_600_000L
        val parts = splitByDay(start, start + 2 * oneHourReal, santiago)
        assertEquals(2 * oneHourReal, parts.sumOf { it.second })
        assertEquals(day(2026, 4, 4), parts.first().first)
        // 22:30 → 24:00 (con la hora repetida) son 2 h 30 min reales: las dos horas caen el día 4.
        assertEquals(listOf(day(2026, 4, 4) to 2 * oneHourReal), parts)
    }

    @Test fun emptyOrBackwardsSpansAddNothing() {
        assertEquals(emptyList<Pair<Long, Long>>(), splitByDay(5_000, 5_000, santiago))
        assertEquals(emptyList<Pair<Long, Long>>(), splitByDay(5_000, 1_000, santiago))
    }

    @Test fun multiDaySpanIsSplitPerDay() {
        val start = at(ZoneId.of("UTC"), 2026, 3, 1, 12, 0)
        val parts = splitByDay(start, start + 48 * 3_600_000L, ZoneId.of("UTC"))
        assertEquals(listOf(day(2026, 3, 1) to 43_200_000L, day(2026, 3, 2) to 86_400_000L, day(2026, 3, 3) to 43_200_000L), parts)
    }
}
