package com.mangamanhwa.app.data

import com.mangamanhwa.app.data.stats.CompletedRow
import com.mangamanhwa.app.data.stats.ReadingTimeWorkEntity
import com.mangamanhwa.app.data.stats.WorkActivity
import com.mangamanhwa.app.data.stats.WorkStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** M7 §7: «Tus estadísticas» de una obra con resultados conocidos (datos inventados). */
class WorkStatsM7Test {
    private val zone = ZoneId.of("America/Santiago")
    private val today = LocalDate.of(2026, 12, 22)
    private fun ms(d: LocalDate, h: Int = 21) = d.atTime(h, 0).atZone(zone).toInstant().toEpochMilli()

    @Test fun knownWork() {
        val a = WorkActivity(
            reads = listOf(ms(today.minusDays(40)), ms(today.minusDays(3)), ms(today)),
            rereads = listOf(ms(today)),
            time = listOf(ReadingTimeWorkEntity(today.toEpochDay(), "w", 600_000), ReadingTimeWorkEntity(today.minusDays(40).toEpochDay(), "w", 300_000)),
            // El capítulo 1 en dos fuentes cuenta una vez; «1.0» y «1» son el mismo número.
            completed = listOf(CompletedRow("w", "a1", "1", false), CompletedRow("w", "b1", "1.0", false), CompletedRow("w", "a2", "2", false), CompletedRow("w", "x", null, false)),
            lastOpened = ms(today, 22),
        )
        val s = WorkStats.of(a, today, zone)
        assertEquals(3, s.chaptersRead)
        assertEquals(3, s.readerChapters)
        assertEquals(1, s.rereads)
        assertEquals(today.minusDays(40), s.firstRead)
        assertEquals(900_000L, s.millis)
        assertEquals(today.minusDays(40), s.timeSince)
        assertEquals(3, s.days) // hace 40 días, hace 3 y hoy
        assertEquals(3, s.last30Chapters) // hace 3, hoy y la relectura de hoy
        assertEquals(600_000L, s.last30Millis)
        assertEquals(ms(today, 22), s.lastRead)
    }

    @Test fun onlyMarkedOrImported() {
        // Marcados a mano o traídos de MyAnimeList: leídos, pero sin lectura en el lector ni días.
        val s = WorkStats.of(WorkActivity(completed = listOf(CompletedRow("w", "a1", "1", false))), today, zone)
        assertEquals(1, s.chaptersRead)
        assertEquals(0, s.readerChapters)
        assertEquals(0, s.days)
        assertNull(s.firstRead)
        assertNull(s.timeSince)
    }
}
