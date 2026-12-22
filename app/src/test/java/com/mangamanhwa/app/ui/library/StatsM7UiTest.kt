package com.mangamanhwa.app.ui.library

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.foundation.layout.fillMaxSize
import androidx.room.Room
import com.mangamanhwa.app.data.MangaRepository
import com.mangamanhwa.app.data.ReadingStatus
import com.mangamanhwa.app.data.SettingsRepository
import com.mangamanhwa.app.data.download.DownloadManager
import com.mangamanhwa.app.data.extensions.ExtensionCatalog
import com.mangamanhwa.app.data.extensions.ExtensionManager
import com.mangamanhwa.app.data.extensions.ExtensionRepoClient
import com.mangamanhwa.app.data.local.AppDatabase
import com.mangamanhwa.app.data.local.ChapterProgressEntity
import com.mangamanhwa.app.data.local.ChapterReadEntity
import com.mangamanhwa.app.data.local.LibraryEntity
import com.mangamanhwa.app.data.local.ReadingTimeEntity
import com.mangamanhwa.app.data.remote.MangaDexApi
import com.mangamanhwa.app.data.stats.ReadingTimeWorkEntity
import com.mangamanhwa.app.data.stats.StatsPeriod
import com.mangamanhwa.app.data.stats.WorkStats
import com.mangamanhwa.app.stopViewModels
import com.mangamanhwa.app.ui.downloads.DownloadsViewModel
import com.mangamanhwa.app.ui.theme.MangaTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/**
 * M7 §2–8 en la pantalla de verdad: selector Resumen / Actividad / Objetivos, grupos que abren la Biblioteca y vuelven
 * con los filtros de antes, barras con su valor exacto para TalkBack, clasificaciones que abren la ficha y un objetivo
 * creado, pausado y eliminado sin tocar lo leído. Obras y datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class StatsM7UiTest {
    @get:Rule val rule = createComposeRule()
    private val context = RuntimeEnvironment.getApplication()
    private val outDir = System.getProperty("screenshots")?.let { File(it).apply { mkdirs() } }
    private lateinit var db: AppDatabase
    private val vms = mutableListOf<androidx.lifecycle.ViewModel>()
    private lateinit var repository: MangaRepository
    private lateinit var settings: SettingsRepository
    private lateinit var downloads: DownloadManager
    private val zone = ZoneId.systemDefault()
    private val today = LocalDate.now(zone)
    private fun at(d: LocalDate, h: Int = 21) = d.atTime(h, 0).atZone(zone).toInstant().toEpochMilli()
    private val opened = mutableListOf<String>()

    private fun entry(id: String, title: String, status: ReadingStatus, genres: String) = LibraryEntity(
        mangaId = id, title = title, coverUrl = null, originalLanguage = "ko", status = status.name, addedAt = 0, updatedAt = 0,
        latestChapter = 50.0, genres = genres, sourceId = "md-$id",
    )

    @Before fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val offline = OkHttpClient.Builder().addInterceptor { throw java.net.UnknownHostException("sin red") }.build()
        val manager = ExtensionManager(context, ExtensionRepoClient(offline, Json), offline).also { it.start() }
        withTimeout(20_000) { manager.ready.first { it } }
        downloads = DownloadManager(context, db)
        repository = MangaRepository(MangaDexApi(offline, Json), db, ExtensionCatalog(manager), downloads = downloads)
        settings = SettingsRepository(context)
        db.libraryDao().upsert(entry("w:luna", "La Espada de la Luna", ReadingStatus.READING, "Acción|Fantasía"))
        db.libraryDao().upsert(entry("w:mar", "Cartas desde el Mar", ReadingStatus.READING, "Romance"))
        db.libraryDao().upsert(entry("w:faro", "El Último Faro", ReadingStatus.PAUSED, "Misterio|Fantasía"))
        // Lo leído en el lector estos días (y su tiempo), más 3 capítulos marcados a mano que no son actividad.
        val reads = listOf("w:luna" to 0L, "w:luna" to 0L, "w:luna" to 1L, "w:mar" to 1L, "w:faro" to 3L)
        reads.forEachIndexed { i, (w, ago) ->
            db.progressDao().upsert(ChapterProgressEntity("$w-$i", w, "${i + 1}", 19, 20, true, at(today.minusDays(ago))))
            db.statsDao().upsertRead(ChapterReadEntity("$w-$i", w, at(today.minusDays(ago))))
        }
        repository.setChaptersRead((10..12).map { com.mangamanhwa.app.data.Chapter("mar-m$it", "w:mar", "$it", null, null, "es", emptyList(), 20, null) }, true, notify = false)
        db.statsDao().upsertDay(ReadingTimeEntity(today.toEpochDay(), 1_500_000))
        db.activityDao().upsertWorkTime(ReadingTimeWorkEntity(today.toEpochDay(), "w:luna", 1_500_000))
        repository.ratings.setQuick("w:luna", 9.0)
        repository.ratings.setQuick("w:faro", 8.0)
        repository.ratings.setQuick("w:mar", 7.0)
        repository.reviews.save("w:luna", null, "Una reseña inventada.", spoiler = false)
        Unit
    }

    @After fun tearDown() {
        stopViewModels(vms)
        db.close()
    }

    private fun shot(name: String) {
        val dir = outDir ?: return
        val bitmap = rule.onAllNodes(isRoot())[0].captureToImage().asAndroidBitmap()
        File(dir, "estadisticas-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun until(timeout: Long = 10_000, condition: () -> Boolean) = rule.waitUntil(timeout) {
        rule.onAllNodes(isRoot()).fetchSemanticsNodes()
        condition()
    }

    private fun show(): LibraryViewModel {
        val vm = LibraryViewModel(repository, settings).also { vms += it }
        val dvm = DownloadsViewModel(downloads, settings, repository)
        rule.setContent {
            MangaTheme { androidx.compose.material3.Surface { LibraryScreen(vm, dvm, onOpenManga = { opened += it }, onRead = { _, _, _ -> }) } }
        }
        until(15_000) { vm.state.value.loaded && vm.state.value.totalInLibrary == 3 }
        return vm
    }

    @Test fun summaryGroupsOpenTheLibraryAndComeBackWithThePreviousFilters() {
        val vm = show()
        // Tenías la Biblioteca filtrada por «Pausado».
        vm.setStatusFilter(ReadingStatus.PAUSED)
        rule.onNodeWithTag(libraryTabTag("Resumen")).performClick()
        until { rule.onAllNodesWithTag(STATS_CHAPTERS_TAG).fetchSemanticsNodes().isNotEmpty() && vm.activity.value != null }
        // 5 en el lector + 3 a mano = 8 leídos (cada uno una vez); el tiempo, 25 min.
        until { rule.onAllNodes(hasTestTag(STATS_CHAPTERS_TAG) and hasAnyDescendant(hasText("8"))).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(hasTestTag(STATS_TIME_TAG) and hasAnyDescendant(hasText("25 min"))).assertExists()
        shot("resumen")
        rule.onNodeWithTag(STATS_SCROLL_TAG).performScrollToNode(hasText("De dónde vienen tus capítulos leídos"))
        shot("origen")
        rule.onNodeWithTag(STATS_SCROLL_TAG).performScrollToNode(hasTestTag(STATS_REVIEWED_TAG))
        rule.onNodeWithTag(STATS_REVIEWED_TAG).performClick()
        until { vm.state.value.filters.only == setOf("w:luna") && vm.state.value.resultCount == 1 }
        assertNull("el grupo no arrastra el filtro de antes", vm.state.value.filters.status)
        until { rule.onAllNodesWithTag(LIBRARY_GROUP_BACK_TAG).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Con reseña").assertExists()
        rule.onNodeWithTag(LIBRARY_GROUP_BACK_TAG).performClick()
        until { vm.state.value.filters.status == ReadingStatus.PAUSED && vm.state.value.filters.only == null }
        until { rule.onAllNodesWithTag(STATS_SCROLL_TAG).fetchSemanticsNodes().isNotEmpty() }
        assertNull(vm.openGroup.value)
        // Vuelve a la misma altura del Resumen: el grupo que tocaste sigue a la vista.
        rule.onNodeWithTag(STATS_REVIEWED_TAG).assertIsDisplayed()
    }

    @Test fun activityChartHasExactValuesAndRankingsOpenTheFicha() {
        val vm = show()
        rule.onNodeWithTag(libraryTabTag("Resumen")).performClick()
        until { rule.onAllNodesWithTag(statsSectionTag(StatsSection.ACTIVITY)).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag(statsSectionTag(StatsSection.ACTIVITY)).performClick()
        until { rule.onAllNodesWithTag(periodTag(StatsPeriod.LAST7)).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag(periodTag(StatsPeriod.LAST7)).performClick()
        until { vm.activity.value?.choice?.period == StatsPeriod.LAST7 && rule.onAllNodesWithTag(barTag(6)).fetchSemanticsNodes().isNotEmpty() }
        assertTrue("7 barras: una por día", rule.onAllNodesWithTag(barTag(7)).fetchSemanticsNodes().isEmpty())
        // Hoy, 2 capítulos (solo lo leído en el lector; lo marcado a mano no es actividad).
        val today = rule.onNodeWithTag(barTag(6)).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()
        assertTrue(today, today.endsWith(": 2 capítulos"))
        val yesterday = rule.onNodeWithTag(barTag(5)).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()
        assertTrue(yesterday, yesterday.endsWith(": 2 capítulos"))
        rule.onNodeWithTag(barTag(3)).performClick()
        until { rule.onAllNodes(hasText(": 1 capítulo · 0 min", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        shot("actividad")
        rule.onNodeWithTag(ACTIVITY_SCROLL_TAG).performScrollToNode(hasText("Géneros más leídos en el periodo"))
        shot("clasificaciones")
        rule.onNodeWithTag(ACTIVITY_SCROLL_TAG).performScrollToNode(hasText("La Espada de la Luna"))
        rule.onAllNodesWithText("La Espada de la Luna")[0].performClick()
        assertEquals(listOf("w:luna"), opened)
    }

    /** Captura de «Objetivos» con un objetivo en curso (el diálogo y sus acciones se prueban en [GoalsM7UiTest]). */
    @Test fun goalsScreenshot() {
        val vm = show()
        vm.saveGoal(com.mangamanhwa.app.data.stats.ReadingGoalEntity("g1", "Leer capítulos por semana", "CHAPTERS", 10, "WEEK", today.toEpochDay(), null, 1))
        vm.saveGoal(com.mangamanhwa.app.data.stats.ReadingGoalEntity("g2", "Media hora al día", "MINUTES", 30, "DAY", today.toEpochDay(), null, 2))
        rule.onNodeWithTag(libraryTabTag("Resumen")).performClick()
        until { rule.onAllNodesWithTag(statsSectionTag(StatsSection.GOALS)).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag(statsSectionTag(StatsSection.GOALS)).performClick()
        until { rule.onAllNodes(hasText("25 min de 30 min", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        shot("objetivos")
    }

    @Test fun workStatsLoadOnlyWhenExpanded() {
        var loads = 0
        val stats = WorkStats(today, null, 12, 10, 2, 3_600_000, today, 4, 3, 600_000)
        rule.setContent {
            MangaTheme { androidx.compose.material3.Surface(androidx.compose.ui.Modifier.fillMaxSize()) { com.mangamanhwa.app.ui.detail.WorkStatsSection(pending = { 7 }) { loads++; stats } } }
        }
        rule.waitForIdle()
        assertEquals("abrir la ficha no consulta nada", 0, loads)
        rule.onNodeWithText("Tus estadísticas").performClick()
        until { loads == 1 && rule.onAllNodesWithText("1 h").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Sin leer en esta fuente").assertExists()
        rule.onNodeWithText("7").assertExists()
        rule.onNodeWithText("12").assertExists()
        shot("obra")
    }
}
