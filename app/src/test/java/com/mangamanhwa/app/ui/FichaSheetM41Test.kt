package com.mangamanhwa.app.ui

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.mangamanhwa.app.ui.components.NavGuard
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@Serializable internal data object SheetShelf
@Serializable internal data object SheetSettings
@Serializable internal data class SheetFicha(val id: Int)

/**
 * M4.1 §8 (pruebas 23–24 de §13): con las transiciones de `MainActivity` ([NavGuard.SheetMotion]), la ficha abierta
 * desde una lista sube sin escala en 220–260 ms y baja al cerrarla (botón o gesto) en 180–220 ms; desde otras
 * pantallas sigue el fundido corto. Al volver, la lista conserva posición y filtro. Medido con el reloj de Compose.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FichaSheetM41Test {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var nav: NavHostController
    private lateinit var list: LazyListState

    private fun setUp() {
        rule.setContent {
            nav = rememberNavController()
            val motion = NavGuard.SheetMotion(isSheet = { it.hasRoute(SheetFicha::class) }, isOrigin = { it.hasRoute(SheetShelf::class) })
            NavHost(
                nav, startDestination = SheetShelf,
                enterTransition = motion.enter, exitTransition = motion.exit,
                popEnterTransition = motion.popEnter, popExitTransition = motion.popExit,
                predictivePopEnterTransition = motion.predictivePopEnter,
                predictivePopExitTransition = motion.predictivePopExit,
            ) {
                composable<SheetShelf> { entry ->
                    list = rememberLazyListState()
                    var filter by rememberSaveable { mutableStateOf("") }
                    Column(Modifier.fillMaxSize().testTag("estanteria")) {
                        Text("Filtro: $filter", Modifier.testTag("filtro").clickable { filter = "accion" })
                        Text("Ajustes", Modifier.testTag("ajustes").clickable { NavGuard.navigate(nav, entry, SheetSettings) })
                        LazyColumn(state = list, modifier = Modifier.fillMaxSize()) {
                            items(200) { i -> Text("Obra $i", Modifier.testTag("obra-$i").clickable { NavGuard.navigate(nav, entry, SheetFicha(i)) }) }
                        }
                    }
                }
                composable<SheetSettings> { entry ->
                    Column(Modifier.fillMaxSize().testTag("ajustes-pantalla")) {
                        Text("Obra de ajustes", Modifier.testTag("ajustes-obra").clickable { NavGuard.navigate(nav, entry, SheetFicha(999)) })
                    }
                }
                composable<SheetFicha> { entry ->
                    Column(Modifier.fillMaxSize().testTag("ficha")) { Text("Ficha ${entry.toRoute<SheetFicha>().id}") }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun shown(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun fichaTop(): Float = rule.onNodeWithTag("ficha").fetchSemanticsNode().boundsInRoot.top
    private fun fichaHeight(): Float = rule.onNodeWithTag("ficha").fetchSemanticsNode().boundsInRoot.height

    /** Abre la ficha y cuenta, fotograma a fotograma (16 ms), cuánto tarda en llegar arriba; devuelve (ms, alturas vistas). */
    private fun openMs(click: () -> Unit): Pair<Long, Set<Float>> {
        rule.mainClock.autoAdvance = false
        click()
        rule.mainClock.advanceTimeByFrame()
        val heights = HashSet<Float>()
        val tops = mutableListOf<Float>()
        var ms = 0L
        while (true) {
            rule.mainClock.advanceTimeBy(16)
            ms += 16
            if (shown("ficha")) { tops += fichaTop(); heights += fichaHeight() }
            if (tops.isNotEmpty() && tops.last() == 0f) break
            check(ms < 3_000) { "la ficha no llega arriba" }
        }
        assertTrue("sube desde abajo", tops.first() > 0f)
        assertTrue("sube sin volver atrás", tops.zipWithNext().all { (a, b) -> b <= a })
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        return ms to heights
    }

    /**
     * Cierra y devuelve (arranque, movimiento) en ms: los fotogramas en que la ficha aún tapa todo mientras se
     * compone la lista, y desde que empieza a bajar hasta que desaparece.
     */
    private fun closeMs(gesture: Boolean): Pair<Long, Long> {
        rule.mainClock.autoAdvance = false
        val dispatcher = rule.activity.onBackPressedDispatcher
        if (gesture) {
            rule.runOnUiThread { dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 800f, 0f, BackEventCompat.EDGE_LEFT)) }
            rule.mainClock.advanceTimeByFrame()
            for (p in listOf(0.1f, 0.2f, 0.3f)) {
                rule.runOnUiThread { dispatcher.dispatchOnBackProgressed(BackEventCompat(p * 1000f, 800f, p, BackEventCompat.EDGE_LEFT)) }
                rule.mainClock.advanceTimeByFrame()
                assertTrue("mientras se arrastra, la ficha sigue", shown("ficha"))
            }
        }
        rule.runOnUiThread { dispatcher.onBackPressed() }
        var ms = 0L
        var start = -1L
        var lastTop = -1f
        while (shown("ficha")) {
            val top = fichaTop()
            if (top > 0f && start < 0) start = ms
            // En cuanto la ficha deja ver algo de lo de debajo, es la lista (nunca una pantalla vacía).
            if (top > 0f) assertTrue("la lista está debajo", shown("estanteria"))
            assertTrue("baja sin pausas ni saltos atrás", top >= lastTop)
            lastTop = top
            rule.mainClock.advanceTimeBy(16)
            ms += 16
            check(ms < 3_000) { "la ficha no se cierra" }
        }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        if (start < 0) start = ms
        return start to ms - start
    }

    // ---- 23: transición de las fichas ----

    @Test fun t23_fichaSlidesUpAndDownWithoutScale() {
        setUp()
        val (open, heights) = openMs { rule.onNodeWithTag("obra-3").performClick() }
        println("Ficha (ms): apertura $open")
        // M4.2 §6 (objetivo nuevo): subida de 150 a 180 ms, medido (en pasos de 16 ms).
        assertTrue("apertura: $open ms", open in 150L..180L)
        assertEquals("sin escala: la misma altura en todos los fotogramas", 1, heights.size)
        rule.onNodeWithText("Ficha 3").assertExists()

        val (buttonStart, button) = closeMs(gesture = false)
        openMs { rule.onNodeWithTag("obra-4").performClick() }
        val (gestureStart, gesture) = closeMs(gesture = true)
        println("Ficha (ms): cierre con botón $buttonStart + $button, con gesto $gestureStart + $gesture")
        // M4.2 §6: bajada de 120 a 160 ms (más un fotograma por medir en pasos de 16 ms); con el gesto, lo que queda tras soltar.
        assertTrue("cierre con botón: $button ms", button in 120L..176L)
        assertTrue("cierre con gesto: $gesture ms", gesture in 16L..176L)
        // Arranque: como mucho 4 fotogramas (componer la lista de debajo), con la ficha tapando todo.
        assertTrue("arranque con botón: $buttonStart ms", buttonStart <= 64L)
        assertTrue("arranque con gesto: $gestureStart ms", gestureStart <= 64L)

        // Desde otra pantalla (Ajustes, en la app) no cambia: el fundido corto de siempre.
        rule.onNodeWithTag("ajustes").performClick()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("ajustes-obra").performClick()
        rule.mainClock.advanceTimeByFrame()
        rule.mainClock.advanceTimeBy(48)
        assertEquals("sin subir: aparece en su sitio", 0f, fichaTop())
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
    }

    // ---- 24: posición y filtros al volver ----

    @Test fun t24_listKeepsPositionAndFilterAfterClosing() {
        setUp()
        rule.onNodeWithTag("filtro").performClick()
        runBlocking { rule.runOnUiThread { runBlocking { list.scrollToItem(60) } } }
        rule.waitForIdle()
        repeat(4) { n ->
            openMs { rule.onNodeWithTag("obra-${61 + n}").performClick() }
            closeMs(gesture = n % 2 == 1)
            assertEquals(60, list.firstVisibleItemIndex)
            rule.onNodeWithText("Filtro: accion").assertExists()
            assertEquals("solo queda la lista en la pila", 1, nav.currentBackStack.value.count { it.destination.navigatorName == "composable" })
        }
    }
}
