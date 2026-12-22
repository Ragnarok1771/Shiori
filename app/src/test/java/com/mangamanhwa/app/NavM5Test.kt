package com.mangamanhwa.app

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.mangamanhwa.app.ui.home.HOME_START_TAG
import com.mangamanhwa.app.ui.tutorials.WelcomeGate
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * M5 §4.1 y M5.1 §1–2 con la app entera y obras INVENTADAS ([DemoServer]): con la Biblioteca vacía, Inicio enseña por
 * dónde empezar (sin Descubrir, retirado); en una pantalla estrecha (360 dp) caben las cinco pestañas, en el orden de
 * siempre, con su nombre a la vista, y todas se pueden tocar.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h740dp-xhdpi")
class NavM5Test {
    @get:Rule val rule = createEmptyComposeRule()

    private val app: Context = ApplicationProvider.getApplicationContext()
    private val server = DemoServer()

    @Before fun setUp() {
        AppContainer.testInterceptor = server
        runCatching { androidx.work.WorkManager.initialize(app, androidx.work.Configuration.Builder().setExecutor { }.setTaskExecutor { }.build()) }
        WelcomeGate.testInstallTimes = 1L to 2L
        val cm = app.getSystemService(android.net.ConnectivityManager::class.java)
        val caps = org.robolectric.shadows.ShadowNetworkCapabilities.newInstance()
        shadowOf(caps).addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowOf(cm).setNetworkCapabilities(cm.activeNetwork, caps)
        runBlocking { app.appContainer.settings.setWelcomeSeen() }
    }

    @After fun tearDown() {
        AppContainer.testInterceptor = null
        WelcomeGate.testInstallTimes = null
    }

    /** Una pestaña de la barra inferior (rol «pestaña»), por su nombre. */
    private fun tab(label: String) = androidx.compose.ui.test.SemanticsMatcher.expectValue(
        androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab,
    ) and hasText(label)

