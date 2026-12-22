package com.mangamanhwa.app

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * M5 §4.1 y §4.3 con la app entera y obras INVENTADAS ([DemoServer]): con la Biblioteca vacía, Inicio enseña por dónde
 * empezar y lleva a Descubrir; en una pantalla estrecha (360 dp) caben las seis pestañas y todas se pueden tocar.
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

    private fun settle(ms: Long) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { Thread.sleep(50); shadowOf(android.os.Looper.getMainLooper()).idle(); rule.waitForIdle() }
    }

    @Test fun emptyLibraryStartCardAndSixTabsOnASmallScreen() {
        ActivityScenario.launch(MainActivity::class.java).use {
            settle(1_500)
            rule.onNodeWithTag(HOME_START_TAG).assertIsDisplayed()
            rule.onNode(hasText("Descubrir") and hasClickAction() and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag(HOME_START_TAG))).performClick()
            settle(1_000)
            rule.onNodeWithTag("tab-top:Descubrir").assertIsDisplayed()
            // Las seis pestañas, por su nombre (en estrecho, las no elegidas lo dicen al lector de pantalla).
            listOf("Inicio", "Biblioteca", "Explorar", "Descubrir", "Calendario", "Ajustes").forEach { label ->
                val nodes = rule.onAllNodes(hasClickAction() and (hasText(label) or hasContentDescription(label))).fetchSemanticsNodes()
                assertTrue("falta la pestaña $label", nodes.isNotEmpty())
            }
            rule.onNode(hasClickAction() and hasContentDescription("Calendario")).performClick()
            settle(800)
            rule.onNodeWithTag("tab-top:Calendario").assertIsDisplayed()
            // De vuelta a Inicio: la tarjeta sigue (la Biblioteca sigue vacía).
            rule.onNode(hasClickAction() and hasContentDescription("Inicio")).performClick()
            settle(800)
            rule.onNodeWithTag(HOME_START_TAG).assertIsDisplayed()
        }
    }

    /** M5 §4.2: al volver a Explorar desde otra pestaña siguen la búsqueda y sus resultados (sin buscar de nuevo). */
    @Test fun exploreKeepsQueryAndResultsAcrossTabs() {
        ActivityScenario.launch(MainActivity::class.java).use {
            settle(1_500)
            rule.onNode(hasClickAction() and (hasText("Explorar") or hasContentDescription("Explorar")) and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag(HOME_START_TAG)).not()).performClick()
            settle(1_000)
            rule.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextInput("Faro")
            rule.onNode(androidx.compose.ui.test.hasSetTextAction()).performImeAction()
            settle(1_500)
            val title = server.works[3].title // «El Último Guardián del Faro»
            assertTrue(rule.onAllNodes(hasText(title)).fetchSemanticsNodes().isNotEmpty())
            val before = server.requests("/manga")
            rule.onNode(hasClickAction() and hasContentDescription("Calendario")).performClick()
            settle(800)
            rule.onNode(hasClickAction() and hasContentDescription("Explorar")).performClick()
            settle(800)
            rule.onNode(androidx.compose.ui.test.hasSetTextAction() and hasText("Faro")).assertIsDisplayed()
            assertTrue(rule.onAllNodes(hasText(title)).fetchSemanticsNodes().isNotEmpty())
            org.junit.Assert.assertEquals("no se busca otra vez", before, server.requests("/manga"))
        }
    }
}
