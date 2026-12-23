package com.mangamanhwa.app

import android.content.Intent
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ActivityScenario
import com.mangamanhwa.app.data.SettingsRepository
import com.mangamanhwa.app.data.notices.NoticeCenter
import com.mangamanhwa.app.data.stats.GoalPeriod
import com.mangamanhwa.app.data.stats.GoalType
import com.mangamanhwa.app.data.stats.ReadingGoalEntity
import com.mangamanhwa.app.data.update.PublicationNotifier
import com.mangamanhwa.app.ui.library.LibraryTabs
import com.mangamanhwa.app.ui.notices.NoticeLinks
import com.mangamanhwa.app.ui.tutorials.WelcomeGate
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/**
 * M8.1 §1.5–1.6 con la app entera (MainActivity de verdad, en Robolectric): tocar un aviso con la app cerrada (arranque
 * en frío), abierta, dos veces seguidas, girando la pantalla mientras se atiende, o un aviso que ya no existe. El destino
 * de prueba es un recordatorio de objetivo (Biblioteca › Resumen › Objetivos con el objetivo señalado): no necesita red.
 * Comprobación estructural: no sustituye a tocar el aviso en un teléfono.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class NoticeLaunchM81Test {
    @get:Rule val rule = createEmptyComposeRule()
    private val app get() = RuntimeEnvironment.getApplication() as MangaApp
    private val repository get() = app.container.repository

    @Before fun setUp() = runBlocking {
        SettingsRepository(RuntimeEnvironment.getApplication()).setWelcomeSeen()
        WelcomeGate.testInstallTimes = 1_000L to 1_000L
        NoticeLinks.pending.value = null
        LibraryTabs.goal.value = null
    }

    @After fun reset() {
        WelcomeGate.testInstallTimes = null
        NoticeLinks.pending.value = null
        LibraryTabs.goal.value = null
    }

    /** Un objetivo ficticio y su recordatorio en el historial; devuelve el id del aviso. */
    private fun goalNotice(goalId: String): String = runBlocking {
        repository.saveGoal(
            ReadingGoalEntity(goalId, "Meta ficticia $goalId", GoalType.CHAPTERS.name, 3, GoalPeriod.DAY.name, LocalDate.now().toEpochDay(), createdAt = 1L),
        )
        val n = NoticeCenter.goal(goalId, "Meta ficticia $goalId", "Llevas 1 de 3.", "d", System.currentTimeMillis())
        repository.notices.add(listOf(n))
        n.id
    }

    private fun tap(id: String) = Intent(RuntimeEnvironment.getApplication(), MainActivity::class.java)
        .putExtra(PublicationNotifier.EXTRA_NOTICE, id)
        .putExtra(PublicationNotifier.EXTRA_READ, false)

    private fun waitForGoal(goalId: String) {
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("goal:$goalId").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("stats-section:GOALS").assertIsSelected()
    }

    @Test fun coldStartOpensTheGoal() {
        val id = goalNotice("frio")
        val s = ActivityScenario.launch<MainActivity>(tap(id))
        waitForGoal("frio")
        assertNull(NoticeLinks.pending.value) // atendida y quitada
        // Abrir un recordatorio lo marca como consultado.
        rule.waitUntil(5_000) { runBlocking { repository.notices.get(id)?.readAt != null } }
        s.close()
    }

    @Test fun appOpenAndTwoTapsInARowTheLastWins() {
        val missing = "GOAL|no-existe|d"
        val id = goalNotice("abierta")
        val s = ActivityScenario.launch(MainActivity::class.java)
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("home_tutorials").fetchSemanticsNodes().isNotEmpty() }
        // Como llega un toque con la app abierta (onNewIntent es protegido: se llama como lo haría Android).
        val onNewIntent = MainActivity::class.java.getDeclaredMethod("onNewIntent", Intent::class.java).apply { isAccessible = true }
        s.onActivity { a ->
            onNewIntent.invoke(a, tap(missing))
            onNewIntent.invoke(a, tap(id))
        }
        waitForGoal("abierta")
        assertEquals(0, rule.onAllNodesWithText("No se puede abrir").fetchSemanticsNodes().size)
        s.close()
    }

    @Test fun rotationWhileHandlingStillArrives() {
        val id = goalNotice("giro")
        val s = ActivityScenario.launch<MainActivity>(tap(id))
        s.recreate() // girar la pantalla (se vuelve a crear la actividad) antes o mientras se atiende
        waitForGoal("giro")
        s.close()
    }

    @Test fun aNoticeThatNoLongerExistsIsExplained() {
        val s = ActivityScenario.launch<MainActivity>(tap("CHAPTERS|borrado|1"))
        rule.waitUntil(15_000) { rule.onAllNodesWithText("No se puede abrir").fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithText("Ver los avisos").fetchSemanticsNodes().single()
        s.close()
    }

    @Test fun aDeletedGoalIsExplained() {
        val id = goalNotice("borrada")
        runBlocking { repository.deleteGoal("borrada") }
        val s = ActivityScenario.launch<MainActivity>(tap(id))
        rule.waitUntil(15_000) { rule.onAllNodesWithText("No se puede abrir").fetchSemanticsNodes().isNotEmpty() }
        s.close()
    }
}
