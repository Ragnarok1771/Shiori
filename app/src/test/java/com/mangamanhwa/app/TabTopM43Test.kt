package com.mangamanhwa.app

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.test.core.app.ActivityScenario
import com.mangamanhwa.app.data.SettingsRepository
import com.mangamanhwa.app.ui.tutorials.WelcomeGate
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * M4.3 §15 con la app entera: la barra superior de una pestaña llega con su pantalla. Se recorre la transición desde
 * Inicio fotograma a fotograma (reloj de Compose) y en ninguno hay una barra «Biblioteca» fuera de la pantalla de
 * Biblioteca (antes la barra común aparecía sola, encima de Inicio que aún se desvanecía). Inicio sigue sin barra.
 * Comprobación estructural en Robolectric: no mide cómo se ve en un teléfono.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class TabTopM43Test {
    @get:Rule val rule = createEmptyComposeRule()

    @After fun reset() {
        WelcomeGate.testInstallTimes = null
    }

    private val anyTabTop = SemanticsMatcher("dentro de una pestaña con barra") { n ->
        n.config.getOrElseNullable(SemanticsProperties.TestTag) { null }?.startsWith("tab-top:") == true
    }

    private fun titlesOutsideTheirScreen(title: String): Int {
        val all = rule.onAllNodes(hasText(title), useUnmergedTree = true).fetchSemanticsNodes().size
        val inside = rule.onAllNodes(hasText(title) and hasAnyAncestor(hasTestTag("tab-top:$title")), useUnmergedTree = true)
            .fetchSemanticsNodes().size
        val tab = rule.onAllNodes(hasText(title) and hasAnyAncestor(hasClickAction()) and !hasAnyAncestor(anyTabTop), useUnmergedTree = true)
            .fetchSemanticsNodes().size
        return all - inside - tab
    }

    @Test fun theTabBarArrivesWithItsScreenAndHomeHasNone() {
        runBlocking { SettingsRepository(RuntimeEnvironment.getApplication()).setWelcomeSeen() }
        WelcomeGate.testInstallTimes = 1_000L to 1_000L
        val s = ActivityScenario.launch(MainActivity::class.java)
        rule.waitUntil(10_000) { runCatching { rule.onNodeWithTag("home_tutorials").assertExists() }.isSuccess }
        assertTrue("Inicio no lleva barra superior", rule.onAllNodes(anyTabTop).fetchSemanticsNodes().isEmpty())

        rule.mainClock.autoAdvance = false
        rule.onNode(hasText("Biblioteca") and hasClickAction() and !hasAnyAncestor(anyTabTop)).performClick()
        var sawIt = false
        repeat(40) { frame ->
            rule.mainClock.advanceTimeByFrame()
            assertEquals("fotograma $frame: barra «Biblioteca» sin su pantalla", 0, titlesOutsideTheirScreen("Biblioteca"))
            if (rule.onAllNodes(hasTestTag("tab-top:Biblioteca")).fetchSemanticsNodes().isNotEmpty()) sawIt = true
        }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertTrue(sawIt)
        rule.onNodeWithTag("tab-top:Biblioteca").assertExists()
        s.close()
    }
}
