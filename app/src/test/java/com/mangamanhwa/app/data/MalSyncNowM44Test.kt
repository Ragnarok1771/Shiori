package com.mangamanhwa.app.data

import com.mangamanhwa.app.data.mal.MalEntry
import com.mangamanhwa.app.data.mal.MalHistoryEntity
import com.mangamanhwa.app.data.mal.MalSync
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * M4.4 §8–10 y §14 (pruebas 13, 21–27): sincronizar en cuanto una obra queda vinculada sola, respetando tus opciones; recuentos
 * del panel e historial de decisiones. Obras y números inventados, sin red ni cuenta real.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MalSyncNowM44Test : MalTestBase() {
    private fun inList(id: Int, title: String, status: String, read: Int) =
        node(id, title).dropLast(1) + ",\"my_list_status\":{\"status\":\"$status\",\"num_chapters_read\":$read}}"

    private fun with(options: MalOptions) =
        MalSync(context, mal, db, repository, CoroutineScope(Dispatchers.Unconfined), spacingMs = 0, optionsOf = { options })

    /**
     * Una obra que la identificación automática vincula sola (coincidencia segura), como al abrir su ficha. M6-1: «Volver
     * a buscar coincidencias» (identifyNow) ya no vincula sola, así que aquí se usa la automática.
     */
    private suspend fun autoLinked(s: MalSync, ref: String, id: Int, title: String): String {
        val w = add(ref, title)
        searchByQuery[title] = page(node(id, title))
        s.identifySoon(w)
        // Espera a que acabe la vinculación entera (vínculo, cola de envío e historial, en ese orden), no solo al vínculo:
        // en una máquina lenta la prueba podía vaciar la cola antes de que la obra entrara en ella (CI 225).
        kotlinx.coroutines.withTimeout(15_000) {
            while (db.malHistoryDao().of(w).none { it.kind == MalHistoryEntity.LINK }) kotlinx.coroutines.delay(50)
        }
        assertEquals(id, malOf(w))
        return w
    }

    private fun sends(id: Int) = patches.count { it == "PATCH /v2/manga/$id/my_list_status" }

    /** §14.21: con la sincronización automática, una vinculación automática segura se añade a tu lista sin esperar. */
    @Test fun safeAutoLinkSyncsRightAway() = runBlocking {
        byId[7501] = node(7501, "Lantern of Ashes")
        val w = autoLinked(sync, "md-s1", 7501, "Lantern of Ashes")
        assertEquals(0, sync.drainLinkQueue())
        assertEquals(1, sends(7501))
        assertEquals("READING", db.malLinkDao().get(w)!!.syncedStatus)
        assertTrue(db.malHistoryDao().of(w).any { it.kind == MalHistoryEntity.LINK && it.malId == 7501 })
    }

    /** Dos pasadas a la vez (la de pendientes y la programada) envían la obra una sola vez. */
    @Test fun twoDrainsAtOnceSendOnce() = runBlocking {
        byId[7509] = node(7509, "Lighthouse of Paper Tides")
        autoLinked(sync, "md-s9", 7509, "Lighthouse of Paper Tides")
        val a = async(Dispatchers.Default) { sync.drainLinkQueue() }
        val b = async(Dispatchers.Default) { sync.drainLinkQueue() }
        assertEquals(listOf(0, 0), listOf(a.await(), b.await()))
        assertEquals(1, sends(7509))
    }

    /** §14.22: con la sincronización automática apagada no se envía nada (queda en Shiori). */
    @Test fun autoSyncOffSendsNothing() = runBlocking {
        sync.autoSync = false
        byId[7502] = node(7502, "Garden of Copper Bells")
        autoLinked(sync, "md-s2", 7502, "Garden of Copper Bells")
        sync.drainLinkQueue()
        assertEquals(0, sends(7502))
    }

    /** §14.23: con «Añadir obras nuevas» apagado, la que no está en tu lista no se añade. */
    @Test fun autoAddOffDoesNotAddMissing() = runBlocking {
        val s = with(MalOptions(autoAdd = false))
        byId[7503] = node(7503, "Archive of Silent Moons")
        autoLinked(s, "md-s3", 7503, "Archive of Silent Moons")
        assertEquals(0, s.drainLinkQueue())
        assertEquals(0, sends(7503))
    }

    /** §14.24: sin conexión se queda en la cola (guardada); al volver se envía una sola vez. */
    @Test fun offlineStaysQueuedAndIsSentOnce() = runBlocking {
        val w = autoLinked(sync, "md-s4", 7504, "Bridge of Hollow Stars")
        // byId sin la obra: la consulta falla como sin conexión.
        assertEquals(1, sync.drainLinkQueue())
        assertEquals(0, sends(7504))
        // Otra instancia (app reiniciada) ve la misma cola.
        val restarted = MalSync(context, mal, db, repository, CoroutineScope(Dispatchers.Unconfined), spacingMs = 0)
        byId[7504] = node(7504, "Bridge of Hollow Stars")
        restarted.identifyNow(w)
        assertEquals(0, restarted.pushPending())
        assertEquals(1, sends(7504))
        assertEquals(0, restarted.drainLinkQueue())
        assertEquals(1, sends(7504))
    }

    /** §14.27: una que quitaste de tu lista desde Shiori no se vuelve a añadir sola. */
    @Test fun removedFromRemoteListIsNotReAdded() = runBlocking {
        byId[7505] = node(7505, "Mirror of Last Winter")
        val w = autoLinked(sync, "md-s5", 7505, "Mirror of Last Winter")
        db.malLinkDao().upsert(db.malLinkDao().get(w)!!.copy(offList = true))
        sync.drainLinkQueue()
        assertEquals(0, sends(7505))
    }

    /** §8: si ya estaba en tu lista, se respeta lo de MyAnimeList (antes se reescribía con lo de Shiori). */
    @Test fun alreadyInRemoteListIsRespected() = runBlocking {
        byId[7506] = inList(7506, "Orchard of Paper Kings", "reading", 5)
        val w = autoLinked(sync, "md-s6", 7506, "Orchard of Paper Kings")
        sync.drainLinkQueue()
        assertEquals(0, sends(7506))
        assertEquals(5, db.malLinkDao().get(w)!!.malChaptersRead)
    }

    /** §7–8: una propuesta por confirmar (sin número) nunca se sincroniza. */
    @Test fun pendingProposalIsNeverSynced() = runBlocking {
        val w = add("md-s7", "Horizon")
        searchByQuery["Horizon"] = page(node(7507, "Horizon"), node(7508, "Horizon"))
        sync.identifyNow(w)
        assertEquals(0, db.malLinkDao().get(w)!!.malId)
        sync.drainLinkQueue()
        assertTrue(patches.none { it.startsWith("PATCH") })
    }

    /** §9: recuentos del panel (pendientes, en tu lista) y §10: historial acotado con lo último de cada tipo. */
    @Test fun panelCountsAndBoundedHistory() = runBlocking {
        byId[7509] = node(7509, "Lantern of Embers")
        val w = autoLinked(sync, "md-s8", 7509, "Lantern of Embers")
        sync.drainLinkQueue()
        val c = sync.observeLinkCounts().first()
        assertEquals(1, c.linked)
        assertEquals(1, c.inRemoteList)
        assertEquals(0, c.pending)
        repeat(20) { sync.identifier.history(w, MalHistoryEntity.SEARCH, 0, "Búsqueda $it") }
        assertEquals(MalHistoryEntity.KEEP, db.malHistoryDao().of(w).size)
        val text = sync.diagnosis(w)
        assertTrue(text.contains("Lo último de cada tipo"))
        assertTrue(text.contains("Búsqueda 19"))
        assertTrue(!text.contains("Búsqueda 0 "))
    }

    /** §14.13: una corrección con el envío aún pendiente no manda nada a la equivocada (lo pendiente va a la vigente). */
    @Test fun correctionWithPendingOperations() = runBlocking {
        val w = autoLinked(sync, "md-s9", 7511, "Clocktower of Brine")
        assertEquals(1, sync.drainLinkQueue()) // sin conexión: pendiente
        sync.link(w, MalEntry(7512, "Clocktower of Brine (2nd)", emptyList(), null, 0))
        byId[7511] = node(7511, "Clocktower of Brine")
        byId[7512] = node(7512, "Clocktower of Brine (2nd)")
        sync.drainLinkQueue()
        sync.pushPending()
        assertEquals("nada a la equivocada: $patches", 0, sends(7511))
        assertEquals(0, sync.drainLinkQueue())
    }

    /** §14.25: lo pendiente de una cuenta no se envía a otra tras cambiar de cuenta, ni se queda en la cola para siempre. */
    @Test fun accountChangeWithPendingSendsNothingToTheNewAccount() = runBlocking {
        val w = autoLinked(sync, "md-s10", 7513, "Lighthouse of Saltglass")
        assertEquals(1, sync.drainLinkQueue())
        // La vinculación se hizo con otra cuenta (la conectada ahora es la 1).
        db.malLinkDao().upsert(db.malLinkDao().get(w)!!.copy(account = 99))
        byId[7513] = node(7513, "Lighthouse of Saltglass")
        assertEquals(0, sync.drainLinkQueue())
        assertEquals(0, sends(7513))
        assertEquals("la vinculación se conserva", 7513, db.malLinkDao().get(w)!!.malId)
    }

    /** §14.26: varios reintentos fallidos y luego uno bueno envían una sola vez; volver a encolarla no la duplica. */
    @Test fun retriesDoNotDuplicate() = runBlocking {
        val w = autoLinked(sync, "md-s11", 7514, "Harbor of Quiet Tides")
        repeat(3) { assertEquals(1, sync.drainLinkQueue()) }
        sync.identifyNow(w) // otra identificación de la misma obra
        byId[7514] = node(7514, "Harbor of Quiet Tides")
        assertEquals(0, sync.drainLinkQueue())
        assertEquals(0, sync.drainLinkQueue())
        sync.pushPending()
        assertEquals(1, sends(7514))
    }
}
