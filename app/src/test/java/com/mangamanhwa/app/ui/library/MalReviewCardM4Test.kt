package com.mangamanhwa.app.ui.library

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.mangamanhwa.app.data.mal.LinkReviewState
import com.mangamanhwa.app.data.mal.MalLinkCounts
import com.mangamanhwa.app.data.mal.ReviewItem
import com.mangamanhwa.app.ui.theme.MangaTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * M4 (complemento 2, pruebas r01–r02 en pantalla): el botón «Revisar vinculaciones con MyAnimeList» está en la
 * pestaña Biblioteca solo con una cuenta conectada; sin cuenta no queda ni rastro. Progreso, cancelar y resumen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MalReviewCardM4Test {
    @get:Rule val compose = createComposeRule()

    private class Fake : MalReviewSource {
        val isConnected = MutableStateFlow(true)
        override val connected = isConnected
        override val counts = MutableStateFlow(MalLinkCounts(total = 10, linked = 6, unlinked = 4, toConfirm = 1))
        val review = MutableStateFlow(LinkReviewState())
        override val state: StateFlow<LinkReviewState> = review
        var started = 0
        var cancelled = 0
        override fun start(): Boolean { started++; review.value = LinkReviewState(running = true, total = 4); return true }
        override fun cancel() { cancelled++ }
        override fun dismiss() { review.value = LinkReviewState() }
    }

    @Test fun visibleWithAccountHiddenWithout() {
        val fake = Fake()
        compose.setContent { MangaTheme { MalReviewCard(fake) {} } }
        compose.onNodeWithTag(MAL_REVIEW_BUTTON_TAG).assertExists()
        compose.onNodeWithText("MyAnimeList: 10 obras · 6 vinculadas · 4 sin vincular · 1 por confirmar").assertExists()
        fake.isConnected.value = false
        compose.waitForIdle()
        compose.onAllNodesWithTag(MAL_REVIEW_CARD_TAG).assertCountEquals(0)
        compose.onAllNodesWithText("Revisar vinculaciones con MyAnimeList").assertCountEquals(0)
    }

    @Test fun progressCancelAndSummary() {
        val fake = Fake()
        var opened: String? = null
        compose.setContent { MangaTheme { MalReviewCard(fake) { opened = it } } }
        compose.onNodeWithTag(MAL_REVIEW_BUTTON_TAG).performClick()
        assertEquals(1, fake.started)
        fake.review.value = LinkReviewState(running = true, total = 4, done = 1, current = "Obra de prueba")
        compose.onNodeWithTag(MAL_REVIEW_PROGRESS_TAG).assertExists()
        compose.onNodeWithText("Revisando 1 de 4 · Obra de prueba").assertExists()
        compose.onNodeWithText("Cancelar").performClick()
        assertEquals(1, fake.cancelled)
        fake.review.value = LinkReviewState(
            total = 4, done = 2, finished = true, stopped = "Revisión cancelada. Se conservan los resultados obtenidos.",
            linked = listOf(ReviewItem("w:1", "Obra A", "Coincide un título")),
            toConfirm = listOf(ReviewItem("w:2", "Obra B", "Hay 2 obras con el mismo título")),
        )
        compose.onNodeWithText("Ver resultado de la revisión").performClick()
        compose.onNodeWithTag(MAL_REVIEW_SUMMARY_TAG).assertExists()
        compose.onNodeWithText("Obra B").performClick()
        assertEquals("w:2", opened)
    }
}
