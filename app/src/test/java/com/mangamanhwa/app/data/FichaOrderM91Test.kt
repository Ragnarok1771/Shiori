package com.mangamanhwa.app.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import com.mangamanhwa.app.data.bookmarks.BookmarkEntity
import com.mangamanhwa.app.data.local.ChapterProgressEntity
import com.mangamanhwa.app.ui.detail.DetailScreen
import com.mangamanhwa.app.ui.detail.DetailViewModel
import com.mangamanhwa.app.ui.theme.MangaTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * M9.1 §2.5 (pendiente de M9): con capítulos terminados sin marcar y marcadores a la vez, la tarjeta «terminados sin
 * marcar» va justo antes de «Marcadores y notas», en el orden de serie y en uno elegido; y sigue saliendo si esa sección
 * está oculta. Ficha real (Compose), fuente simulada, obra inventada.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h3000dp")
class FichaOrderM91Test : MalTestBase() {
    @get:Rule val compose = createComposeRule()
    private val store = androidx.lifecycle.ViewModelStore()

    @After fun closeFicha() = store.clear()

    private fun ficha(look: FichaLayout) {
        val ref = "md-m91f"
        val w = runBlocking { add(ref, "Brújula de Musgo") }
        mdById["$ref/feed"] = """{"result":"ok","data":[${(1..4).joinToString(",") { n ->
            """{"id":"$ref-$n","type":"chapter","attributes":{"chapter":"$n","translatedLanguage":"es","pages":20,"readableAt":"2030-01-01T10:00:00+00:00"}}"""
        }}],"total":4}"""
        runBlocking {
            // El 3 se leyó hasta la última página sin marcarse como leído; hay un marcador en el 2.
            db.progressDao().upsert(ChapterProgressEntity("$ref-3", w, "3", lastPage = 19, totalPages = 20, completed = false, updatedAt = 1L, sourceId = ref))
            db.bookmarkDao().upsert(BookmarkEntity("bm-m91", w, ref, "$ref-2", "2", null, page = 4, totalPages = 20, createdAt = 1L))
        }
        var id by mutableStateOf(w)
        compose.setContent {
            MangaTheme(appearance = Appearance(ficha = look)) {
                val vm = remember(id) { DetailViewModel(id, repository, sync, null).also { store.put("ficha", it) } }
                DetailScreen(vm, onBack = {}, onRead = {})
            }
        }
        compose.waitUntil(30_000) { compose.onAllNodesWithTagCount("ended-unmarked") > 0 }
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTagCount(tag: String) =
        onAllNodes(androidx.compose.ui.test.hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().size

    private fun top(tag: String): Dp = compose.onNodeWithTag(tag, useUnmergedTree = true).getBoundsInRoot().top

    @Test fun endedCardGoesRightBeforeBookmarksInTheDefaultOrder() {
        ficha(FichaLayout(collapsed = setOf("RATING")))
        compose.waitUntil(10_000) { compose.onAllNodesWithTagCount("abrir-marcadores") > 0 }
        assertTrue(top("ficha-fold:RATING") < top("ended-unmarked"))
        assertTrue(top("ended-unmarked") < top("abrir-marcadores"))
    }

    @Test fun endedCardFollowsBookmarksWhenMovedFirst() {
        ficha(FichaLayout(order = listOf("BOOKMARKS", "RATING"), collapsed = setOf("RATING")))
        compose.waitUntil(10_000) { compose.onAllNodesWithTagCount("abrir-marcadores") > 0 }
        assertTrue(top("ended-unmarked") < top("abrir-marcadores"))
        assertTrue(top("abrir-marcadores") < top("ficha-fold:RATING"))
    }

    @Test fun endedCardStaysWhenBookmarksAreHidden() {
        ficha(FichaLayout(hidden = setOf("BOOKMARKS")))
        assertTrue(compose.onAllNodesWithTagCount("ended-unmarked") == 1)
        assertTrue(compose.onAllNodesWithTagCount("abrir-marcadores") == 0)
    }
}
