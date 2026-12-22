package com.mangamanhwa.app.data

import com.mangamanhwa.app.data.backup.BackupManager
import com.mangamanhwa.app.data.backup.ShioriBackup
import com.mangamanhwa.app.data.mal.MalEntry
import com.mangamanhwa.app.data.mal.MalMetaEntity
import com.mangamanhwa.app.data.meta.ExternalMetaEntity
import com.mangamanhwa.app.data.people.Credit
import com.mangamanhwa.app.data.people.WorkPersonEntity
import com.mangamanhwa.app.data.works.TitleQueries
import com.mangamanhwa.app.data.works.WorkTitleEntity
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
 * M4.4 §15: lo que encontró la revisión independiente (Agent Skills) en el código de M4.4, cada caso con su prueba.
 * Obras, números y autores inventados; base de datos real en memoria y sin red.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MalReviewFixesM44Test : MalTestBase() {
    private val wrong = MalEntry(7201, "Archmage of the Endless Tower", listOf("Endless Tower Archmage", "Torre Sin Fin"), null, 0, authors = listOf("Kim Daho"))
    private val right = MalEntry(7202, "The Boundless Mage", listOf("Boundless Mage", "Mago Sin Límites"), null, 0, authors = listOf("Lee Soran"))

    private suspend fun meta(e: MalEntry) = db.malMetaDao().upsert(
        MalMetaEntity(e.id, e.title, e.altTitles.joinToString("|"), "manhwa", "", "white", e.authors.joinToString("|"), 0, null, 1),
    )

    private suspend fun catalog(w: String, title: String) = db.externalMetaDao().upsert(
        ExternalMetaEntity(w, "MANGAUPDATES", "9", null, title, null, null, null, null, null, "", "", "HIGH", null, null, 5, null),
    )

    private suspend fun backupOf(w: String) = ShioriBackup(
        createdAt = 1, works = listOfNotNull(db.workDao().work(w)), workRefs = db.workDao().allRefs(),
        workTitles = db.workTitleDao().all(), library = db.libraryDao().getAll(), malLinks = db.malLinkDao().all(),
    )

    private fun backups() = BackupManager(context, db, SettingsRepository(context), manager)

    /** Revisión 1: «Esta no es mi obra» mientras se sincroniza toda la Biblioteca no se deshace (antes se usaba la copia del principio). */
    @Test fun notMineDuringAFullSyncIsNotUndone() = runBlocking {
        val a = add("md-f1a", "Moonlit Smith of the Northern Mountains")
        val b = add("md-f1b", "El mago sin límites")
        sync.link(a, MalEntry(7203, "Moonlit Smith of the Northern Mountains", emptyList(), null, 0))
        sync.link(b, wrong)
        db.malLinkDao().setDirty(a, true)
        patches.clear()
        var done = false
        // Mientras se envía la primera obra, dices que la segunda no es la tuya.
        onPatch = { if (!done) { done = true; runBlocking { sync.notMine(b) } } }
        sync.syncAll()
        assertTrue(done)
        assertFalse("Se envió la obra rechazada: $patches", patches.any { "/${wrong.id}/" in it })
        assertEquals(0, db.malLinkDao().get(b)!!.malId)
        assertNull(malOf(b))
    }

    /** Revisión 2: restaurar una copia de antes de «Esta no es mi obra» no vuelve a vincular la entrada rechazada. */
    @Test fun restoringAnOlderBackupDoesNotBringBackARejectedLink() = runBlocking {
        val w = add("md-f2", "El mago sin límites")
        sync.link(w, wrong)
        val old = backupOf(w)
        sync.notMine(w)
        backups().restoreData(old)
        assertNull(malOf(w))
        assertEquals(0, db.malLinkDao().get(w)!!.malId)
        assertEquals(-wrong.id, db.malLinkDao().get(w)!!.proposedMalId)
    }

    /** Revisión 3: lo que un catálogo encontró con la vinculación retirada no se usa para volver a buscar. */
    @Test fun staleCatalogDataIsNoEvidence() = runBlocking {
        val w = add("md-f3", "El mago sin límites")
        sync.link(w, wrong)
        catalog(w, "Archmage of the Endless Tower Catalogued")
        sync.notMine(w)
        searches.clear()
        mdQueries.clear()
        sync.identifier.identify(w, force = true)
        val asked = searches + mdQueries
        assertTrue(asked.isNotEmpty())
        assertFalse("Se buscó con el catálogo obsoleto: $asked", asked.any { "Catalogued" in it })
    }

    /** Lo que dejó la 1.0.199: dos números de MyAnimeList y los nombres de ambos, sin procedencia. */
    private suspend fun legacy(ref: String, withOldMeta: Boolean = true): String {
        val w = add(ref, "El mago sin límites")
        repository.works.attach(w, MalIds.of(wrong.id))
        repository.works.attach(w, MalIds.of(right.id), prefer = true)
        db.workTitleDao().upsertAll((listOf(wrong.title) + wrong.altTitles + right.title + right.altTitles).map { WorkTitleEntity(w, TitleQueries.norm(it), it, WorkTitleEntity.MAL, 1) })
        if (withOldMeta) meta(wrong)
        meta(right)
        return w
    }

    /** Revisión 4: reparar los restos de la vinculación antigua no borra los autores ni los catálogos de la vigente. */
    @Test fun repairKeepsTheCurrentLinksAuthorsAndCatalogs() = runBlocking {
        val w = legacy("md-f4")
        repository.people.save(w, WorkPersonEntity.SOURCE_MAL, listOf(Credit("Lee Soran")))
        catalog(w, right.title)
        assertTrue(sync.identifier.repair(w) > 0)
        assertEquals(listOf(right.id), repository.works.malRefs(w))
        assertEquals(listOf("Lee Soran"), db.workPeopleDao().of(w).filter { it.source == WorkPersonEntity.SOURCE_MAL }.map { it.name })
        assertEquals("HIGH", db.externalMetaDao().get(w, "MANGAUPDATES")!!.identity)
    }

    /** Revisión 7: sin la ficha del número antiguo no se sabe qué nombres eran suyos: se deja para otra vez, no se da por hecha. */
    @Test fun repairWithoutTheOldFichaIsLeftForLater() = runBlocking {
        val w = legacy("md-f5", withOldMeta = false)
        sync.identifier.repairAll()
        assertTrue(sync.identifier.repairPending)
        assertEquals(2, repository.works.malRefs(w).size)
        assertTrue(db.workTitleDao().of(w).any { it.title == "Torre Sin Fin" })
        // Cuando ya se puede leer, se termina.
        meta(wrong)
        sync.identifier.repairAll()
        assertFalse(sync.identifier.repairPending)
        assertEquals(listOf(right.id), repository.works.malRefs(w))
        assertFalse(db.workTitleDao().of(w).any { it.title == "Torre Sin Fin" })
    }

    /** Revisión 8: un alias tuyo de la copia vuelve a ser tuyo aunque en el móvil ese nombre esté retirado. */
    @Test fun backupAliasBeatsARetiredName() = runBlocking {
        val w = add("md-f6", "El mago sin límites")
        sync.link(w, wrong)
        sync.link(w, right)
        assertEquals(WorkTitleEntity.FORMER, db.workTitleDao().ofIncludingFormer(w).first { it.title == "Torre Sin Fin" }.kind)
        val copy = backupOf(w).copy(workTitles = listOf(WorkTitleEntity(w, TitleQueries.norm("Torre Sin Fin"), "Torre Sin Fin", WorkTitleEntity.USER, 1)))
        backups().restoreData(copy)
        assertEquals(WorkTitleEntity.USER, db.workTitleDao().ofIncludingFormer(w).first { it.title == "Torre Sin Fin" }.kind)
    }
}
