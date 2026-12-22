package com.mangamanhwa.app.ui.detail

import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.mangamanhwa.app.ui.components.NavGuard
import kotlinx.serialization.Serializable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@Serializable internal data object RiseShelf
@Serializable internal data class RiseFicha(val id: Int)

/**
 * M4.4 §11 (pruebas 28–30 de §14): con las transiciones de `MainActivity` ([NavGuard.SheetMotion]) la ficha sabe cuándo
 * empieza y termina su subida ([trackRise] con [NavGuard.moving], lo mismo que usa la ficha real), la apertura se mide por
 * partes desde el toque y el cierre sigue igual. Reloj de Compose; nada se mide en un teléfono.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FichaOpeningM44Test {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var nav: NavHostController
    private val events = mutableListOf<Pair<String, Long>>()
    private val settledSeen = mutableListOf<Boolean>()

    private fun now() = rule.mainClock.currentTime

    private fun setUp() {
        rule.setContent {
            nav = rememberNavController()
            val motion = NavGuard.SheetMotion(isSheet = { it.hasRoute(RiseFicha::class) }, isOrigin = { it.hasRoute(RiseShelf::class) })
            NavHost(
                nav, startDestination = RiseShelf,
                enterTransition = motion.enter, exitTransition = motion.exit,
                popEnterTransition = motion.popEnter, popExitTransition = motion.popExit,
            ) {
                composable<RiseShelf> { entry ->
                    val settled = trackRise({ with(NavGuard) { moving() } }, { events += "estanteria-primer-fotograma" to now() }, { events += "estanteria-subida" to now() }, {})
                    settledSeen += settled
                    LazyColumn(Modifier.fillMaxSize().testTag("estanteria")) {
                        items(50) { i -> Text("Obra $i", Modifier.testTag("obra-$i").clickable { NavGuard.navigate(nav, entry, RiseFicha(i)) }) }
                    }
                }
                composable<RiseFicha> {
                    val settled = trackRise(
                        { with(NavGuard) { moving() } },
                        onFirstFrame = { events += "primer-fotograma" to now() },
                        onStart = { events += "empieza" to now() },
                        onEnd = { events += "termina" to now() },
                    )
                    Column(Modifier.fillMaxSize().testTag("ficha")) {
                        Text(if (settled) "lista" else "hueco", Modifier.testTag(if (settled) "capitulos" else "hueco"))
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun shown(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    /** 28: la ficha sabe que sube desde el primer fotograma y que acaba al llegar arriba (unos 160 ms); mientras, solo el hueco. */
    @Test fun t28_theFichaKnowsWhenItsRiseStartsAndEnds() {
        setUp()
        assertFalse("la pantalla de inicio no entra con animación", events.any { it.first == "estanteria-subida" })
        assertTrue(settledSeen.last())
        rule.mainClock.autoAdvance = false
        val tapped = now()
        rule.onNodeWithTag("obra-3").performClick()
        rule.mainClock.advanceTimeByFrame()
        var ms = 0L
        while (events.none { it.first == "termina" }) {
            if (shown("ficha")) assertTrue("mientras sube, el hueco reservado (sin rueda ni lista)", shown("hueco") || events.any { it.first == "termina" })
            rule.mainClock.advanceTimeBy(16)
            ms += 16
            check(ms < 2_000) { "la subida no termina" }
        }
        rule.mainClock.advanceTimeByFrame()
        assertTrue("al terminar, la lista", shown("capitulos"))
        val start = events.first { it.first == "empieza" }.second
        val end = events.first { it.first == "termina" }.second
        assertNotNull(events.firstOrNull { it.first == "primer-fotograma" })
        println("Subida de la ficha (reloj de Compose): empieza a ${start - tapped} ms del toque, termina a ${end - tapped} ms (${end - start} ms)")
        assertTrue("dura lo de la subida (${end - start} ms)", end - start in (NavGuard.SHEET_OPEN_MS - 32L)..(NavGuard.SHEET_OPEN_MS + 64L))
        rule.mainClock.autoAdvance = true
    }

    /** 30: el cierre sigue igual que en M4.3 (unos 140 ms) con la medición de la subida dentro de la ficha. */
    @Test fun t30_closingIsKept() {
        setUp()
        rule.onNodeWithTag("obra-1").performClick()
        rule.waitForIdle()
        assertTrue(shown("capitulos"))
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        var ms = 0L
        while (shown("ficha")) {
            rule.mainClock.advanceTimeBy(16)
            ms += 16
            check(ms < 2_000) { "la ficha no se cierra" }
        }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        println("Cierre de la ficha: $ms ms")
        assertTrue("cierre: $ms ms", ms in 96L..196L)
        assertTrue(shown("estanteria"))
        assertEquals("la ficha cerrada no vuelve a avisar", 1, events.count { it.first == "termina" })
    }

    /** 29: la medición separa las partes y cuenta desde el toque; sin títulos; explica sus dos métricas. */
    @Test fun t29_theOpeningIsMeasuredByPartsFromTheTap() {
        val t0 = System.nanoTime()
        val o = FichaOpening(again = false, startedAt = t0, tappedAt = t0 - 30_000_000L)
        assertEquals(30L, o.tapToModelMs)
        o.transitionStarted()
        assertTrue(o.inTransition)
        o.firstFrame()
        o.op("leer la lista guardada", 12)
        o.data()
        o.chapters(223, "lista guardada en el móvil")
        o.waited(90)
        o.transitionFrames.add(20.0)
        o.transitionEnded()
        assertFalse(o.inTransition)
        o.chaptersShown()
        o.frames.add(60.0)
        val firstEnd = o.transitionEndMs!!
        o.transitionEnded()
        assertEquals("solo cuenta el primer final", firstEnd, o.transitionEndMs)
        assertTrue("todo cuenta desde el toque", o.firstFrameMs!! >= 30)
        assertTrue(o.chaptersShownMs!! >= o.chaptersMs!!)
        val text = o.describe()
        listOf(
            "desde el toque: modelo 30 ms", "primer fotograma", "fin de la subida", "lista ", "(223, lista guardada en el móvil)",
            "esperó a la subida 90 ms", "primera fila compuesta", "leer la lista guardada 12 ms",
            "fotogramas en la subida 1 (con tirón 0", "después 1 (con tirón 1, muy lentos 1",
        ).forEach { assertTrue("«$it» en: $text", text.contains(it)) }
        // Sin saber el toque, se dice desde dónde se cuenta.
        assertTrue(FichaOpening(again = true, tappedAt = null).describe().contains("desde que se creó la ficha"))
        assertNull(FichaOpening(again = true, tappedAt = null).tapToModelMs)
        val report = FichaOpening.report()
        assertTrue(report.contains("más del doble de lo que dura un fotograma"))
        assertTrue(report.contains("más de 50 ms"))
        assertTrue(report.contains("El total no es una pérdida"))
    }
}
