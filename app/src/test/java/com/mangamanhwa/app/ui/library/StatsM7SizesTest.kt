package com.mangamanhwa.app.ui.library

import com.mangamanhwa.app.data.ReadingStatus
import com.mangamanhwa.app.data.local.LibraryEntity
import com.mangamanhwa.app.data.ratings.WorkRating
import com.mangamanhwa.app.data.ratings.WorkRatingEntity
import com.mangamanhwa.app.data.stats.ActivityData
import com.mangamanhwa.app.data.stats.CompletedRow
import com.mangamanhwa.app.data.stats.Goals
import com.mangamanhwa.app.data.stats.ReadMoment
import com.mangamanhwa.app.data.stats.ReadingGoalEntity
import com.mangamanhwa.app.data.stats.ReadingTimeWorkEntity
import com.mangamanhwa.app.data.stats.StatsPeriod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/**
 * M7 §11: bibliotecas vacía, de 1, 200, 2000 y 10 000 obras inventadas, con 20 capítulos leídos por obra repartidos en
 * 3 años. Comprueba los resultados en cada tamaño y mide cuánto tarda el cálculo completo (fuera del hilo de la
 * pantalla en la app: `LibraryViewModel.activity` corre en `Dispatchers.Default`). Con `-Dperf=<archivo.md>` apunta los
 * tiempos. JVM, no un teléfono: sirve para ver cómo crece, no para prometer tiempos.
 */
class StatsM7SizesTest {
    private val zone = ZoneId.of("America/Santiago")
    private val today = LocalDate.of(2026, 12, 22)
    private fun ms(d: LocalDate, h: Int) = d.atTime(h, 0).atZone(zone).toInstant().toEpochMilli()

    private fun library(n: Int): Pair<List<LibraryItem>, ActivityData> {
        val items = (0 until n).map { i ->
            LibraryItem(
                entry = LibraryEntity(
                    mangaId = "w:$i", title = "Obra $i", coverUrl = null, originalLanguage = "ko",
                    status = ReadingStatus.entries[i % ReadingStatus.entries.size].name, addedAt = 0, updatedAt = 0,
                    genres = listOf("Acción", "Fantasía", "Romance", "Misterio")[i % 4],
                ),
                progress = null,
                format = if (i % 2 == 0) "Manhwa" else "Manga",
                rating = if (i % 3 == 0) WorkRating(WorkRatingEntity(workId = "w:$i", quick = 5.0 + i % 5, createdAt = 0)) else null,
            )
        }
        val reads = ArrayList<ReadMoment>(n * 20)
        val completed = ArrayList<CompletedRow>(n * 20)
        val workTime = ArrayList<ReadingTimeWorkEntity>()
        val timeByDay = HashMap<Long, Long>()
        for (i in 0 until n) for (c in 0 until 20) {
            val day = today.minusDays(((i * 7L + c * 53L) % 1095))
            reads += ReadMoment("w:$i", ms(day, 8 + c % 12), offline = c % 5 == 0)
            completed += CompletedRow("w:$i", "c$i-$c", "$c", true)
            timeByDay.merge(day.toEpochDay(), 240_000L, Long::plus)
            if (c == 0) workTime += ReadingTimeWorkEntity(day.toEpochDay(), "w:$i", 240_000L)
        }
        return items to ActivityData(reads = reads, completed = completed, timeByDay = timeByDay, workTime = workTime)
    }

    private fun <T> timed(block: () -> T): Pair<T, Long> {
        val t = System.nanoTime()
        val r = block()
        return r to (System.nanoTime() - t) / 1_000_000
    }

    @Test fun everySizeGivesExactTotals() {
        val rows = mutableListOf<String>()
        // Calentamiento (la primera vuelta de la JVM no es representativa).
        library(200).let { (i, d) -> repeat(3) { buildActivityView(d, i, PeriodChoice(), today, zone) } }
        for (n in listOf(0, 1, 200, 2_000, 10_000)) {
            val (items, data) = library(n)
            val (all, allMs) = timed { buildActivityView(data, items, PeriodChoice(StatsPeriod.ALL), today, zone) }
            val (week, weekMs) = timed { buildActivityView(data, items, PeriodChoice(StatsPeriod.WEEK), today, zone) }
            assertEquals(n * 20, all.index.origins.total)
            assertEquals(n * 20, all.now.chapters)
            assertEquals(n * 20 * 240_000L, all.totalMillis)
            assertEquals(n * 4, all.index.offlineReads)
            assertEquals(minOf(n, TOP), all.mostChapters.size)
            assertTrue(week.now.chapters <= n * 20)
            assertEquals((0 until n).count { it % 3 == 0 }, all.ratedSample)
            val goal = ReadingGoalEntity("g", "Capítulos al día", "CHAPTERS", 5, "DAY", today.minusDays(1094).toEpochDay(), null, 0)
            val (history, goalMs) = timed { Goals.history(goal, today, all.index.daily, zone) }
            assertEquals(1094, history.size) // un periodo por día ya terminado; el de hoy va aparte
            rows += "| $n | ${n * 20} | $allMs | $weekMs | $goalMs |"
        }
        val out = System.getProperty("perf") ?: return
        File(out).writeText(
            "| Obras | Capítulos leídos | Todo (ms) | Esta semana (ms) | Historial de un objetivo diario de 3 años (ms) |\n" +
                "|---:|---:|---:|---:|---:|\n" + rows.joinToString("\n") + "\n",
        )
    }
}
