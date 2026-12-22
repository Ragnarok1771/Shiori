package com.mangamanhwa.app.data.stats

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * M7.1 §1.2–1.3: tiempo de lectura con un reloj controlable (sin esperar minutos reales). El margen de una pausa cuenta
 * desde la última interacción, la duración no depende de la hora del teléfono y el guardado periódico no cuenta nada dos
 * veces ni sigue sumando pasado el margen.
 */
class ReadingTimerM71Test {
    private val chile = ZoneId.of("America/Santiago")
    private var mono = 0L
    private var wall = 0L
    private val timer = ReadingTimer({ mono }, { wall })

    private fun at(text: String) = LocalDateTime.parse(text).atZone(chile).toInstant().toEpochMilli()
    private fun wait(min: Double) {
        val ms = (min * 60_000).toLong()
        mono += ms
        wall += ms
    }
    private fun minutes(spans: List<ReadingSpan>) = spans.sumOf { it.end - it.start } / 60_000.0
    private fun byDay(spans: List<ReadingSpan>): Map<String, Double> {
        val out = sortedMapOf<String, Double>()
        spans.forEach { s ->
            splitByDay(s.start, s.end, chile).forEach { (day, ms) ->
                out.merge(java.time.LocalDate.ofEpochDay(day).toString(), ms / 60_000.0, Double::plus)
            }
        }
        return out
    }

    @Test fun pauseAcrossMidnightCountsFromTheLastInteraction() {
        wall = at("2026-10-14T23:58:00")
        timer.touch("w")
        wait(12.0) // siguiente interacción a las 00:10
        timer.touch("w")
        timer.stop()
        // Antes: los 3 min se contaban hacia el final (00:07–00:10) y caían enteros en el día siguiente.
        assertEquals(mapOf("2026-10-14" to 2.0, "2026-10-15" to 1.0), byDay(timer.take()))
    }

    @Test fun shortPausesCountWholeAndLongOnesOnlyThreeMinutes() {
        wall = at("2026-10-14T10:00:00")
        timer.touch("w")
        wait(2.0); timer.touch("w") // 2 min: cuenta entera
        wait(10.0); timer.touch("w") // 10 min sin tocar: solo 3
        wait(1.0); timer.stop() // 1 min más hasta salir del lector
        assertEquals(6.0, minutes(timer.take()), 0.001)
    }

    @Test fun scrollingInsideOneLongImageKeepsCounting() {
        // Una imagen vertical larga: no se cambia de página, pero cada desplazamiento es una interacción.
        wall = at("2026-10-14T10:00:00")
        timer.touch("w")
        repeat(20) { wait(0.5); timer.touch("w") }
        timer.stop()
        assertEquals(10.0, minutes(timer.take()), 0.001)
    }

    @Test fun manyTouchesPerFrameMakeOneSpan() {
        wall = at("2026-10-14T10:00:00")
        repeat(10_000) { mono += 16; wall += 16; timer.touch("w") } // ~160 s de fotogramas
        timer.stop()
        val spans = timer.take()
        assertEquals(1, spans.size)
        assertEquals(159_984L, spans[0].end - spans[0].start)
    }

    @Test fun checkpointSavesEveryMinuteWithoutCountingTwiceOrPastTheMargin() {
        wall = at("2026-10-14T10:00:00")
        timer.touch("w")
        val saved = ArrayList<ReadingSpan>()
        // Guardado cada minuto durante 10 min sin tocar nada: solo los 3 min del margen, repartidos sin repetirse.
        repeat(10) { wait(1.0); timer.checkpoint(); saved += timer.take() }
        assertEquals(3.0, minutes(saved), 0.001)
        assertEquals(3, saved.size)
        saved.zipWithNext().forEach { (a, b) -> assertEquals(a.end, b.start) }
        // Y el guardado no cuenta como interacción: al salir no se suma nada más.
        timer.stop()
        assertTrue(timer.take().isEmpty())
    }

    @Test fun checkpointThenTouchContinuesWithoutGapsOrOverlap() {
        wall = at("2026-10-14T10:00:00")
        timer.touch("w")
        wait(1.0); timer.checkpoint()
        val first = timer.take()
        wait(0.5); timer.touch("w")
        wait(0.5); timer.stop()
        val rest = timer.take()
        assertEquals(2.0, minutes(first + rest), 0.001)
        assertEquals(first.last().end, rest.first().start)
    }

    @Test fun lockingTheScreenOrLeavingTheAppStopsCounting() {
        wall = at("2026-10-14T10:00:00")
        timer.touch("w")
        wait(1.0); timer.stop() // pantalla bloqueada / otra app
        wait(30.0) // 30 min fuera
        timer.checkpoint() // un guardado tardío no suma nada
        timer.touch("w") // vuelve al lector
        wait(1.0); timer.stop()
        assertEquals(2.0, minutes(timer.take()), 0.001)
    }

    @Test fun changingWorkClosesTheSpanAndAttributesEachPart() {
        wall = at("2026-10-14T10:00:00")
        timer.touch("a")
        wait(2.0); timer.touch("b")
        wait(1.0); timer.stop()
        val spans = timer.take()
        assertEquals(listOf("a", "b"), spans.map { it.workId })
        assertEquals(listOf(2.0, 1.0), spans.map { (it.end - it.start) / 60_000.0 })
    }

    @Test fun workResolvedLaterKeepsTheWholeSpan() {
        wall = at("2026-10-14T10:00:00")
        timer.touch(null) // capítulo abierto antes de saber la obra
        wait(1.0); timer.touch("w")
        wait(1.0); timer.stop()
        val spans = timer.take()
        assertEquals(1, spans.size)
        assertEquals("w", spans[0].workId)
    }

    @Test fun deviceClockChangesDoNotStretchOrShrinkTheTime() {
        wall = at("2026-10-14T10:00:00")
        timer.touch("w")
        wait(1.0)
        wall -= 3_600_000 // el usuario atrasa la hora del teléfono una hora
        timer.touch("w")
        wait(1.0)
        wall += 7_200_000 // y luego la adelanta dos
        timer.stop()
        val spans = timer.take()
        assertEquals(2.0, minutes(spans), 0.001)
        // La fecha del tramo es la del momento en que empezó (no salta con el reloj).
        assertEquals(at("2026-10-14T10:00:00"), spans.first().start)
    }

    @Test fun chileSpringForwardSplitsByRealDays() {
        // 6 de septiembre de 2026: en Chile las 0:00 pasan a la 1:00. Última interacción 23:58 del día 5.
        wall = at("2026-09-05T23:58:00")
        timer.touch("w")
        wait(12.0) // 12 minutos reales después (en el reloj, las 1:10)
        timer.touch("w")
        timer.stop()
        assertEquals(mapOf("2026-09-05" to 2.0, "2026-09-06" to 1.0), byDay(timer.take()))
    }

    @Test fun chileFallBackCountsTheRepeatedHourOnce() {
        // 5 de abril de 2026: en Chile las 0:00 vuelven a las 23:00 del día 4. Lectura continua de 70 min reales.
        wall = at("2026-04-04T23:30:00")
        timer.touch("w")
        repeat(70) { wait(1.0); timer.touch("w") }
        timer.stop()
        val days = byDay(timer.take())
        assertEquals(70.0, days.values.sum(), 0.001)
        // Del 4: de 23:30 a 0:00 (30 min) más la hora repetida 23:00–0:00 (60 min) no caben en 70; se queda todo en el 4.
        assertEquals(mapOf("2026-04-04" to 70.0), days)
    }
}
