package com.mangamanhwa.app.data

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.mangamanhwa.app.data.mal.MalEntry
import com.mangamanhwa.app.data.mal.MalSync
import com.mangamanhwa.app.ui.detail.DetailViewModel
import com.mangamanhwa.app.ui.theme.MangaTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * M5 §3.1 y §3.3: las dos correcciones de M4.4 que no tenían prueba propia (dos toques seguidos en la comprobación y los
 * errores de una propuesta en la ficha) y que la comprobación recorre todas las vinculadas, sin filtros, sin cambiar nada.
 * Obras y números inventados; base de datos en memoria, MyAnimeList simulado.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MalFixesM5Test : MalTestBase() {
    @get:Rule val compose = createComposeRule()

    /** Dos toques seguidos en «Comprobar vinculaciones existentes» arrancan una sola comprobación. */
    @Test fun twoQuickTapsStartOneCheck() = runBlocking {
        val a = add("md-m5a", "Obra Uno")
        sync.link(a, MalEntry(8101, "Obra Uno", emptyList(), null, 0))
        // Como en la app: la comprobación corre en otro hilo (aquí el de las pruebas es inmediato y no sirve).
        val threaded = MalSync(context, mal, db, repository, CoroutineScope(Dispatchers.Default), spacingMs = 0)
        val first = threaded.startLinkCheck()
        val second = threaded.startLinkCheck()
        assertTrue(first)
        assertFalse("el segundo toque no arranca otra", second)
        withTimeout(20_000) { while (threaded.linkCheck.value.running) delay(20) }
        assertTrue(threaded.linkCheck.value.finished)
        assertTrue("terminada, se puede volver a comprobar", threaded.startLinkCheck())
        withTimeout(20_000) { while (threaded.linkCheck.value.running) delay(20) }
    }

    /** La comprobación recorre todas las obras vinculadas (cualquier estado; los filtros son de la pantalla) y no cambia nada. */
    @Test fun theCheckCoversEveryLinkedWorkAndChangesNothing() = runBlocking {
        val linked = listOf(
            Triple("md-m5b", "Obra Leyendo", ReadingStatus.READING), Triple("md-m5c", "Obra Completada", ReadingStatus.COMPLETED),
            Triple("md-m5d", "Obra Pausada", ReadingStatus.PAUSED),
        ).mapIndexed { i, (ref, title, status) ->
            val w = add(ref, title)
            repository.setStatus(listOf(w), status)
            sync.link(w, MalEntry(8110 + i, title, emptyList(), null, 0))
            w
        }
        add("md-m5e", "Obra sin vincular")
        val before = linked.associateWith { db.malLinkDao().get(it)!!.malId }
        patches.clear()
        sync.runLinkCheck()
        val c = sync.linkCheck.value
        assertEquals(3, c.total)
        assertEquals(3, c.done)
        assertTrue(c.finished)
        assertEquals("ninguna vinculación cambia", before, linked.associateWith { db.malLinkDao().get(it)!!.malId })
        assertTrue("nada se envía a la lista: $patches", patches.isEmpty())
    }

    /** Una obra con propuesta por confirmar entre dos homónimas (como la deja la búsqueda de coincidencias). */
    private suspend fun proposed(ref: String): String {
        val w = add(ref, "Horizonte Rojo")
        titles(w, "Red Horizon")
        searchByQuery["Red Horizon"] = page(node(4501, "Red Horizon"), node(4502, "Red Horizon"))
        sync.identifyNow(ref)
        assertTrue(db.malLinkDao().get(w)!!.proposedMalId > 0)
        return w
    }

    /** La tarjeta de la ficha tal como la monta DetailScreen: la propuesta guardada y el error del modelo de la ficha. */
    private val store = androidx.lifecycle.ViewModelStore()

    /** El modelo de la ficha se cierra antes que la base de datos (si no, sigue cargando sobre una cerrada). */
    @org.junit.After fun closeFicha() = store.clear()

    private fun ficha(w: String): DetailViewModel {
        // Sin las tareas de fondo de la ficha (identificación a los 3 s): aquí solo cuenta lo que pasa al responder.
        val quiet = MalSync(context, mal, db, repository, CoroutineScope(kotlinx.coroutines.Job().apply { cancel() }), spacingMs = 0)
        val vm = DetailViewModel(w, repository, quiet, null)
        store.put("ficha", vm)
        compose.setContent {
            MangaTheme {
                val state by vm.state.collectAsState()
                val link = state.malLink
                if (link != null && link.proposedMalId > 0) {
                    val shown = link.proposedMalId
                    com.mangamanhwa.app.ui.detail.MalProposal(link, { vm.confirmMalProposal(shown) }, { vm.rejectMalProposal(shown) }, {}, {}, state.malError)
                }
            }
        }
        compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag(com.mangamanhwa.app.ui.detail.MAL_PROPOSAL_TAG)).fetchSemanticsNodes().isNotEmpty() }
        return vm
    }

    /** Si «Sí, vincular» no puede vincular (la propuesta cambió mientras la mirabas), el error se ve en la tarjeta y no se vincula. */
    @Test fun aFailedConfirmationShowsItsErrorOnTheCard() {
        val w = runBlocking { proposed("md-m5p1") }
        val vm = ficha(w)
        val shown = runBlocking { db.malLinkDao().get(w)!!.proposedMalId }
        compose.runOnIdle { vm.confirmMalProposal(shown + 1) }
        compose.waitUntil(10_000) { compose.onAllNodes(hasText(MalSync.PROPOSAL_CHANGED)).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasTestTag(com.mangamanhwa.app.ui.detail.MAL_PROPOSAL_TAG)).assertExists()
        runBlocking { assertEquals(0, db.malLinkDao().get(w)!!.malId) }
        assertTrue(patches.isEmpty())
    }

    /** Si la propuesta cambió mientras la mirabas, «No es esta» no rechaza la nueva y lo dice en la tarjeta. */
    @Test fun aStaleRejectionShowsItsErrorOnTheCard() {
        val w = runBlocking { proposed("md-m5p2") }
        val vm = ficha(w)
        val shown = runBlocking { db.malLinkDao().get(w)!!.proposedMalId }
        // Lo que viste era otra propuesta (la búsqueda la cambió entretanto).
        compose.runOnIdle { vm.rejectMalProposal(shown + 1) }
        compose.waitUntil(10_000) { compose.onAllNodes(hasText(MalSync.PROPOSAL_CHANGED)).fetchSemanticsNodes().isNotEmpty() }
        runBlocking { assertEquals("la propuesta actual no se rechazó", shown, db.malLinkDao().get(w)!!.proposedMalId) }
    }

    /** M5 §3.3: un título corto en coreano, japonés o chino (2 o 3 caracteres) ya no basta solo; desde 4, o con algo más, sí. */
    @Test fun shortNativeTitlesNeedSomethingMore() {
        fun e(id: Int, title: String) = MalEntry(id, title, emptyList(), null, 0, mediaType = "manhwa")
        val alone = com.mangamanhwa.app.data.mal.IdentityScorer.evaluate(com.mangamanhwa.app.data.mal.WorkFacts(listOf("귀환")), listOf(e(8201, "귀환")))
        assertEquals(com.mangamanhwa.app.data.mal.IdConfidence.MEDIUM, alone.confidence)
        // Con el país de origen, o con un nombre largo en su escritura, se vincula como antes.
        assertEquals(com.mangamanhwa.app.data.mal.IdConfidence.HIGH,
            com.mangamanhwa.app.data.mal.IdentityScorer.evaluate(com.mangamanhwa.app.data.mal.WorkFacts(listOf("귀환"), "ko"), listOf(e(8201, "귀환"))).confidence)
        assertEquals(com.mangamanhwa.app.data.mal.IdConfidence.HIGH,
            com.mangamanhwa.app.data.mal.IdentityScorer.evaluate(com.mangamanhwa.app.data.mal.WorkFacts(listOf("붉은 지평선")), listOf(e(8202, "붉은 지평선"))).confidence)
    }
}
