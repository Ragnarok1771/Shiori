package com.mangamanhwa.app.data

import com.mangamanhwa.app.data.stats.DailyActivity
import com.mangamanhwa.app.data.stats.GoalPeriod
import com.mangamanhwa.app.data.stats.GoalState
import com.mangamanhwa.app.data.stats.GoalType
import com.mangamanhwa.app.data.stats.Goals
import com.mangamanhwa.app.data.stats.ReadingGoalEntity
import com.mangamanhwa.app.data.stats.dayOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** M7 §8: objetivos con resultados conocidos (progreso, lo que falta, pausas, historial, simultáneos). */
class GoalsM7Test {
    private val zone = ZoneId.of("America/Santiago")
    // Miércoles 16 de diciembre de 2026.
    private val today = LocalDate.of(2026, 12, 16)
    private fun ms(day: LocalDate) = day.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    private fun goal(type: GoalType, period: GoalPeriod, target: Int, start: LocalDate = today, end: LocalDate? = null, id: String = "g") =
        ReadingGoalEntity(id, "Objetivo", type.name, target, period.name, start.toEpochDay(), end?.toEpochDay(), ms(start))

    private fun at(day: LocalDate, h: Int, m: Int = 0) = day.atTime(h, m).atZone(zone).toInstant().toEpochMilli()

    /** Actividad coherente: los capítulos con su hora (como la construye ActivityIndex). */
    private fun activityOf(reads: List<Long>, millis: Map<LocalDate, Long> = emptyMap(), done: List<Pair<String, Long>> = emptyList()) =
        DailyActivity(
            chapters = reads.groupingBy { dayOf(it, zone) }.eachCount(),
            millis = millis,
            worksDone = done.groupBy({ dayOf(it.second, zone) }, { it.first }).mapValues { it.value.toSet() },
            readsAt = reads.sorted(),
            doneAt = done,
            zone = zone,
        )

    private val activity = activityOf(
        reads = List(5) { at(today.minusDays(2), 12) } + List(7) { at(today.minusDays(1), 12) } + List(4) { at(today, 12) } +
            List(3) { at(today.minusDays(9), 12) },
        millis = mapOf(today to 20 * 60_000L, today.minusDays(1) to 45 * 60_000L, today.minusDays(3) to 30 * 60_000L),
        done = listOf("w1" to at(today.minusDays(1), 12), "w1" to at(today, 12), "w2" to at(today, 12)),
    )

    @Test fun thirtyMinutesADay() {
        val p = Goals.progress(goal(GoalType.MINUTES, GoalPeriod.DAY, 30), today, activity)!!
        assertEquals(20, p.value)
        assertEquals(10, p.remaining)
        assertFalse(p.met)
        assertEquals(1, p.daysLeft)
    }

    @Test fun twentyChaptersAWeekCountsTheWholeWeek() {
        // Creado hoy (miércoles): cuenta toda la semana, del lunes 14 al domingo 20.
        val p = Goals.progress(goal(GoalType.CHAPTERS, GoalPeriod.WEEK, 20), today, activity)!!
        assertEquals(LocalDate.of(2026, 12, 14), p.from)
        assertEquals(LocalDate.of(2026, 12, 20), p.to)
        assertEquals(5 + 7 + 4, p.value)
        assertEquals(4, p.remaining)
        assertEquals(5, p.daysLeft)
    }

    @Test fun fifteenDaysInTheMonth() {
        val p = Goals.progress(goal(GoalType.DAYS, GoalPeriod.MONTH, 15), today, activity)!!
        // Días con actividad en diciembre: 7, 13, 14, 15, 16.
        assertEquals(5, p.value)
        assertEquals(16, p.daysLeft)
    }

    @Test fun twelveWorksInTheYearCountsEachWorkOnce() {
        val p = Goals.progress(goal(GoalType.WORKS, GoalPeriod.YEAR, 12), today, activity)!!
        assertEquals(2, p.value)
        assertEquals(10, p.remaining)
    }

    @Test fun simultaneousGoalsAreIndependent() {
        val a = Goals.progress(goal(GoalType.CHAPTERS, GoalPeriod.DAY, 3, id = "a"), today, activity)!!
        val b = Goals.progress(goal(GoalType.MINUTES, GoalPeriod.WEEK, 60, id = "b"), today, activity)!!
        assertTrue(a.met)
        assertEquals(65, b.value)
        assertTrue(b.met)
    }

