package com.mangamanhwa.app.data

import com.mangamanhwa.app.data.mal.IdStatus
import com.mangamanhwa.app.data.mal.MalSync
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * M4.4 §7 y §14 (pruebas 14–20): la propuesta «¿Es esta obra?» de la ficha se queda hasta que respondes. Causa reproducida
 * aquí: al abrir la ficha, la identificación automática (3 s después) volvía a decidir sin los nombres que había usado la
 * búsqueda pedida (las pistas de otras fuentes instaladas no se guardan) y la sustituía por «no encontrada». Sin red.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MalProposalM44Test : MalTestBase() {
    /** Una obra con una propuesta por confirmar (dos homónimas en MyAnimeList), como deja la revisión de la Biblioteca. */
    private suspend fun proposed(ref: String): String {
        val w = add(ref, "Horizonte Rojo")
        titles(w, "Red Horizon")
        searchByQuery["Red Horizon"] = page(node(4401, "Red Horizon"), node(4402, "Red Horizon"))
        sync.identifyNow(ref)
        assertTrue(db.malLinkDao().get(w)!!.proposedMalId > 0)
        // La búsqueda que pediste usó un nombre que la automática no tiene (como las pistas de otras fuentes instaladas,
        // que no se guardan): al abrir la ficha, la automática decide sin él.
        db.workTitleDao().delete(w, com.mangamanhwa.app.data.works.TitleQueries.norm("Red Horizon"))
        searchByQuery.clear()
        return w
    }

    private suspend fun proposal(w: String) = db.malLinkDao().get(w)!!.proposedMalId

    /** Lo que hace la ficha al abrirse: la identificación automática, que empieza a los 3 s. */
    private suspend fun openFicha(w: String, s: MalSync = sync) {
        s.identifySoon(w)
        delay(3_500)
    }

    /** §14.15 y §14.16: abrir la ficha lanza la identificación automática (a los 3 s); 5 s después sigue la misma propuesta. */
    @Test fun proposalSurvivesTheAutomaticIdentificationOnOpening() = runBlocking {
        val w = proposed("md-pp1")
        val shown = proposal(w)
        sync.identifySoon(w)
        delay(3_500)
        assertEquals(shown, proposal(w))
        delay(1_500)
        assertEquals(shown, proposal(w))
        assertTrue(db.malIdentifyDao().get(w)!!.statusOf.needsChoice)
    }

    /** §14.17: varios minutos después (resultado guardado antiguo) tampoco se sustituye sola. */
    @Test fun proposalSurvivesMinutesLater() = runBlocking {
        val w = proposed("md-pp2")
        val shown = proposal(w)
        db.malIdentifyDao().upsert(db.malIdentifyDao().get(w)!!.copy(checkedAt = System.currentTimeMillis() - 30 * 60_000))
        openFicha(w)
        assertEquals(shown, proposal(w))
    }

    /** §14.18: volver de otra app vuelve a abrir la ficha (otra identificación automática): sigue ahí. */
    @Test fun proposalSurvivesComingBackFromAnotherApp() = runBlocking {
        val w = proposed("md-pp3")
        val shown = proposal(w)
        repeat(2) { openFicha(w) }
        assertEquals(shown, proposal(w))
    }

    /** §14.19: tras reiniciar la app (otro MalSync sobre la misma base de datos), sigue la misma. */
    @Test fun proposalSurvivesARestart() = runBlocking {
        val w = proposed("md-pp4")
        val shown = proposal(w)
        val restarted = MalSync(context, mal, db, repository, CoroutineScope(Dispatchers.Unconfined), spacingMs = 0)
        openFicha(w, restarted)
        assertEquals(shown, proposal(w))
        // «Volver a buscar» (lo pides tú) sí la puede cambiar.
        assertEquals(IdStatus.NOT_FOUND, restarted.identifyNow(w).status)
    }

    /** §14.20: si la propuesta cambia mientras la miras, «Sí, vincular» no vincula otra distinta de la que viste. */
    @Test fun confirmingAChangedProposalLinksNothing() = runBlocking {
        val w = proposed("md-pp5")
        val shown = proposal(w)
        val other = if (shown == 4401) 4402 else 4401
        db.malLinkDao().upsert(db.malLinkDao().get(w)!!.copy(proposedMalId = other))
        byId[shown] = node(shown, "Red Horizon")
        byId[other] = node(other, "Red Horizon")
        try {
            sync.confirmProposal(w, shown)
            fail("Vinculó una propuesta distinta de la mostrada")
        } catch (e: IllegalStateException) {
            assertEquals(MalSync.PROPOSAL_CHANGED, e.message)
        }
        assertEquals(null, malOf(w))
        try {
            sync.rejectProposal(w, shown)
            fail("Rechazó una propuesta distinta de la mostrada")
        } catch (_: IllegalStateException) {
        }
        assertEquals(other, proposal(w))
        // La que se ve ahora sí se confirma.
        assertTrue(sync.confirmProposal(w, other))
        assertEquals(other, malOf(w))
    }

    /** §14.14: una rechazada no reaparece, ni al abrir la ficha ni al volver a buscar. */
    @Test fun rejectedProposalDoesNotComeBack() = runBlocking {
        val w = proposed("md-pp6")
        val shown = proposal(w)
        sync.rejectProposal(w, shown)
        searchByQuery["Red Horizon"] = page(node(4401, "Red Horizon"), node(4402, "Red Horizon"))
        openFicha(w)
        sync.identifyNow(w)
        assertTrue(proposal(w) != shown)
        assertTrue(malOf(w) != shown)
        assertTrue(shown in db.malIdentifyDao().get(w)!!.rejectedIds)
    }
}
