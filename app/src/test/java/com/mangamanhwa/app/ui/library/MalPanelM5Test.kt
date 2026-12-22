package com.mangamanhwa.app.ui.library

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.mangamanhwa.app.data.mal.LinkCheckState
import com.mangamanhwa.app.data.mal.LinkReviewState
import com.mangamanhwa.app.data.mal.MalLinkCounts
import com.mangamanhwa.app.ui.theme.MangaTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * M5 §3.1–3.2: el panel de MyAnimeList separa «Buscar coincidencias» (obras sin vincular) de «Comprobar vinculaciones
 * existentes» (las vinculadas), cada una con su recuento calculado al momento, su botón y su avance; y el texto de la
 * búsqueda dice qué pasa con tu lista según la sincronización automática. Fuente simulada, sin cuenta real.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MalPanelM5Test {
    @get:Rule val compose = createComposeRule()

    private class Fake(auto: Boolean = true) : MalReviewSource {
        override val connected = MutableStateFlow(true)
        override val counts = MutableStateFlow(MalLinkCounts(total = 157, linked = 147, unlinked = 10))
        override val state = MutableStateFlow(LinkReviewState())
        override val check = MutableStateFlow(LinkCheckState())
        override val autoSync = auto
        var started = 0
        var checks = 0
        override fun start(): Boolean { started++; state.value = LinkReviewState(running = true, total = 10); return true }
        override fun cancel() {}
        override fun dismiss() { state.value = LinkReviewState() }
        override fun startCheck(): Boolean { checks++; check.value = LinkCheckState(running = true, total = 147); return true }
    }

    private fun open(fake: Fake) {
        compose.setContent { MangaTheme { MalReviewButton(fake) {} } }
        compose.onNodeWithTag(MAL_REVIEW_BUTTON_TAG).performClick()
    }

    @Test fun eachButtonRunsItsOwnOperationWithLiveCounts() {
        val fake = Fake()
        open(fake)
        compose.onNodeWithText("Buscar coincidencias (10 pendientes)").assertExists()
        compose.onNodeWithText("Busca obras de la Biblioteca que todavía no tienen una vinculación con MyAnimeList.").assertExists()
        compose.onNodeWithText("Comprobar vinculaciones existentes (147 vinculadas)").performScrollTo().assertExists()
        compose.onNodeWithText("Analiza posibles vinculaciones incorrectas", substring = true).assertExists()

        // Los números salen de los recuentos actuales.
        fake.counts.value = MalLinkCounts(total = 158, linked = 150, unlinked = 8)
        compose.onNodeWithText("Buscar coincidencias (8 pendientes)").assertExists()
        compose.onNodeWithText("Comprobar vinculaciones existentes (150 vinculadas)").assertExists()

        compose.onNodeWithTag(MAL_CHECK_START_TAG).performScrollTo().performClick()
        assertEquals("la comprobación no lanza la búsqueda", 0, fake.started)
        assertEquals(1, fake.checks)
        fake.check.value = LinkCheckState(running = true, total = 150, done = 40, current = "Obra de prueba")
        compose.onNodeWithText("Vinculaciones existentes: 40 de 150 comprobadas · Obra de prueba").assertExists()

        compose.onNodeWithTag(MAL_REVIEW_START_TAG).performScrollTo().performClick()
        assertEquals(1, fake.started)
        assertEquals("la búsqueda no lanza otra comprobación", 1, fake.checks)
        fake.state.value = LinkReviewState(running = true, total = 8, done = 3, current = "Otra obra")
        compose.onNodeWithText("Buscando coincidencias en las obras sin vincular: 3 de 8 · Otra obra").assertExists()

        // Al terminar, cada una dice qué grupo revisó, cuántas procesó y cuántas necesitan que intervengas.
        fake.check.value = LinkCheckState(total = 150, done = 150, finished = true, suspects = listOf(
            com.mangamanhwa.app.data.mal.ReviewItem("w:1", "Obra dudosa", "El formato no coincide"),
        ))
        compose.onNodeWithText("Vinculaciones existentes: 150 de 150 comprobadas · 1 para revisar. Ninguna vinculación se ha cambiado.").performScrollTo().assertExists()
        compose.onNodeWithText("Ver la comprobación (1 para revisar)").assertExists()
    }

    @Test fun withNothingToDoTheButtonsAreOff() {
        val fake = Fake()
        fake.counts.value = MalLinkCounts(total = 5, linked = 5, unlinked = 0)
        open(fake)
        compose.onNodeWithText("Buscar coincidencias (0 pendientes)").assertExists()
        compose.onNodeWithTag(MAL_REVIEW_START_TAG).performScrollTo().performClick()
        assertEquals(0, fake.started)
    }

    @Test fun theSyncNoteFollowsAutomaticSync() {
        assertTrue(reviewSyncNote(true).contains("se sincronizarán con tu lista de MyAnimeList según tus preferencias"))
        assertTrue(reviewSyncNote(true).contains("«Añadir obras nuevas»"))
        assertTrue(reviewSyncNote(false).contains("se quedan en Shiori hasta que sincronices a mano"))
        listOf(true, false).forEach { assertTrue("ya no dice que nunca se toca la lista", !reviewSyncNote(it).contains("ni tu lista")) }
        val off = Fake(auto = false)
        open(off)
        compose.onNodeWithTag(MAL_REVIEW_SYNC_NOTE_TAG).assertExists()
        compose.onNodeWithText(reviewSyncNote(false)).assertExists()
    }
}
