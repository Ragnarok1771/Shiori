package com.mangamanhwa.app.data

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.createComposeRule
import com.mangamanhwa.app.data.mal.IdStatus
import com.mangamanhwa.app.data.mal.MalSync
import com.mangamanhwa.app.ui.detail.DetailViewModel
import com.mangamanhwa.app.ui.detail.pickNeedsConfirmation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * M6-1 §3: «Buscar coincidencias» es manual de principio a fin. «Volver a buscar coincidencias» no vincula sola aunque la
 * coincidencia sea segura, una identificación automática no decide mientras la búsqueda está abierta, cancelar la
 * confirmación no cambia nada y confirmar vincula respetando la sincronización automática. Y «Comprobar vinculaciones»
 * no retira una vinculación cambiada mientras trabaja. Obras y números inventados; MyAnimeList simulado.
 *
 * La ficha se recorre con su modelo (DetailViewModel) y la misma decisión que DetailScreen ([pickNeedsConfirmation]): el
 * diálogo de búsqueda tiene un campo de texto dentro de un AlertDialog, que en Robolectric nunca queda en reposo.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MalManualFlowM6Test : MalTestBase() {
    @get:Rule val compose = createComposeRule()

    private val store = androidx.lifecycle.ViewModelStore()

    /** El modelo de la ficha se cierra antes que la base de datos. */
    @After fun closeFicha() = store.clear()

    private fun ficha(w: String, s: MalSync = sync): DetailViewModel {
        val vm = DetailViewModel(w, repository, s, null)
        store.put("ficha-$w", vm)
        // El estado de la ficha solo se calcula con alguien mirando (como DetailScreen).
        compose.setContent { val st by vm.state.collectAsState(); Box { androidx.compose.material3.Text(if (st.malSearching) "buscando" else "listo") } }
        return vm
    }

    private fun awaitSearch(vm: DetailViewModel) {
        // Leer los nodos deja trabajar al hilo principal (donde continúa el modelo de la ficha).
        compose.waitUntil(15_000) { compose.onAllNodes(androidx.compose.ui.test.hasText("listo")).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun sends() = patches.count { it.startsWith("PATCH") }

    @Test fun manualSearchNeverLinksWithoutConfirmation() {
        // Una obra pendiente cuyo título en inglés tiene una sola coincidencia exacta (confianza alta).
        val w = runBlocking { add("md-m6a", "Linterna de Ceniza").also { titles(it, "Lantern of Ash") } }
        searchByQuery["Lantern of Ash"] = page(node(9601, "Lantern of Ash"))
        searchByQuery["Linterna de Ceniza"] = page(node(9601, "Lantern of Ash"))
        byId[9601] = node(9601, "Lantern of Ash")
        // 1. Sale en «Revisar pendientes» y se abre su ficha con la búsqueda manual (lo que hace DetailScreen).
        runBlocking { assertTrue(sync.observePending().first().any { it.workId == w }) }
        val vm = ficha(w)
        compose.runOnIdle { vm.malOpen() }
        awaitSearch(vm)
        // 2. Buscar con distintos títulos.
        compose.runOnIdle { vm.malSearch("Linterna de Ceniza") }
        awaitSearch(vm)
        compose.runOnIdle { vm.malSearch("Lantern of Ash") }
        awaitSearch(vm)
        val found = vm.state.value.malResults.orEmpty()
        // 3. La coincidencia de confianza alta aparece entre los resultados.
        assertTrue("resultados: $found", found.any { it.entry.id == 9601 })
        // Una identificación automática en segundo plano (como al abrir la ficha) tampoco decide mientras busca.
        runBlocking {
            sync.identifySoon(w)
            delay(3_800)
        }
        // 4–5. «Volver a buscar coincidencias»: queda propuesta, sin vincular ni enviar nada.
        compose.runOnIdle { vm.malResearch() }
        awaitSearch(vm)
        runBlocking {
            assertNull("vinculó sin confirmación", malOf(w))
            assertEquals(IdStatus.TO_CONFIRM, db.malIdentifyDao().get(w)!!.statusOf)
        }
        assertTrue(vm.state.value.malResults.orEmpty().any { it.entry.id == 9601 })
        assertEquals(0, sends())
        // 6. Elegir la candidata: sin vinculación previa, la ficha pide confirmación antes de vincular.
        val pick = vm.state.value.malResults!!.first { it.entry.id == 9601 }.entry
        assertTrue(pickNeedsConfirmation(vm.state.value.malLink?.malId?.takeIf { it > 0 }, pick.id))
        // 7–8. Cancelar la confirmación: no se llama a nada; ninguna vinculación ni envío.
        runBlocking {
            delay(500)
            assertNull(malOf(w))
            assertEquals(0, db.malLinkDao().get(w)?.malId ?: 0)
        }
        assertEquals(0, sends())
        // 9. Repetir y confirmar expresamente («Vincular» del diálogo de confirmación llama a malLink).
        compose.runOnIdle { vm.malLink(pick) }
        compose.waitUntil(10_000) { compose.waitForIdle(); runBlocking { malOf(w) } == 9601 }
        // 10. Vinculada y, con la sincronización automática activada (por defecto), enviada una vez a tu lista.
        compose.waitUntil(10_000) { compose.waitForIdle(); sends() == 1 }
        runBlocking { assertEquals(9601, db.malLinkDao().get(w)!!.malId) }
        compose.runOnIdle { vm.malDismiss() }
    }

    /** §3.1: con la sincronización automática desactivada, confirmar vincula pero no envía nada hasta que sincronices tú. */
    @Test fun confirmingRespectsAutomaticSyncOff() = runBlocking {
        val w = add("md-m6b", "Puente Hueco")
        byId[9602] = node(9602, "Hollow Bridge")
        sync.autoSync = false
        try {
            sync.link(w, com.mangamanhwa.app.data.mal.MalEntry(9602, "Hollow Bridge", emptyList(), null, 0))
            assertEquals(9602, malOf(w))
            assertEquals(0, sends())
            assertTrue("queda pendiente de enviar", db.malLinkDao().get(w)!!.dirty)
        } finally {
            sync.autoSync = true
        }
    }

    /**
     * Revisión independiente del cierre de M6: con «Sincronizar sola» y «Añadir obras nuevas» apagadas, la obra que
     * vinculas a mano llega a tu lista cuando sincronizas tú (antes se marcaba como enviada sin enviarla), una sola vez;
     * y una vinculada sola, no.
     */
    @Test fun manualLinkReachesTheListWhenYouSyncEvenWithoutAutoAdd() = runBlocking {
        val noAdd = MalSync(context, mal, db, repository, CoroutineScope(Dispatchers.Unconfined), spacingMs = 0,
            optionsOf = { com.mangamanhwa.app.data.MalOptions(autoAdd = false) })
        val w = add("md-m6e", "Faro Quieto")
        byId[9605] = node(9605, "Still Lighthouse")
        noAdd.autoSync = false
        try {
            noAdd.link(w, com.mangamanhwa.app.data.mal.MalEntry(9605, "Still Lighthouse", emptyList(), null, 0))
            assertEquals(0, sends())
            // M6.1 §2 (auditoría): cada etapa por separado. Antes esta prueba solo miraba el final, y el envío ocurría ya en
            // pushPending(), antes de sincronizar. El envío de pendientes no la envía…
            noAdd.pushPending()
            assertEquals("pushPending la envió antes de sincronizar: $patches", 0, sends())
            // …y «Sincronizar ahora» sí, una vez. Todas las etapas (conexión, reinicio, cambios) en MalPendingM61Test.
            noAdd.syncAll()
            assertEquals("llega a la lista una vez: $patches", 1, patches.count { it.startsWith("PATCH") && "/9605/" in it })
            assertTrue(!db.malLinkDao().get(w)!!.dirty)
            patches.clear()
            noAdd.syncAll()
            assertEquals("no se vuelve a añadir", 0, patches.count { "/9605/" in it })
        } finally {
            noAdd.autoSync = true
        }
    }

    /** §3.1: mientras la búsqueda manual de una obra está abierta, la revisión automática no la vincula: la deja propuesta. */
    @Test fun automaticReviewDoesNotDecideWhileTheManualSearchIsOpen() = runBlocking {
        val w = add("md-m6c", "Torre del Alba")
        titles(w, "Tower of Dawn")
        searchByQuery["Tower of Dawn"] = page(node(9603, "Tower of Dawn"))
        val held = sync.holdManual(w)
        sync.startReview()
        awaitReview()
        assertNull(malOf(w))
        assertEquals(9603, db.malLinkDao().get(w)?.proposedMalId)
        // Cerrada la búsqueda, «Vincular automáticamente» sí puede vincular lo seguro.
        sync.releaseManual(held)
        sync.startReview()
        awaitReview()
        assertEquals(9603, malOf(w))
    }

    /**
     * Revisión de M5.1: «Comprobar vinculaciones» (reparación de datos heredados) pide una ficha de MyAnimeList; si entretanto
     * cambias la vinculación desde la ficha, no retira la nueva ni la sustituye.
     */
    @Test fun repairDoesNotUndoALinkChangedMeanwhile() = runBlocking {
        val w = add("md-m6d", "Río de Ceniza")
        // Un número antiguo que quedó junto al vigente (versiones anteriores) y el vigente.
        repository.works.attach(w, MalIds.of(9610), prefer = true)
        repository.works.attach(w, MalIds.of(9611), prefer = true)
        assertEquals(9611, malOf(w))
        byId[9611] = node(9611, "River of Ash")
        byId[9610] = node(9610, "River of Ash (old)")
        // La nueva también tiene ficha: sin la protección, la reparación la tomaría por antigua y la retiraría.
        byId[9612] = node(9612, "River of Ash Remake")
        var changed = false
        // Mientras pide la ficha del vigente, eliges otra en la ficha de la obra.
        onDetails = { id ->
            if (!changed && id == 9611) {
                changed = true
                runBlocking { repository.works.attach(w, MalIds.of(9612), prefer = true) }
            }
        }
        repository.malMeta.fetcher = { id -> mal.metadata(id) }
        val threaded = MalSync(context, mal, db, repository, CoroutineScope(Dispatchers.Default), spacingMs = 0)
        threaded.identifier.repair(w)
        onDetails = null
        assertTrue(changed)
        assertEquals("la vinculación nueva sigue", 9612, malOf(w))
        assertTrue(MalIds.of(9612) in repository.works.refs(w).map { it.ref })
        assertEquals(0, sends())
    }
}