    @Test fun historyListsClosedPeriodsAndSkipsFullyPausedOnes() {
        val created = today.minusDays(4) // sábado 12
        var g = goal(GoalType.CHAPTERS, GoalPeriod.DAY, 5, start = created)
        // Se pausa el domingo 13 por la noche y se reanuda el martes 15 por la mañana: solo el lunes 14 estuvo en pausa
        // entero (el domingo, hasta la pausa, sí contaba).
        g = Goals.pause(g, at(LocalDate.of(2026, 12, 13), 23), activity)
        assertEquals(GoalState.PAUSED.name, g.state)
        g = Goals.resume(g, at(LocalDate.of(2026, 12, 15), 8), activity)
        val h = Goals.history(g, today, activity, zone)
        assertEquals(listOf(LocalDate.of(2026, 12, 15), LocalDate.of(2026, 12, 13), LocalDate.of(2026, 12, 12)), h.map { it.from })
        assertEquals(7, h[0].value)
        assertTrue(h[0].met)
        assertFalse(h[2].met)
    }

    @Test fun daysInPauseDoNotCount() {
        // Semanal desde el lunes 14; pausado el lunes por la noche y reanudado el miércoles 16 de madrugada: lo del
        // martes 15 no cuenta.
        var g = goal(GoalType.CHAPTERS, GoalPeriod.WEEK, 50, start = LocalDate.of(2026, 12, 14))
        val all = Goals.progress(g, LocalDate.of(2026, 12, 20), activity)!!.value
        g = Goals.resume(Goals.pause(g, at(LocalDate.of(2026, 12, 14), 23), activity), at(LocalDate.of(2026, 12, 16), 1), activity)
        val tuesday = Goals.valueIn(GoalType.CHAPTERS, LocalDate.of(2026, 12, 15), LocalDate.of(2026, 12, 15), activity)
        assertEquals(all - tuesday, Goals.progress(g, LocalDate.of(2026, 12, 20), activity)!!.value)
    }

    @Test fun customIntervalPausedBeforeItStartsLeavesNoResult() {
        var g = goal(GoalType.CHAPTERS, GoalPeriod.CUSTOM, 1, start = LocalDate.of(2026, 12, 10), end = LocalDate.of(2026, 12, 15))
        g = Goals.pause(g, at(LocalDate.of(2026, 12, 8), 12), activity)
        assertEquals(emptyList<Any>(), Goals.history(g, today, activity, zone))
    }

    @Test fun finishingEarlyKeepsAPartialResult() {
        val g = Goals.finish(goal(GoalType.CHAPTERS, GoalPeriod.WEEK, 20, start = LocalDate.of(2026, 12, 7)), at(today, 20), activity)
        assertNull("finalizado: ya no tiene periodo en curso", Goals.progress(g, today, activity))
        val h = Goals.history(g, today, activity, zone)
        assertEquals(2, h.size)
        assertTrue(h[0].partial)
        assertEquals(16, h[0].value)
        assertFalse(h[1].partial)
        assertEquals(3, h[1].value)
    }

    @Test fun customIntervalEndsByItself() {
        val g = goal(GoalType.CHAPTERS, GoalPeriod.CUSTOM, 10, start = LocalDate.of(2026, 12, 10), end = LocalDate.of(2026, 12, 15))
        assertNotNull(Goals.progress(g, LocalDate.of(2026, 12, 15), activity))
        assertNull(Goals.progress(g, today, activity))
        val h = Goals.history(g, today, activity, zone).single()
        assertEquals(12, h.value)
        assertTrue(h.met)
    }

    @Test fun validation() {
        assertNotNull(Goals.problem(GoalType.DAYS, GoalPeriod.DAY, 1, null, null))
        assertNotNull(Goals.problem(GoalType.DAYS, GoalPeriod.WEEK, 8, null, null))
        assertNull(Goals.problem(GoalType.DAYS, GoalPeriod.WEEK, 7, null, null))
        assertNotNull(Goals.problem(GoalType.CHAPTERS, GoalPeriod.WEEK, 0, null, null))
        assertNotNull(Goals.problem(GoalType.CHAPTERS, GoalPeriod.CUSTOM, 5, today, today.minusDays(1)))
        assertNull(Goals.problem(GoalType.MINUTES, GoalPeriod.DAY, 30, null, null))
    }

    @Test fun noActivityMeansZeroNotMissing() {
        val p = Goals.progress(goal(GoalType.CHAPTERS, GoalPeriod.WEEK, 20), today, DailyActivity())!!
        assertEquals(0, p.value)
        assertEquals(20, p.remaining)
    }
}
