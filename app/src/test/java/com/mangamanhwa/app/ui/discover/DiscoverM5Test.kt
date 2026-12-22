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

    /** Hace fallar las búsquedas de MangaDex que cumplan esto (como un error 429 o un corte). */
    @Volatile private var failSearch: (okhttp3.HttpUrl) -> Boolean = { false }

    /**
     * Búsquedas del catálogo como las de Descubrir (sin título). No cuenta lo que la app pide al añadir una obra: su
     * ficha por número («ids[]») ni la búsqueda por título con que la identifica.
     */
    private val catalogSearches = java.util.concurrent.atomic.AtomicInteger()

    @Before fun setUp() {
        AppContainer.testInterceptor = okhttp3.Interceptor { chain ->
            val url = chain.request().url
            if (url.encodedPath == "/manga" && url.queryParameterValues("ids[]").isEmpty() && url.queryParameter("title") == null) {
                if (failSearch(url)) throw java.io.IOException("fallo simulado")
                catalogSearches.incrementAndGet()
            }
            server.intercept(chain)
        }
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

    /**
     * Revisión independiente de M5: como mucho [Recommender.MAX_QUERIES] búsquedas y [com.mangamanhwa.app.data.RECOMMEND_CHECK]
     * comprobaciones por tanda; una tanda con alguna búsqueda fallida no se guarda (la próxima vez se repite) y una
     * obra que añades mientras tanto deja de salir sin consultar otra vez.
     */
    @Test fun fewQueriesNoCachedFailuresAndAddedWorksLeave() {
        val c = app.appContainer
        runBlocking {
            val all = c.repository.search("", emptyList(), ComicKind.ALL, SortOrder.POPULAR, 0).items
            c.repository.setStatus(all.first { it.title == server.works[1].title }, ReadingStatus.COMPLETED, notify = false)
        }
        val taste = runBlocking { Recommender.taste(c.repository.observeLibrary().first(), emptyMap(), emptyList()) }
        val searches = { catalogSearches.get() }
        val checks = { server.requestsWhere { it.endsWith("/aggregate") } }

        // Una búsqueda falla: se muestra lo demás, pero no se guarda.
        failSearch = { it.queryParameter("order[rating]") != null }
        val s0 = searches(); val k0 = checks()
        val partial = runBlocking { c.repository.recommendations(taste, emptySet(), seed = 0) }
        assertTrue(partial.isNotEmpty())
        assertTrue("como mucho ${Recommender.MAX_QUERIES} búsquedas", searches() - s0 <= Recommender.MAX_QUERIES)
        assertTrue("comprobaciones limitadas", checks() - k0 <= com.mangamanhwa.app.data.RECOMMEND_CHECK)
        failSearch = { false }
        val s1 = searches()
        val full = runBlocking { c.repository.recommendations(taste, emptySet(), seed = 0) }
        assertTrue("se vuelve a buscar tras un fallo", searches() > s1)
        assertTrue(full.any { it.kind == RecKind.LIKED })
        // Ya guardada: la misma tanda (y la que se repite cuatro después) no consulta nada.
        val s2 = searches()
        runBlocking { c.repository.recommendations(taste, emptySet(), seed = 4) }
        assertEquals("guardada", s2, searches())

        // En la pantalla: añadir una obra recomendada la quita sin volver a buscar.
        val vm = DiscoverViewModel(c.repository, c.settings)
        await { !vm.state.value.loading && vm.state.value.groups.isNotEmpty() }
        val pick = vm.state.value.groups.first().items.first()
        val s3 = searches()
        runBlocking { c.repository.setStatus(pick, ReadingStatus.PLANNED, notify = false) }
        await { vm.state.value.groups.flatMap { it.items }.none { it.id == pick.id } }
        assertEquals(s3, searches())
    }
}