    private fun settle(ms: Long) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { Thread.sleep(50); shadowOf(android.os.Looper.getMainLooper()).idle(); rule.waitForIdle() }
    }

    @Test fun emptyLibraryStartCardAndFiveTabsOnASmallScreen() {
        ActivityScenario.launch(MainActivity::class.java).use {
            settle(1_500)
            rule.onNodeWithTag(HOME_START_TAG).assertIsDisplayed()
            // La tarjeta lleva a Explorar, Extensiones y Tutoriales; ya no hay botón de Descubrir.
            val inCard = androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag(HOME_START_TAG))
            assertEquals(0, rule.onAllNodes(hasText("Descubrir") and inCard).fetchSemanticsNodes().size)
            // Exactamente cinco pestañas, en este orden y con su nombre visible (también en 360 dp).
            val order = listOf("Inicio", "Biblioteca", "Explorar", "Calendario", "Ajustes")
            val tabs = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.expectValue(
                androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab,
            ) and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag(BOTTOM_BAR_TAG))).fetchSemanticsNodes()
            assertEquals(5, tabs.size)
            val lefts = order.map { label ->
                rule.onNode(tab(label)).assertIsDisplayed()
                rule.onNode(hasText(label) and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag(BOTTOM_BAR_TAG))).assertIsDisplayed()
                rule.onNode(tab(label)).fetchSemanticsNode().boundsInRoot
            }
            assertEquals("de izquierda a derecha", lefts.sortedBy { it.left }, lefts)
            val widths = lefts.map { it.width }
            assertTrue("repartidas por igual: $widths", widths.max() - widths.min() <= 2f)
            assertEquals(0, rule.onAllNodes(tab("Descubrir")).fetchSemanticsNodes().size)
            rule.onNode(tab("Calendario")).performClick()
            settle(800)
            rule.onNodeWithTag("tab-top:Calendario").assertIsDisplayed()
            // Atrás desde una pestaña vuelve a Inicio, y la tarjeta sigue (la Biblioteca sigue vacía).
            it.onActivity { a -> a.onBackPressedDispatcher.onBackPressed() }
            settle(800)
            rule.onNodeWithTag(HOME_START_TAG).assertIsDisplayed()
            order.drop(1).forEach { label -> rule.onNode(tab(label)).performClick(); settle(400); rule.onNodeWithTag("tab-top:$label").assertIsDisplayed() }
        }
    }

    /** M5.1 §1.1: no queda nada de Descubrir que se pueda abrir o que consulte en segundo plano. */
    @Test fun discoverIsGoneForGood() {
        listOf(
            "com.mangamanhwa.app.DiscoverRoute",
            "com.mangamanhwa.app.ui.discover.DiscoverViewModel",
            "com.mangamanhwa.app.ui.discover.DiscoverScreenKt",
            "com.mangamanhwa.app.data.discover.Recommender",
        ).forEach { name -> assertTrue("$name sigue existiendo", runCatching { Class.forName(name) }.isFailure) }
        assertTrue(com.mangamanhwa.app.data.MangaRepository::class.java.declaredMethods.none { it.name.startsWith("recommendations") })
        assertTrue(com.mangamanhwa.app.data.tutorials.Tutorials.categories.none { it.id == "descubrir" })
        assertTrue(com.mangamanhwa.app.data.tutorials.TutorialTarget.entries.none { it.name == "DISCOVER" })
        // Recorrer todas las pestañas no pide a MangaDex búsquedas de recomendaciones: las de Descubrir pedían 30 obras
        // filtrando por géneros o por fecha de alta (Explorar pide 30 sin esos filtros; Inicio, 40 o 60).
        ActivityScenario.launch(MainActivity::class.java).use {
            settle(1_500)
            listOf("Biblioteca", "Explorar", "Calendario", "Ajustes", "Inicio").forEach { rule.onNode(tab(it)).performClick(); settle(600) }
            val asked = server.requestUrls().filter { it.encodedPath == "/manga" && it.queryParameter("limit") == "30" &&
                (it.queryParameterValues("includedTags[]").isNotEmpty() || it.queryParameter("createdAtSince") != null) }
            assertEquals("$asked", 0, asked.size)
        }
    }

    /**
     * M5.1 §3: las pestañas de la Biblioteca son cinco iconos en espacios iguales (la tercera en el centro), todos a la
     * vista en 360 dp, con su nombre para TalkBack, la elegida marcada, y el nombre al mantener pulsado.
     */
    @Test fun libraryTabsAreFiveCenteredIconsWithNames() {
        ActivityScenario.launch(MainActivity::class.java).use {
            settle(1_500)
            rule.onNode(tab("Biblioteca")).performClick()
            settle(1_000)
            val labels = listOf("Biblioteca", "Colecciones", "Historial", "Descargas", "Resumen")
            val tag: (String) -> String = { com.mangamanhwa.app.ui.library.libraryTabTag(it) }
            val boxes = labels.map { label ->
                val node = rule.onNodeWithTag(tag(label))
                node.assertIsDisplayed()
                node.assert(hasContentDescription(label))
                // Nombre, tocar y mantener pulsado en el mismo elemento de TalkBack (ninguno aparte sin nombre).
                node.assert(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.OnLongClick))
                node.assert(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.OnClick))
                node.fetchSemanticsNode().boundsInRoot
            }
            // Sin texto visible en la fila: solo iconos.
            labels.forEach { label ->
                assertEquals(0, rule.onAllNodes(hasText(label) and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag(tag(label)))).fetchSemanticsNodes().size)
            }
            val widths = boxes.map { it.width }
            assertTrue("anchuras iguales: $widths", widths.max() - widths.min() <= 2f)
            assertTrue("de izquierda a derecha", boxes.zipWithNext().all { (a, b) -> a.right <= b.left + 1f })
            val screen = rule.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().maxBy { it.boundsInRoot.width }.boundsInRoot
            assertEquals("la tercera, en el centro", screen.center.x, boxes[2].center.x, 2f)
            assertTrue("zona táctil de 48 dp", boxes.all { it.height >= 48f * 2f - 1f }) // xhdpi: 1 dp = 2 px
            assertTrue("ocupan toda la anchura", boxes.first().left <= 1f && boxes.last().right >= screen.right - 1f)
            rule.onNodeWithTag(tag("Biblioteca")).assertIsSelected()
            labels.drop(1).forEach { label ->
                rule.onNodeWithTag(tag(label)).performTouchInput { click() }
                settle(600)
                rule.onNodeWithTag(tag(label)).assertIsSelected()
                labels.filter { it != label }.forEach { rule.onNodeWithTag(tag(it)).assertIsNotSelected() }
            }
            val unnamed = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.OnLongClick) and
                androidx.compose.ui.test.SemanticsMatcher.keyNotDefined(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription) and
                androidx.compose.ui.test.SemanticsMatcher.keyNotDefined(androidx.compose.ui.semantics.SemanticsProperties.Text)).fetchSemanticsNodes()
            assertEquals("elementos con «mantener pulsado» sin nombre", 0, unnamed.size)
            // Con el dedo, tocar no saca ningún nombre; mantener pulsado, sí (el del apartado pulsado).
            val tooltip = androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.isPopup())
            assertEquals(0, rule.onAllNodes(hasText("Colecciones") and tooltip).fetchSemanticsNodes().size)
            rule.onNodeWithTag(tag("Colecciones")).performTouchInput { longClick() }
            settle(600)
            assertEquals(1, rule.onAllNodes(hasText("Colecciones") and tooltip).fetchSemanticsNodes().size)
        }
    }

    /** M5 §4.2: al volver a Explorar desde otra pestaña siguen la búsqueda y sus resultados (sin buscar de nuevo). */
    @Test fun exploreKeepsQueryAndResultsAcrossTabs() {
        ActivityScenario.launch(MainActivity::class.java).use {
            settle(1_500)
            rule.onNode(tab("Explorar")).performClick()
            settle(1_000)
            rule.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextInput("Faro")
            rule.onNode(androidx.compose.ui.test.hasSetTextAction()).performImeAction()
            settle(1_500)
            val title = server.works[3].title // «El Último Guardián del Faro»
            assertTrue(rule.onAllNodes(hasText(title)).fetchSemanticsNodes().isNotEmpty())
            val before = server.requests("/manga")
            rule.onNode(tab("Calendario")).performClick()
            settle(800)
            rule.onNode(tab("Explorar")).performClick()
            settle(800)
            rule.onNode(androidx.compose.ui.test.hasSetTextAction() and hasText("Faro")).assertIsDisplayed()
            assertTrue(rule.onAllNodes(hasText(title)).fetchSemanticsNodes().isNotEmpty())
            org.junit.Assert.assertEquals("no se busca otra vez", before, server.requests("/manga"))
        }
    }
}
