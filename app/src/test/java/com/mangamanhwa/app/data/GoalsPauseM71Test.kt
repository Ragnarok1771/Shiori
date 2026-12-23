package com.mangamanhwa.app.data

import com.mangamanhwa.app.data.stats.DailyActivity
import com.mangamanhwa.app.data.stats.GoalPeriod
import com.mangamanhwa.app.data.stats.GoalState
import com.mangamanhwa.app.data.stats.GoalType
import com.mangamanhwa.app.data.stats.Goals
import com.mangamanhwa.app.data.stats.ReadingGoalEntity
import com.mangamanhwa.app.data.stats.dayOf
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/**
 * M7.1 §1.5: pausar y reanudar tienen efecto en el momento (antes la pausa empezaba al día siguiente); finalizar congela
 * el resultado; las pausas de la v1.0.223 se siguen leyendo como entonces. La actividad general no cambia.
 */
class GoalsPauseM71Test {
    private val zone = ZoneId.of("America/Santiago")
    private val monday = LocalDate.of(2026, 12, 14)
    private fun at(day: LocalDate, h: Int, m: Int = 0) = day.atTime(h, m).atZone(zone).toInstant().toEpochMilli()

    private fun goal(type: GoalType, target: Int, period: GoalPeriod = GoalPeriod.WEEK) =
        ReadingGoalEntity("g", "Objetivo", type.name, target, period.name, monday.toEpochDay(), null, at(monday, 0))

    /** La actividad tal como la ve la app en cada momento (capítulos con su hora; tiempo y obras por día). */
    private class Timeline(private val zone: ZoneId) {
        val reads = ArrayList<Long>()
        val millis = HashMap<LocalDate, Long>()
        val done = ArrayList<Pair<String, Long>>()
        fun read(n: Int, at: Long) = repeat(n) { reads += at }
        fun time(minutes: Int, at: Long) { millis.merge(dayOf(at, zone), minutes * 60_000L, Long::plus) }
        fun finishWork(id: String, at: Long) { done += id to at }
        fun now() = DailyActivity(
            chapters = reads.groupingBy { dayOf(it, zone) }.eachCount(),
            millis = HashMap(millis),
            worksDone = done.groupBy({ dayOf(it.second, zone) }, { it.first }).mapValues { it.value.toSet() },
            readsAt = reads.sorted(),
            doneAt = done.toList(),
            zone = zone,
        )
    }

    @Test fun pauseAndResumeTakeEffectImmediately() {
        // El ejemplo de la auditoría: semanal de 30; 10 leídos, pausa, 5 más, reanudar, 3 más = 13 de 30, en el mismo día.
        val t = Timeline(zone)
        var g = goal(GoalType.CHAPTERS, 30)
        t.read(10, at(monday, 9))
        g = Goals.pause(g, at(monday, 10), t.now())
        t.read(5, at(monday, 11))
        assertEquals(10, Goals.progress(g, monday, t.now())!!.value)
        g = Goals.resume(g, at(monday, 12), t.now())
        t.read(3, at(monday, 13))
        assertEquals(13, Goals.progress(g, monday, t.now())!!.value)
        assertEquals("la actividad general cuenta los 18", 18, t.now().chapters[monday])
    }

    @Test fun minutesFollowTheSameRule() {
        val t = Timeline(zone)
        var g = goal(GoalType.MINUTES, 60)
        t.time(10, at(monday, 9))
        g = Goals.pause(g, at(monday, 10), t.now())
        t.time(5, at(monday, 11))
        g = Goals.resume(g, at(monday, 12), t.now())
        t.time(3, at(monday, 13))
        assertEquals(13, Goals.progress(g, monday, t.now())!!.value)
    }

    @Test fun severalPausesInOneDay() {
        val t = Timeline(zone)
        var g = goal(GoalType.CHAPTERS, 30)
        t.read(2, at(monday, 8))
        g = Goals.pause(g, at(monday, 9), t.now()); t.read(4, at(monday, 9, 30)); g = Goals.resume(g, at(monday, 10), t.now())
        t.read(1, at(monday, 11))
        g = Goals.pause(g, at(monday, 12), t.now()); t.read(6, at(monday, 12, 30)); g = Goals.resume(g, at(monday, 13), t.now())
        t.read(3, at(monday, 14))
        assertEquals(6, Goals.progress(g, monday, t.now())!!.value)
        assertEquals(GoalState.ACTIVE.name, g.state)
    }

