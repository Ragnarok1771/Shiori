package com.mangamanhwa.app.data

import com.mangamanhwa.app.data.local.ChapterProgressEntity
import com.mangamanhwa.app.data.mal.LinkCheck
import com.mangamanhwa.app.data.mal.MalEntry
import com.mangamanhwa.app.data.mal.MalMetaEntity
import com.mangamanhwa.app.data.people.WorkPersonEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * M4.4 §5–6 y §14 (pruebas 13 y 14): «Esta no es mi obra» y la comprobación de las vinculaciones que ya existen. Obras y
 * números inventados, sin red.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MalManageM44Test : MalTestBase() {
    private val wrong = MalEntry(7201, "Crimson Lantern Knight", listOf("Lantern Knight"), null, 0, authors = listOf("Park Hayun"))

    private fun meta(id: Int, title: String, alts: List<String> = emptyList(), type: String = "manhwa", authors: List<String> = emptyList()) =
        MalMetaEntity(id, title, alts.joinToString("|"), type, "", "white", authors.joinToString("|"), 0, null, System.currentTimeMillis())

    /** §14.13: «Esta no es mi obra» retira la vinculación y lo suyo, conserva la lectura y no toca tu lista de MyAnimeList. */
    @Test fun notMineKeepsReadingAndNeverTouchesTheRemoteList() = runBlocking {
        val w = add("md-n1", "El caballero del farol")
        db.progressDao().upsert(ChapterProgressEntity("c1", w, "1", 1, 1, completed = true, updatedAt = 1))
        sync.link(w, wrong)
        assertTrue(db.malLinkDao().get(w)!!.malId == wrong.id)
        patches.clear()
        val r = sync.notMine(w)!!
        assertEquals(wrong.id, r.malId)
        assertTrue("Se envió a MyAnimeList: $patches", patches.isEmpty())
        assertTrue(r.mayBeInList)
        assertNull(malOf(w))
        val link = db.malLinkDao().get(w)!!
        assertEquals(0, link.malId)
        assertEquals(-wrong.id, link.proposedMalId)
        assertTrue(wrong.id in db.malIdentifyDao().get(w)!!.rejectedIds)
        assertFalse(db.workTitleDao().of(w).any { it.title == "Lantern Knight" })
        assertTrue(db.workPeopleDao().of(w).none { it.source == WorkPersonEntity.SOURCE_MAL })
        // Lectura y Biblioteca intactas.
        assertTrue(db.progressDao().get("c1")!!.completed)
        assertTrue(db.libraryDao().get(w) != null)
        // Quitarla de tu lista es aparte (y solo esa entrada).
        assertTrue(sync.removeEntryFromList(wrong.id).isSuccess)
        assertEquals(listOf("DELETE /v2/manga/${wrong.id}/my_list_status"), patches.toList())
    }

    /** §14.14: tras «Esta no es mi obra», volver a buscar no la vuelve a proponer ni a vincular. */
    @Test fun notMineIsNeverProposedAgain() = runBlocking {
        val w = add("md-n2", "Crimson Lantern Knight")
        sync.link(w, wrong)
        sync.notMine(w)
        searchByQuery["Crimson Lantern Knight"] = page(node(wrong.id, wrong.title))
        sync.identifyNow(w)
        assertNull(malOf(w))
        assertTrue(db.malLinkDao().get(w)!!.proposedMalId <= 0)
    }

    /** §6: la comprobación señala lo dudoso, retira restos solos y no cambia ninguna vinculación. */
    @Test fun linkCheckFlagsSuspectsWithoutChangingLinks() = runBlocking {
        val ok = add("md-k1", "Boundless Mage", lang = "ko")
        titles(ok, "The Boundless Mage")
        val novel = add("md-k2", "Silver Archive", lang = "ko")
        val country = add("md-k3", "Iron Garden", lang = "ja")
        sync.link(ok, MalEntry(7301, "The Boundless Mage", listOf("Boundless Mage"), null, 0))
        sync.link(novel, MalEntry(7302, "Silver Archive", emptyList(), null, 0))
        sync.link(country, MalEntry(7303, "Iron Garden", emptyList(), null, 0))
        db.malMetaDao().upsert(meta(7301, "The Boundless Mage", listOf("Boundless Mage")))
        db.malMetaDao().upsert(meta(7302, "Silver Archive", type = "light_novel"))
        db.malMetaDao().upsert(meta(7303, "Iron Garden", type = "manhwa"))
        // Un resto de una vinculación antigua junto a la vigente (de versiones anteriores).
        repository.works.attach(ok, "mal:7399")
        db.malMetaDao().upsert(meta(7399, "Other Mage"))
        sync.runLinkCheck()
        val c = sync.linkCheck.value
        assertTrue(c.finished)
        assertEquals(3, c.done)
        assertEquals(setOf(novel, country), c.suspects.map { it.workId }.toSet())
        assertTrue(c.repaired >= 1)
        assertEquals(listOf(7301), repository.works.malRefs(ok))
        assertEquals(7302, malOf(novel))
        assertEquals(7303, malOf(country))
        assertTrue(c.suspects.first { it.workId == novel }.detail.contains("elegida por ti"))
    }

    /** §6: cada señal por separado (función pura). */
    @Test fun linkCheckReasons() {
        fun r(own: List<String> = listOf("Boundless Mage"), mal: String = "Boundless Mage", alts: List<String> = emptyList(), oa: List<String> = emptyList(), ma: List<String> = emptyList(), origin: String? = null, type: String? = "manhwa", shared: String? = null) =
            LinkCheck.reasons(own, mal, alts, oa, ma, origin, type, shared)
        assertTrue(r().isEmpty())
        assertEquals(1, r(type = "novel").size)
        assertEquals(1, r(origin = "zh").size)
        assertEquals(1, r(oa = listOf("Kim Daho"), ma = listOf("Lee Soran")).size)
        assertTrue(r(oa = listOf("Kim Daho"), ma = listOf("Kim Daho")).isEmpty())
        assertEquals(1, r(own = listOf("Mago sin límites", "Le mage infini"), mal = "Crimson Tower").size)
        // Con un solo título (la traducción) no se saca nada de los títulos.
        assertTrue(r(own = listOf("Mago sin límites"), mal = "Boundless Mage").isEmpty())
        assertEquals(1, r(mal = "Boundless Mage Season 2", alts = listOf("Boundless Mage")).size)
        assertEquals(1, r(shared = "Otra obra").size)
    }
}
