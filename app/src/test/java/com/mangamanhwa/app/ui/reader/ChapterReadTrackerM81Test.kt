package com.mangamanhwa.app.ui.reader

import com.mangamanhwa.app.ui.reader.ChapterReadTracker.Arrival
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * M8.1 §1.12: cómo se llega al final según lo que hace el usuario, de 1 a 25 páginas, por páginas sueltas y en doble
 * página (portada sola, pares, páginas panorámicas solas, total par e impar). Saltar con la barra al final (o al último
 * par) y pasar a la tarjeta nunca cuenta como leer; pasar todas las páginas, sin esperar nada entre ellas, sí.
 */
class ChapterReadTrackerM81Test {
    /** Lo que se ve en cada paso: páginas sueltas, o pares de la doble página con [alone] solas. */
    private fun layout(total: Int, double: Boolean, alone: Set<Int> = emptySet()): List<IntRange> {
        if (!double) return (0 until total).map { it..it }
        val out = mutableListOf(0..0)
        var p = 1
        while (p < total) {
            if (p in alone || p + 1 >= total || p + 1 in alone) { out += p..p; p += 1 } else { out += p..p + 1; p += 2 }
        }
        return out
    }

    /** Como la pantalla por páginas: [userDriven] salvo al abrir. */
    private fun ChapterReadTracker.show(view: IntRange, total: Int, userDriven: Boolean = true) =
        onView(view.last, endVisible = view.last >= total - 1, userDriven = userDriven, firstVisible = view.first)

    /** Abrir, saltar con la barra a la última página y pasar a la tarjeta del final. */
    private fun jumpToEnd(total: Int, views: List<IntRange>): List<Arrival?> {
        val t = ChapterReadTracker(total)
        t.show(views.first(), total, userDriven = false)
        t.onSeek(total - 1)
        return listOf(t.show(views.last(), total), t.onPastEnd())
    }

    /** Abrir y pasar todas las páginas (a la velocidad que sea) hasta la tarjeta del final. */
    private fun readAll(total: Int, views: List<IntRange>): Arrival? {
        val t = ChapterReadTracker(total)
        var arrival = t.show(views.first(), total, userDriven = false)
        views.drop(1).forEach { v -> t.show(v, total)?.let { arrival = it } }
        if (arrival != Arrival.NATURAL) arrival = t.onPastEnd() ?: arrival
        return arrival
    }

    private val layouts: List<Pair<String, (Int) -> List<IntRange>>> = listOf(
        "sueltas" to { n -> layout(n, double = false) },
        "doble" to { n -> layout(n, double = true) },
        "doble con panorámica" to { n -> layout(n, double = true, alone = setOf(n / 2)) },
        "doble con la última panorámica" to { n -> layout(n, double = true, alone = setOf(n - 1)) },
    )

    @Test fun jumpingToTheEndIsNeverReading() {
        for (total in 2..25) for ((name, of) in layouts) {
            val views = of(total)
            assertEquals("$name, $total páginas: ${views.last()}", listOf(Arrival.JUMP, Arrival.JUMP), jumpToEnd(total, views))
        }
    }

    @Test fun turningEveryPageIsReadingWhateverTheLength() {
        for (total in 1..25) for ((name, of) in layouts) {
            assertEquals("$name, $total páginas", Arrival.NATURAL, readAll(total, of(total)))
        }
    }

    @Test fun aSeekStillOnItsWayIsAJump() {
        // Se pidió el salto con la barra y se pasa a la tarjeta antes de ver dónde aterrizó.
        val t = ChapterReadTracker(5)
        t.show(0..0, 5, userDriven = false)
        t.onSeek(4)
        assertEquals(Arrival.JUMP, t.onPastEnd())
    }

    @Test fun afterAJumpReadingTheRestByHandCountsAgain() {
        for (total in listOf(5, 7, 12, 21, 25)) for ((name, of) in layouts) {
            val views = of(total)
            val t = ChapterReadTracker(total)
            t.show(views.first(), total, userDriven = false)
            // Salto al principio de la obra (segundo paso) y desde ahí se pasa página a página.
            t.onSeek(views[1].first)
            var arrival: Arrival? = null
            views.drop(1).forEach { v -> t.show(v, total)?.let { arrival = it } }
            if (arrival != Arrival.NATURAL) arrival = t.onPastEnd() ?: arrival
            assertEquals("$name, $total páginas", Arrival.NATURAL, arrival)
        }
    }

    @Test fun goingBackAfterAJumpAndReadingFromThereCounts() {
        // Doble página, 7 páginas: salto al último par, vuelve a mano al principio y lee hasta el final.
        val views = layout(7, double = true)
        val t = ChapterReadTracker(7)
        t.show(views.first(), 7, userDriven = false)
        t.onSeek(6)
        assertEquals(Arrival.JUMP, t.show(views.last(), 7))
        assertEquals(Arrival.JUMP, t.onPastEnd()) // aún no ha leído nada tras el salto: no se repite
        t.show(views.first(), 7)
        var arrival: Arrival? = null
        views.drop(1).forEach { v -> t.show(v, 7)?.let { arrival = it } }
        assertEquals(Arrival.NATURAL, arrival ?: t.onPastEnd())
    }
}
