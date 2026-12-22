package com.mangamanhwa.app.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.mangamanhwa.app.ui.detail.DetailScreen
import com.mangamanhwa.app.ui.detail.DetailViewModel
import com.mangamanhwa.app.ui.detail.MAL_RELINK_TAG
import com.mangamanhwa.app.ui.library.MAL_PENDING_LIST_TAG
import com.mangamanhwa.app.ui.library.MAL_PENDING_OPEN_TAG
import com.mangamanhwa.app.ui.library.MAL_REVIEW_BUTTON_TAG
import com.mangamanhwa.app.ui.library.MalReviewButton
import com.mangamanhwa.app.ui.library.reviewSource
import com.mangamanhwa.app.ui.theme.MangaTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * M6.1 §5: el recorrido completo de la búsqueda manual con la interfaz real (Compose): panel MAL → «Revisar pendientes» →
 * ficha con la búsqueda abierta → candidata → diálogo de confirmación, pulsando de verdad «Cancelar» y «Vincular».
 * MyAnimeList simulado (búsqueda y envíos), obras y números inventados; ni la Biblioteca ni la cuenta del usuario.
 *
 * El diálogo de búsqueda tiene un campo de texto (cursor que parpadea), así que con la ficha a la vista el reloj de Compose
 * se avanza a mano. Pantalla de 720 dp de alto: en la de Robolectric por defecto (470) la lista de candidatas no cabe.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w320dp-h720dp")
class MalManualUiM61Test : MalTestBase() {
    @get:Rule val compose = createComposeRule()

    private val store = androidx.lifecycle.ViewModelStore()

    @After fun closeFicha() = store.clear()

    private fun sendsTo(id: Int) = patches.count { it.startsWith("PATCH") && "/$id/" in it }

    private fun has(matcher: SemanticsMatcher) = compose.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    /** Avanza el reloj de Compose (y deja trabajar a las búsquedas en segundo plano) hasta que se cumple [cond]. */
    private fun until(what: String, ms: Long = 30_000, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (!cond()) {
            check(System.currentTimeMillis() < end) { "no llegó: $what" }
            compose.mainClock.advanceTimeBy(32)
            org.robolectric.shadows.ShadowLooper.idleMainLooper() // lo que el modelo de la ficha lanza en el hilo principal
            Thread.sleep(10)
        }
    }

    /** Un segundo de margen para que un envío que no debía salir tuviera ocasión de salir. */
    private fun settle() = repeat(30) {
        compose.mainClock.advanceTimeBy(32)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        Thread.sleep(30)
    }

    private val inConfirmation = hasAnyAncestor(hasTestTag(MAL_RELINK_TAG))

    /** Tocar la candidata nº [id] en la lista de resultados de la búsqueda. */
    private fun pickCandidate(id: Int) {
        until("resultados de la búsqueda") { has(hasText("nº $id", substring = true)) && !has(hasText("Buscando coincidencias…")) }
        compose.onNode(hasText("nº $id", substring = true).and(inConfirmation.not()), useUnmergedTree = true).performClick()
        until("diálogo de confirmación") { has(hasTestTag(MAL_RELINK_TAG)) }
        compose.onNodeWithText("¿Vincular con esta obra?").assertExists()
    }

    @Test fun manualFlowWithAutomaticSyncOn() = flow(autoSync = true)

    @Test fun manualFlowWithAutomaticSyncOff() = flow(autoSync = false)

    private fun flow(autoSync: Boolean) {
        val w = runBlocking { add("md-m61ui", "Linterna de Ceniza").also { titles(it, "Lantern of Ash") } }
        runBlocking { add("md-m61ui2", "Puerta sin Llave") }
        searchByQuery["Lantern of Ash"] = page(node(9691, "Lantern of Ash"))
        searchByQuery["Linterna de Ceniza"] = page(node(9691, "Lantern of Ash"))
        byId[9691] = node(9691, "Lantern of Ash")
        sync.autoSync = autoSync
        val source = sync.reviewSource()
        var open by mutableStateOf<String?>(null)
        compose.setContent {
            MangaTheme {
                val id = open
                if (id == null) {
                    MalReviewButton(source, onSearchManga = { open = it }) {}
                } else {
                    val vm = remember(id) { DetailViewModel(id, repository, sync, null).also { store.put("ficha", it) } }
                    DetailScreen(vm, onBack = {}, onRead = {}, openMalSearch = true)
                }
            }
        }
        // 1. El panel MAL, con las dos obras pendientes.
        compose.onNodeWithTag(MAL_REVIEW_BUTTON_TAG).performClick()
        compose.onNodeWithText("Buscar coincidencias (2)").assertExists()
        // 2–3. «Revisar pendientes» (de «Buscar coincidencias»).
        compose.onNodeWithTag(MAL_PENDING_OPEN_TAG).performScrollTo().performClick()
        compose.onNodeWithText("Obras pendientes (2)").assertExists()
        // 4. Elegir la obra: se abre su ficha con la búsqueda manual.
        compose.onNodeWithTag(MAL_PENDING_LIST_TAG).performScrollToNode(hasText("Linterna de Ceniza"))
        compose.onNodeWithText("Linterna de Ceniza").performClick()
        compose.mainClock.autoAdvance = false
        // 5–7. La búsqueda simulada encuentra la candidata; tocarla abre la confirmación.
        pickCandidate(9691)
        // 8. «Cancelar» de verdad.
        compose.onNode(hasText("Cancelar").and(inConfirmation)).performClick()
        until("se cierra la confirmación") { !has(hasTestTag(MAL_RELINK_TAG)) }
        settle()
        // 9–10. Ninguna vinculación y ningún envío.
        runBlocking {
            assertNull("vinculó al cancelar", malOf(w))
            assertEquals(0, db.malLinkDao().get(w)?.malId ?: 0)
        }
        assertEquals(0, sendsTo(9691))
        // 11–12. Otra vez, y ahora «Vincular».
        pickCandidate(9691)
        compose.onNode(hasText("Vincular").and(inConfirmation)).performClick()
        until("vinculada") { runBlocking { malOf(w) } == 9691 }
        // 13. Según la sincronización: con «Sincronizar sola», a tu lista al momento; sin ella, se queda en Shiori.
        if (autoSync) {
            until("enviada a tu lista") { sendsTo(9691) == 1 }
        } else {
            settle()
            assertEquals("con «Sincronizar sola» apagada no se envía", 0, sendsTo(9691))
            runBlocking { assertTrue("queda por enviar", db.malLinkDao().get(w)!!.dirty) }
            runBlocking { sync.refreshQueue() }
            assertEquals("espera a «Sincronizar ahora»", 1, sync.state.value.waiting)
        }
        // 14. Contadores y lista de pendientes, de vuelta en el panel.
        runBlocking {
            val counts = sync.observeLinkCounts().first()
            assertEquals(1, counts.linked)
            assertEquals(1, counts.unlinked)
            assertFalse(sync.observePending().first().any { it.workId == w })
        }
        open = null
        compose.mainClock.advanceTimeBy(500)
        compose.mainClock.autoAdvance = true
        compose.onNodeWithTag(MAL_REVIEW_BUTTON_TAG).performClick()
        compose.onNodeWithText("Buscar coincidencias (1)").assertExists()
        compose.onNodeWithTag(MAL_PENDING_OPEN_TAG).performScrollTo().performClick()
        compose.onNodeWithText("Obras pendientes (1)").assertExists()
        assertFalse(has(hasText("Linterna de Ceniza").and(hasAnyAncestor(hasTestTag(MAL_PENDING_LIST_TAG)))))
        sync.autoSync = true
    }
}
