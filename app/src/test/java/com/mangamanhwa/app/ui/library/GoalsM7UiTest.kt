package com.mangamanhwa.app.ui.library

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import com.mangamanhwa.app.data.MangaRepository
import com.mangamanhwa.app.data.SettingsRepository
import com.mangamanhwa.app.data.extensions.ExtensionCatalog
import com.mangamanhwa.app.data.extensions.ExtensionManager
import com.mangamanhwa.app.data.extensions.ExtensionRepoClient
import com.mangamanhwa.app.data.local.AppDatabase
import com.mangamanhwa.app.data.local.ChapterProgressEntity
import com.mangamanhwa.app.data.local.ChapterReadEntity
import com.mangamanhwa.app.data.remote.MangaDexApi
import com.mangamanhwa.app.data.stats.GoalPeriod
import com.mangamanhwa.app.data.stats.GoalType
import com.mangamanhwa.app.stopViewModels
import com.mangamanhwa.app.ui.theme.MangaTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * M7 §8 en la interfaz: crear (con validación), pausar, reanudar, finalizar y eliminar un objetivo con confirmación,
 * sin tocar lo leído. Sin el modo gráfico nativo de Robolectric (con él, un campo de texto dentro de un diálogo no
 * llega a quedar en reposo en las pruebas; no pasa en la app).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GoalsM7UiTest {
    @get:Rule val rule = createComposeRule()
    private val context = RuntimeEnvironment.getApplication()
    private lateinit var db: AppDatabase
    private val vms = mutableListOf<androidx.lifecycle.ViewModel>()
    private lateinit var repository: MangaRepository

    @Before fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val offline = OkHttpClient.Builder().addInterceptor { throw java.net.UnknownHostException("sin red") }.build()
        val manager = ExtensionManager(context, ExtensionRepoClient(offline, Json), offline).also { it.start() }
        withTimeout(20_000) { manager.ready.first { it } }
        repository = MangaRepository(MangaDexApi(offline, Json), db, ExtensionCatalog(manager))
        val now = System.currentTimeMillis()
        (1..3).forEach {
            db.progressDao().upsert(ChapterProgressEntity("c$it", "w:x", "$it", 9, 10, true, now))
            db.statsDao().upsertRead(ChapterReadEntity("c$it", "w:x", now))
        }
    }

    @After fun tearDown() {
        stopViewModels(vms)
        db.close()
    }

    private fun until(timeout: Long = 10_000, condition: () -> Boolean) = rule.waitUntil(timeout) {
        rule.onAllNodes(isRoot()).fetchSemanticsNodes()
        condition()
    }

    @Test fun createPauseResumeFinishAndDelete() {
        val vm = LibraryViewModel(repository, SettingsRepository(context)).also { vms += it }
        rule.setContent { MangaTheme { androidx.compose.material3.Surface { GoalsSection(vm) } } }
        until { rule.onAllNodesWithText("No tienes objetivos en curso.").fetchSemanticsNodes().isNotEmpty() }
        assertEquals("ningún objetivo por defecto", emptyList<Any>(), vm.goals.value)

        rule.onNodeWithTag(GOAL_NEW_TAG).performClick()
        // «Días de lectura» con 9 en una semana no se puede guardar (la semana tiene 7).
        rule.onNodeWithTag(goalTypeTag(GoalType.DAYS)).performClick()
        rule.onNodeWithTag(GOAL_TARGET_TAG).performTextInput("9")
        rule.onNodeWithText("Ese periodo tiene como mucho 7 días.").assertExists()
        rule.onNodeWithTag(GOAL_SAVE_TAG).assertIsNotEnabled()
        rule.onNodeWithTag(goalTypeTag(GoalType.CHAPTERS)).performClick()
        rule.onNodeWithTag(goalPeriodTag(GoalPeriod.WEEK)).performClick()
        rule.onNodeWithTag(GOAL_NAME_TAG).performTextInput("Mi semana")
        rule.onNodeWithTag(GOAL_SAVE_TAG).performClick()
        until { vm.goals.value?.size == 1 }
        until { rule.onAllNodes(hasText("3 capítulos de 9 capítulos", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Mi semana").assertExists()

        rule.onNodeWithText("Pausar").performClick()
        until { vm.goals.value?.single()?.state == "PAUSED" }
        rule.onNodeWithText("Reanudar").performClick()
        until { vm.goals.value?.single()?.state == "ACTIVE" }

        rule.onNodeWithText("Finalizar").performClick()
        rule.onNodeWithText("Deja de contar desde hoy y pasa al historial con su resultado. No se puede reanudar.").assertExists()
        rule.onAllNodesWithText("Finalizar").let { it[it.fetchSemanticsNodes().size - 1] }.performClick()
        until { vm.goals.value?.single()?.state == "FINISHED" }
        until { rule.onAllNodesWithText("Historial de objetivos").fetchSemanticsNodes().isNotEmpty() }

        rule.onNodeWithText("Eliminar").performClick()
        rule.onNodeWithText("Se borra el objetivo y su historial. Tus lecturas, tiempos y estadísticas no cambian.").assertExists()
        rule.onAllNodesWithText("Eliminar").let { it[it.fetchSemanticsNodes().size - 1] }.performClick()
        until { vm.goals.value?.isEmpty() == true }
        assertEquals(3, runBlocking { db.statsDao().getAllReads().size })
    }
}