    @Test fun aDayReadOnlyWhilePausedIsNotADayOfReading() {
        val t = Timeline(zone)
        var g = goal(GoalType.DAYS, 5)
        t.read(1, at(monday, 9)) // lunes: cuenta
        g = Goals.pause(g, at(monday, 22), t.now())
        t.read(2, at(monday.plusDays(1), 10)); t.time(20, at(monday.plusDays(1), 10)) // martes: todo en pausa
        g = Goals.resume(g, at(monday.plusDays(1), 23), t.now())
        assertEquals(1, Goals.progress(g, monday.plusDays(1), t.now())!!.value)
    }

    @Test fun worksFinishedWhilePausedDoNotCount() {
        val t = Timeline(zone)
        var g = goal(GoalType.WORKS, 3, GoalPeriod.MONTH)
        t.finishWork("a", at(monday, 9))
        g = Goals.pause(g, at(monday, 10), t.now())
        t.finishWork("b", at(monday, 11))
        g = Goals.resume(g, at(monday, 12), t.now())
        t.finishWork("c", at(monday, 13))
        assertEquals(2, Goals.progress(g, monday, t.now())!!.value)
    }

    @Test fun aPauseAcrossTheEndOfAPeriodCutsBothSides() {
        // Pausa del domingo 20 a las 22:00 al lunes 21 a las 10:00: lo de esas horas no cuenta en ninguna de las dos semanas.
        val t = Timeline(zone)
        val sunday = monday.plusDays(6)
        val next = monday.plusDays(7)
        var g = goal(GoalType.CHAPTERS, 30)
        t.read(4, at(sunday, 20))
        g = Goals.pause(g, at(sunday, 22), t.now())
        t.read(2, at(sunday, 23)); t.read(3, at(next, 8))
        g = Goals.resume(g, at(next, 10), t.now())
        t.read(1, at(next, 11))
        assertEquals(4, Goals.history(g, next, t.now(), zone).first().value)
        assertEquals(1, Goals.progress(g, next, t.now())!!.value)
    }

    @Test fun finishingFreezesTheResultAtThatMoment() {
        val t = Timeline(zone)
        var g = goal(GoalType.CHAPTERS, 30)
        t.read(7, at(monday, 9))
        g = Goals.finish(g, at(monday, 10), t.now())
        t.read(9, at(monday, 11)) // después de finalizar, el mismo día
        t.read(9, at(monday.plusDays(1), 11))
        val h = Goals.history(g, monday.plusDays(2), t.now(), zone).single()
        assertEquals(7, h.value)
        assertEquals(true, h.partial)
    }

    @Test fun finishingWhilePausedKeepsWhatCountedBeforeThePause() {
        val t = Timeline(zone)
        var g = goal(GoalType.CHAPTERS, 30)
        t.read(4, at(monday, 9))
        g = Goals.pause(g, at(monday, 10), t.now())
        t.read(5, at(monday, 11))
        g = Goals.finish(g, at(monday, 12), t.now())
        t.read(5, at(monday, 13))
        assertEquals(4, Goals.history(g, monday.plusDays(1), t.now(), zone).single().value)
    }

    @Test fun pausesFromVersion223AreStillReadByDays() {
        // Pausado en la v1.0.223 el lunes (la pausa empezaba el martes) y reanudado ahora el jueves por la tarde: el martes
        // y el miércoles no cuentan; el lunes y el jueves enteros sí (las pausas antiguas solo sabían de días).
        val t = Timeline(zone)
        var g = goal(GoalType.CHAPTERS, 50).copy(state = GoalState.PAUSED.name, pauses = "${monday.toEpochDay() + 1}:")
        (0..3).forEach { t.read(1, at(monday.plusDays(it.toLong()), 9)) }
        g = Goals.resume(g, at(monday.plusDays(3), 18), t.now())
        assertEquals("${monday.toEpochDay() + 1}:${monday.toEpochDay() + 3}", g.pauses)
        assertEquals(2, Goals.progress(g, monday.plusDays(3), t.now())!!.value)
    }

    @Test fun pausesSurviveABackupAndRestoringTwice() {
        val t = Timeline(zone)
        var g = goal(GoalType.CHAPTERS, 30)
        t.read(10, at(monday, 9))
        g = Goals.pause(g, at(monday, 10), t.now())
        t.read(5, at(monday, 11))
        g = Goals.resume(g, at(monday, 12), t.now())
        val json = Json.encodeToString(ReadingGoalEntity.serializer(), g)
        val restored = Json.decodeFromString(ReadingGoalEntity.serializer(), Json.encodeToString(ReadingGoalEntity.serializer(), Json.decodeFromString(ReadingGoalEntity.serializer(), json)))
        assertEquals(g, restored)
        assertEquals(10, Goals.progress(restored, monday, t.now())!!.value)
    }
}
