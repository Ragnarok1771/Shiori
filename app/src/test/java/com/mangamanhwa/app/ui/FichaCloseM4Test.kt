package com.mangamanhwa.app.ui

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.mangamanhwa.app.ui.components.NavGuard
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@Serializable internal data object ShelfTab
@Serializable internal data class Ficha(val id: Int)

/**
 * M4, complemento «velocidad de cierre de las fichas». Una lista (como Biblioteca, Inicio, Explorar,
 * Historial, Calendario o Colecciones: todas cuelgan del mismo NavHost y usan sus transiciones) y una ficha,
 * con las mismas transiciones que `MainActivity` ([NavGuard]). Se mide, con el reloj de Compose, cuánto
 * tarda la ficha en desaparecer al volver atrás con el botón y con el gesto (atrás predictivo), antes
 * (transiciones de serie de la navegación para el gesto) y ahora; y que la lista conserva su posición y su
 * filtro, responde al momento y no queda nunca una pantalla vacía.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FichaCloseM4Test {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var nav: NavHostController
    private lateinit var list: LazyListState
    private var shelfEntry: NavBackStackEntry? = null
    private val opened = mutableListOf<Int>()

    private val beforeMode = mutableStateOf(false)
    private var contentSet = false

    private fun setUp(before: Boolean = false) {
        beforeMode.value = before
        if (contentSet) { rule.waitForIdle(); return }
        contentSet = true
        rule.setContent {
          val before by beforeMode
          key(before) {
            nav = rememberNavController()
            val popEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition =
                if (before) NavGuard.enter else NavGuard.popEnter
            val popExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition =
                if (before) NavGuard.exit else NavGuard.popExit
            if (before) {
                // Como hasta v1.0.150: el gesto usaba las transiciones de serie de la navegación.
                NavHost(
                    nav, startDestination = ShelfTab,
                    enterTransition = NavGuard.enter, exitTransition = NavGuard.exit,
                    popEnterTransition = popEnter, popExitTransition = popExit,
                ) { graph() }
            } else {
                NavHost(
                    nav, startDestination = ShelfTab,
                    enterTransition = NavGuard.enter, exitTransition = NavGuard.exit,
                    popEnterTransition = popEnter, popExitTransition = popExit,
                    predictivePopEnterTransition = NavGuard.predictivePopEnter,
                    predictivePopExitTransition = NavGuard.predictivePopExit,
                ) { graph() }
            }
          }
        }
        rule.waitForIdle()
    }

    private fun androidx.navigation.NavGraphBuilder.graph() {
        composable<ShelfTab> { entry ->
            shelfEntry = entry
            list = rememberLazyListState()
            var filter by rememberSaveable { mutableStateOf("") }
            Column(Modifier.fillMaxSize().testTag("estanteria")) {
                Text("Filtro: $filter", Modifier.testTag("filtro").clickable { filter = "accion" })
                LazyColumn(state = list, modifier = Modifier.fillMaxSize()) {
                    items(200) { i ->
                        Text("Obra $i", Modifier.testTag("obra-$i").clickable {
                            if (NavGuard.navigate(nav, entry, Ficha(i))) opened += i
                        })
                    }
                }
            }
        }
        composable<Ficha> { entry ->
            Column(Modifier.fillMaxSize().testTag("ficha")) {
                Text("Ficha ${entry.toRoute<Ficha>().id}")
                Text("Atrás", Modifier.testTag("ficha-atras").clickable { NavGuard.back(nav, entry) })
            }
        }
    }

    private fun fichaShown() = rule.onAllNodesWithTag("ficha").fetchSemanticsNodes().isNotEmpty()
    private fun shelfShown() = rule.onAllNodesWithTag("estanteria").fetchSemanticsNodes().isNotEmpty()

    private fun openFicha(i: Int) {
        rule.onNodeWithTag("obra-$i").performClick()
        rule.waitForIdle()
        assertTrue(fichaShown())
    }

    /**
     * Vuelve atrás y cuenta, fotograma a fotograma (16 ms), hasta que la ficha deja de dibujarse. En cada
     * fotograma hay algo en pantalla: la ficha, la lista o las dos (nunca una pantalla vacía).
     */
    private fun closeMs(gesture: Boolean): Long {
        rule.mainClock.autoAdvance = false
        val dispatcher = rule.activity.onBackPressedDispatcher
        if (gesture) {
            // El dedo entra por el borde y arrastra un poco antes de soltar (lo de antes de soltar no cuenta:
            // va al ritmo del dedo).
            rule.runOnUiThread { dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 800f, 0f, BackEventCompat.EDGE_LEFT)) }
            rule.mainClock.advanceTimeByFrame()
            for (p in listOf(0.05f, 0.1f, 0.2f, 0.3f)) {
                rule.runOnUiThread { dispatcher.dispatchOnBackProgressed(BackEventCompat(p * 1000f, 800f, p, BackEventCompat.EDGE_LEFT)) }
                rule.mainClock.advanceTimeByFrame()
                assertTrue("mientras se arrastra, la ficha sigue", fichaShown())
            }
        }
        rule.runOnUiThread { dispatcher.onBackPressed() }
        var ms = 0L
        while (fichaShown()) {
            assertTrue("siempre hay algo en pantalla", fichaShown() || shelfShown())
            rule.mainClock.advanceTimeBy(16)
            ms += 16
            check(ms < 5_000) { "la ficha no se cierra" }
        }
        assertTrue("al cerrar queda la lista", shelfShown())
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        return ms
    }

    @Test fun k01_closingTakesAbout150msWithTheButtonAndWithTheGesture() {
        setUp(before = true)
        openFicha(3)
        val beforeButton = closeMs(gesture = false)
        openFicha(3)
        val beforeGesture = closeMs(gesture = true)

        setUp(before = false)
        openFicha(3)
        val afterButton = closeMs(gesture = false)
        openFicha(3)
        val afterGesture = closeMs(gesture = true)

        println("Cierre de la ficha (ms) — antes: botón $beforeButton, gesto $beforeGesture · ahora: botón $afterButton, gesto $afterGesture")
        // Ahora: entre 120 y 180 ms (más un fotograma de margen por la medida en pasos de 16 ms).
        assertTrue("botón: $afterButton ms", afterButton in 96..196)
        assertTrue("gesto: $afterGesture ms", afterGesture in 96..196)
        // Antes, el gesto (el de Android 16) tardaba bastante más: esa era la lentitud.
        assertTrue("antes el gesto tardaba más ($beforeGesture ms)", beforeGesture >= afterGesture + 150)
    }

    @Test fun k02_openAndCloseManyTimesInARow() {
        setUp()
        repeat(12) { n ->
            openFicha(n)
            rule.onNodeWithText("Ficha $n").assertExists()
            val ms = closeMs(gesture = n % 2 == 0)
            assertTrue(ms <= 196)
            assertFalse(fichaShown())
            assertTrue(shelfShown())
            assertEquals("solo queda la lista en la pila", 1, nav.currentBackStack.value.count { it.destination.navigatorName == "composable" })
        }
        assertEquals((0 until 12).toList(), opened)
    }

    @Test fun k03_theListKeepsItsPositionAndFilter() {
        setUp()
        rule.onNodeWithTag("filtro").performClick()
        rule.runOnIdle { runBlocking { list.scrollToItem(80, 12) } }
        rule.waitForIdle()
        openFicha(82)
        closeMs(gesture = true)
        rule.onNodeWithText("Filtro: accion").assertExists()
        rule.runOnIdle {
            assertEquals("misma posición", 80, list.firstVisibleItemIndex)
            assertEquals(12, list.firstVisibleItemScrollOffset)
        }
        openFicha(84)
        closeMs(gesture = false)
        rule.runOnIdle { assertEquals(80, list.firstVisibleItemIndex) }
        rule.onNodeWithText("Filtro: accion").assertExists()
    }

    @Test fun k04_thePreviousScreenRespondsAtOnceAndADoubleBackClosesOnlyTheFicha() {
        setUp()
        openFicha(1)
        rule.mainClock.autoAdvance = false
        // Dos toques seguidos en «atrás» de la ficha: solo se cierra la ficha.
        rule.onNodeWithTag("ficha-atras").performClick()
        rule.onNodeWithTag("ficha-atras").performClick()
        assertTrue("la lista es la activa desde el primer instante", NavGuard.isActive(nav, shelfEntry!!))
        // Sin esperar a que acabe el fundido, un toque en la lista abre otra ficha.
        rule.mainClock.advanceTimeByFrame()
        rule.onNodeWithTag("obra-2").performClick()
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertEquals(listOf(1, 2), opened)
        rule.onNodeWithText("Ficha 2").assertExists()
        assertTrue(nav.currentBackStackEntry?.destination?.route.orEmpty().contains("Ficha"))
        assertTrue(nav.previousBackStackEntry?.destination?.route.orEmpty().contains("ShelfTab"))
    }

    @Test fun k05_theGestureFollowsTheFingerAndCanBeCancelled() {
        setUp()
        openFicha(5)
        rule.mainClock.autoAdvance = false
        val dispatcher = rule.activity.onBackPressedDispatcher
        rule.runOnUiThread { dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 800f, 0f, BackEventCompat.EDGE_LEFT)) }
        rule.mainClock.advanceTimeByFrame()
        for (p in listOf(0.1f, 0.2f, 0.3f, 0.4f)) {
            rule.runOnUiThread { dispatcher.dispatchOnBackProgressed(BackEventCompat(p * 1000f, 800f, p, BackEventCompat.EDGE_LEFT)) }
            repeat(2) { rule.mainClock.advanceTimeByFrame() }
        }
        // A mitad de gesto la ficha sigue (va al ritmo del dedo) y nada se ha cerrado todavía.
        assertTrue(fichaShown())
        assertTrue(nav.currentBackStackEntry?.destination?.route.orEmpty().contains("Ficha"))
        // Si se arrepiente, la ficha se queda y sigue abierta.
        rule.runOnUiThread { dispatcher.dispatchOnBackCancelled() }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertTrue(fichaShown())
        assertTrue(nav.currentBackStackEntry?.destination?.route.orEmpty().contains("Ficha"))
    }
}
