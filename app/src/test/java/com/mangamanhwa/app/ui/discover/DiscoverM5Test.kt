package com.mangamanhwa.app.ui.discover

import android.content.Context
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.mangamanhwa.app.AppContainer
import com.mangamanhwa.app.DemoServer
import com.mangamanhwa.app.appContainer
import com.mangamanhwa.app.data.ComicKind
import com.mangamanhwa.app.data.Manga
import com.mangamanhwa.app.data.ReadingStatus
import com.mangamanhwa.app.data.SortOrder
import com.mangamanhwa.app.data.discover.RecGroup
import com.mangamanhwa.app.data.discover.RecKind
import com.mangamanhwa.app.data.discover.Recommender
import com.mangamanhwa.app.data.local.LibraryEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * M5 §4.3 — Descubrir: los gustos salen de la Biblioteca (notas, estados, formatos, lo último leído), los grupos no
 * repiten obras ni enseñan las que ya tienes u ocultaste, y «No me interesa» se puede deshacer. Obras INVENTADAS de
 * [DemoServer]; nada sale a la red.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class DiscoverM5Test {
    @get:Rule val rule = createComposeRule()

    private fun entry(id: String, genres: String, status: ReadingStatus, lang: String = "ko", at: Long = 1) =
        LibraryEntity(mangaId = id, title = "Obra $id", coverUrl = null, originalLanguage = lang, status = status.name, addedAt = at, updatedAt = at, genres = genres)

    @Test fun tasteWeighsRatingsStatusAndChoices() {
        val library = listOf(
            entry("a", "Fantasía|Acción", ReadingStatus.COMPLETED, at = 3),
            entry("b", "Romance|Comedia", ReadingStatus.DROPPED, lang = "ja", at = 2),
            entry("c", "Misterio|Drama", ReadingStatus.PLANNED, at = 1),
        )
        val t = Recommender.taste(library, scores = mapOf("a" to 9.0, "c" to 4.0), recent = listOf("c", "a"))
        // Lo que valoraste bien manda; lo abandonado no cuenta; una nota baja no suma.
        assertEquals(listOf("Acción", "Fantasía"), t.genres)
        assertEquals("Obra a", t.liked.single().first)
        // Lo último leído (c y a), cada género una vez, por orden alfabético en empate.
        assertEquals(listOf("Acción", "Drama", "Fantasía", "Misterio"), t.recentGenres)
        assertEquals(ComicKind.MANHWA, t.formats.first())
        assertFalse(t.isNew)
        // Lo que eliges en «Tus gustos» cuenta más (y se compara sin tildes).
        val chosen = Recommender.taste(library, mapOf("a" to 9.0), emptyList(), setOf(ComicKind.MANGA), listOf("Misterio", "accion"))
        assertEquals("Acción", chosen.genres.first())
        assertEquals(ComicKind.MANGA, chosen.formats.first())
        assertTrue(Recommender.taste(emptyList(), emptyMap(), emptyList()).isNew)
    }

    @Test fun mixNeverRepeatsAndDropsExcluded() {
        fun m(id: String, title: String = "T$id") = Manga(id, title, "x", "", null, null, "ko", emptyList(), emptyList())
        val groups = listOf(
            RecGroup(RecKind.LIKED, "Porque te gustó «A»", listOf(m("1"), m("2"), m("own"))),
            RecGroup(RecKind.GENRES, "Basado en tus géneros favoritos", listOf(m("2"), m("3", title = "T1"), m("4"))),
            RecGroup(RecKind.FORMAT, "Descubre nuevos manhwas", listOf(m("own"))),
        )
        val mixed = Recommender.mix(groups) { it.id == "own" }
        assertEquals(listOf(listOf("1", "2"), listOf("4")), mixed.map { g -> g.items.map { it.id } })
        assertEquals(2, mixed.size) // el grupo vacío no se muestra
        val many = RecGroup(RecKind.START, "x", (1..30).map { m("$it") })
        assertEquals(Recommender.PER_GROUP, Recommender.mix(listOf(many)) { false }.single().items.size)
    }

    private val app: Context = ApplicationProvider.getApplicationContext()
    private val server = DemoServer()

    @Before fun setUp() {
        AppContainer.testInterceptor = server
        val cm = app.getSystemService(android.net.ConnectivityManager::class.java)
        val caps = org.robolectric.shadows.ShadowNetworkCapabilities.newInstance()
        org.robolectric.Shadows.shadowOf(caps).addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
        org.robolectric.Shadows.shadowOf(cm).setNetworkCapabilities(cm.activeNetwork, caps)
    }
    @After fun tearDown() { AppContainer.testInterceptor = null }

    /** Deja correr el hilo principal (Room y la red reanudan ahí) hasta que se cumpla [cond]. */
    private fun await(timeoutMs: Long = 20_000, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (!cond()) {
            check(System.currentTimeMillis() < end) { "No se cumplió a tiempo" }
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        rule.waitForIdle()
    }

    @Test fun screenShowsReasonsSkipsOwnedAndUndoesHide() {
        val c = app.appContainer
        val owned = runBlocking {
            val all = c.repository.search("", emptyList(), ComicKind.ALL, SortOrder.POPULAR, 0).items
            val first = all.first { it.title == server.works[1].title } // «Espadas de Ceniza»: acción y fantasía
            c.repository.setStatus(first, ReadingStatus.COMPLETED, notify = false)
            first
        }
        val vm = DiscoverViewModel(c.repository, c.settings)
        rule.setContent { DiscoverScreen(vm, onOpenManga = {}, tasteOpen = false, onTasteClose = {}, onOpenTaste = {}) }
        await { !vm.state.value.loading }
        val state = vm.state.value
        assertTrue(state.error ?: "sin error", state.groups.isNotEmpty())
        assertTrue(state.groups.any { it.reason == "Porque te gustó «${owned.title}»" })
        assertTrue(state.groups.any { it.reason == "Basado en tus géneros favoritos" })
        val shown = state.groups.flatMap { it.items }
        assertTrue("nunca la obra que ya tienes", shown.none { it.id == owned.id })
        assertEquals("sin repetidas", shown.size, shown.distinctBy { it.id }.size)
        rule.onAllNodesWithText("Porque te gustó «${owned.title}»").assertCountEquals(1)

        // «No me interesa» la quita; «Deshacer» la recupera.
        val hidden = shown.first()
        rule.onAllNodesWithTag(DISCOVER_HIDE_TAG).onFirst().performClick()
        await { vm.state.value.groups.flatMap { it.items }.none { it.id == hidden.id } }
        await { runBlocking { c.settings.settings.first().discoverDismissed.containsKey(hidden.id) } }
        rule.onNodeWithText("Deshacer").performClick()
        await { runBlocking { !c.settings.settings.first().discoverDismissed.containsKey(hidden.id) } }
        await { !vm.state.value.loading && vm.state.value.groups.flatMap { it.items }.any { it.id == hidden.id } }
    }
}
