package com.mangamanhwa.app.ui.library

import com.mangamanhwa.app.data.ReadingStatus
import com.mangamanhwa.app.data.calendar.PubStatus
import com.mangamanhwa.app.data.local.LibraryEntity
import com.mangamanhwa.app.data.ratings.WorkRating
import com.mangamanhwa.app.data.stats.ActivityData
import com.mangamanhwa.app.data.stats.CompletedRow
import com.mangamanhwa.app.data.stats.DayRange
import com.mangamanhwa.app.data.stats.ReadMoment
import com.mangamanhwa.app.data.stats.ReadingTimeWorkEntity
import com.mangamanhwa.app.data.stats.StatsPeriod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** M7 §3–6: resumen, rachas, clasificaciones y distribuciones con resultados conocidos (obras inventadas). */
class StatsM7Test {
    private val zone = ZoneId.of("America/Santiago")
    private val today = LocalDate.of(2026, 12, 22)
    private fun ms(d: LocalDate, h: Int = 20) = d.atTime(h, 0).atZone(zone).toInstant().toEpochMilli()

    private fun item(id: String, title: String, genres: String, score: Double? = null, format: String? = "Manhwa", pub: PubStatus = PubStatus.ONGOING) = LibraryItem(
        entry = LibraryEntity(mangaId = id, title = title, coverUrl = null, originalLanguage = "ko", status = ReadingStatus.READING.name, addedAt = 0, updatedAt = 0, genres = genres),
        progress = null,
        format = format,
        pub = pub,
        rating = score?.let { WorkRating(com.mangamanhwa.app.data.ratings.WorkRatingEntity(workId = id, quick = it, createdAt = 0)) },
    )

    private val items = listOf(
        item("w:a", "Obra Alfa", "Acción|Fantasía", 9.0),
        item("w:b", "Obra Beta", "Romance", 7.5, format = "Manga", pub = PubStatus.FINISHED),
        item("w:c", "Obra Gamma", "Fantasía", 8.0),
        item("w:d", "Obra Delta", "Fantasía", null, pub = PubStatus.UNKNOWN),
    )

    private val data = ActivityData(
        reads = listOf(
            ReadMoment("w:a", ms(today)), ReadMoment("w:a", ms(today)), ReadMoment("w:a", ms(today.minusDays(1))),
            ReadMoment("w:b", ms(today.minusDays(1))), ReadMoment("w:c", ms(today.minusDays(5))),
            ReadMoment("w:fuera", ms(today)),
        ),
        rereads = listOf(ReadMoment("w:b", ms(today))),
        timeByDay = mapOf(today.toEpochDay() to 1_800_000L, today.minusDays(1).toEpochDay() to 600_000L, today.minusDays(5).toEpochDay() to 300_000L),
        workTime = listOf(ReadingTimeWorkEntity(today.toEpochDay(), "w:b", 1_200_000L), ReadingTimeWorkEntity(today.toEpochDay(), "w:a", 600_000L)),
        completed = listOf(CompletedRow("w:a", "a1", "1", true)),
        reviewed = setOf("w:a", "w:borrada"),
        bookmarked = setOf("w:c"),
    )

    @Test fun summaryNumbersAndStreaks() {
        val v = buildActivityView(data, items, PeriodChoice(StatsPeriod.LAST7), today, zone)
        assertEquals(7, v.now.chapters) // 6 primeras lecturas en el periodo (una de una obra fuera) + 1 relectura
        assertEquals(1, v.now.rereads)
        assertEquals(2_700_000L, v.now.millis)
        assertEquals(3, v.now.activeDays)
        assertEquals("hoy y ayer", 2, v.currentStreak)
        assertEquals(2, v.bestStreak)
        assertEquals(3, v.activeDays)
        // Media desde el primer día con datos (17 dic) hasta hoy: 6 días.
        assertEquals(2_700_000L / 6, v.dailyAverage)
        // Reseñas y marcadores solo de obras de la biblioteca.
        assertEquals(setOf("w:a"), v.reviewed)
        assertEquals(setOf("w:c"), v.bookmarked)
    }

    @Test fun rankingsOpenWorksAndShowSamples() {
        val v = buildActivityView(data, items, PeriodChoice(StatsPeriod.LAST7), today, zone)
        assertEquals(listOf("w:a", "w:b", "w:c"), v.mostChapters.map { it.workId })
        assertEquals("3 capítulos", v.mostChapters.first().value)
        assertEquals(listOf("w:b", "w:a"), v.mostTime.map { it.workId })
        assertEquals("Hoy", v.recent.first().value)
        assertEquals(listOf("w:a", "w:c", "w:b"), v.bestRated.map { it.workId })
        assertEquals(3, v.ratedSample)
        // Fantasía: Alfa 9 y Gamma 8 → 8,5 con 2 obras; Romance (1 obra) y Acción (1) no llegan al mínimo.
        assertEquals(1, v.genresRated.size)
        assertEquals("Fantasía", v.genresRated.single().label)
        assertEquals(2, v.genresRated.single().sample)
        assertEquals("Fantasía", v.genresRead.first().label)
        assertEquals(listOf("Manhwa", "Manga"), v.formatsRead.map { it.label })
        assertEquals(1, v.ratingDistribution.first { it.first == 9 }.second)
        assertEquals(1, v.ratingDistribution.first { it.first == 7 }.second)
        assertEquals(listOf(PubStatus.ONGOING, PubStatus.FINISHED, PubStatus.UNKNOWN), v.byPub.map { it.first })
    }

    @Test fun comparisonNeedsDataBefore() {
        val week = buildActivityView(data, items, PeriodChoice(StatsPeriod.WEEK), today, zone)
        // La semana anterior (14–15 dic) es antes del primer dato (17 dic): no se compara con 0.
        assertNull(week.before)
        val custom = buildActivityView(data, items, PeriodChoice(StatsPeriod.CUSTOM, DayRange(today, today)), today, zone)
        assertEquals("ayer: Alfa y Beta", 2, custom.before!!.chapters)
        assertTrue(custom.comparison!!.range == DayRange(today.minusDays(1), today.minusDays(1)))
    }

    @Test fun emptyLibraryAndNoActivity() {
        val v = buildActivityView(ActivityData(), emptyList(), PeriodChoice(), today, zone)
        assertEquals(0, v.now.chapters)
        assertNull(v.dailyAverage)
        assertEquals(0, v.currentStreak)
        assertTrue(v.mostChapters.isEmpty() && v.bestRated.isEmpty() && v.genresRated.isEmpty())
        assertTrue(v.ratingDistribution.all { it.second == 0 })
    }

    @Test fun groupFilterShowsOnlyThoseWorks() {
        val f = LibraryFilters(only = setOf("w:a"), onlyLabel = "Con reseña")
        assertEquals(listOf("w:a"), items.filter { f.acceptsFilters(it) }.map { it.entry.mangaId })
        assertTrue(f.anyFilter)
        assertNull(f.cleared().only)
    }
}
