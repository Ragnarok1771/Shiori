package com.mangamanhwa.app.data

import com.mangamanhwa.app.data.mal.IdStatus
import com.mangamanhwa.app.data.mal.MalEntry
import com.mangamanhwa.app.data.mal.MalIdentifyEntity
import com.mangamanhwa.app.data.mal.PendingState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * M5.1 §4.2: «Revisar pendientes» lista las obras sin vincular de la Biblioteca con el motivo que dejó su última búsqueda,
 * sin consultar nada; al vincular una (también a mano), sale de la lista y los recuentos cuadran. Obras inventadas.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MalPendingM51Test : MalTestBase() {
    @Test fun pendingWorksCarryTheirReasonAndLeaveWhenLinked() = runBlocking {
        val linked = add("md-p51a", "Obra Vinculada")
        sync.link(linked, MalEntry(9101, "Obra Vinculada", emptyList(), null, 0))
        val notFound = add("md-p51b", "Bosque de Papel")
        val insufficient = add("md-p51c", "Espada Quieta")
        val conflict = add("md-p51d", "Torre Norte")
        val waiting = add("md-p51e", "Mar de Sal")
        val fresh = add("md-p51f", "Río Lento")
        val now = System.currentTimeMillis()
        val dao = db.malIdentifyDao()
        dao.upsert(MalIdentifyEntity(notFound, IdStatus.NOT_FOUND.name, reason = "Ninguna obra con estos títulos", checkedAt = now))
        dao.upsert(MalIdentifyEntity(insufficient, IdStatus.INSUFFICIENT.name, reason = "Solo títulos en español", checkedAt = now))
        dao.upsert(MalIdentifyEntity(conflict, IdStatus.CONFLICT.name, checkedAt = now))
        dao.upsert(MalIdentifyEntity(waiting, IdStatus.RATE_LIMITED.name, checkedAt = now))
        searches.clear()
        mdQueries.clear()

        val rows = sync.observePending().first().associateBy { it.workId }
        assertEquals(setOf(notFound, insufficient, conflict, waiting, fresh), rows.keys)
        assertEquals(PendingState.NOT_FOUND, rows[notFound]!!.state)
        assertEquals("Ninguna obra con estos títulos", rows[notFound]!!.reason)
        assertEquals(PendingState.INSUFFICIENT, rows[insufficient]!!.state)
        assertEquals(PendingState.CONFLICT, rows[conflict]!!.state)
        assertEquals(PendingState.INCOMPLETE, rows[waiting]!!.state)
        assertEquals(PendingState.UNREVIEWED, rows[fresh]!!.state)
        assertEquals("Bosque de Papel", rows[notFound]!!.title)
        assertTrue("mirar la lista no busca nada: $searches $mdQueries", searches.isEmpty() && mdQueries.isEmpty())

        // Vincularla a mano (la búsqueda manual confirma con link): sale de la lista y los recuentos cuadran.
        sync.link(notFound, MalEntry(9102, "Paper Forest", emptyList(), null, 0))
        val after = sync.observePending().first()
        assertTrue(after.none { it.workId == notFound })
        val counts = sync.observeLinkCounts().first()
        assertEquals(after.size, counts.unlinked)
        assertEquals(2, counts.linked)
    }
}
