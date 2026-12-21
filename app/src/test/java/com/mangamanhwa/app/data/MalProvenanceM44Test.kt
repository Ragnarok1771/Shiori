package com.mangamanhwa.app.data

import com.mangamanhwa.app.data.covers.WorkCoverEntity
import com.mangamanhwa.app.data.local.ChapterProgressEntity
import com.mangamanhwa.app.data.mal.MalEntry
import com.mangamanhwa.app.data.mal.MalMetaEntity
import com.mangamanhwa.app.data.meta.ExternalMetaEntity
import com.mangamanhwa.app.data.people.WorkPersonEntity
import com.mangamanhwa.app.data.works.TitleQueries
import com.mangamanhwa.app.data.works.WorkTitleEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * M4.4 §3 y §14 (pruebas 1–6, 33–35): de dónde viene cada título de una obra y qué se retira al cambiar una vinculación de
 * MyAnimeList equivocada. Obras y números inventados (como el caso de investigación: una obra vinculada primero a una
 * entrada equivocada y después a la correcta), base de datos real en memoria y sin red.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MalProvenanceM44Test : MalTestBase() {
    private val wrong = MalEntry(7101, "Archmage of the Endless Tower", listOf("Endless Tower Archmage", "Torre Sin Fin"), null, 0, authors = listOf("Kim Daho"))
    private val right = MalEntry(7102, "The Boundless Mage", listOf("Boundless Mage", "Mago Sin Límites"), null, 0, authors = listOf("Lee Soran"))

    private suspend fun active(workId: String) = db.workTitleDao().of(workId).map { it.title }.toSet()
    private suspend fun kinds(workId: String) = db.workTitleDao().ofIncludingFormer(workId).associate { it.title to it.kind }

    private suspend fun meta(e: MalEntry) = db.malMetaDao().upsert(
        MalMetaEntity(e.id, e.title, e.altTitles.joinToString("|"), "manhwa", "", "white", e.authors.joinToString("|"), 0, null, 1),
    )

    /** §14.1: cambiar a la correcta retira los nombres que solo traía la equivocada (antes se quedaban y sumaban «Coincide un título»). */
    @Test fun relinkRetiresTitlesOfTheWrongEntry() = runBlocking {
        val w = add("md-p1", "El mago sin límites")
        sync.link(w, wrong)
        assertTrue("Torre Sin Fin" in active(w))
        sync.link(w, right)
        val now = active(w)
        assertTrue(now.containsAll(listOf("The Boundless Mage", "Boundless Mage", "Mago Sin Límites")))
        assertFalse("Quedan nombres de la equivocada: $now", now.any { it in listOf(wrong.title) + wrong.altTitles })
        // Se conservan (recuperables), pero retirados.
        assertEquals(WorkTitleEntity.FORMER, kinds(w)["Torre Sin Fin"])
        assertEquals(listOf(right.id), repository.works.malRefs(w))
        assertEquals(right.id, malOf(w))
        assertTrue(wrong.id in db.malIdentifyDao().get(w)!!.rejectedIds)
        // No vale como prueba para identificar: los de MyAnimeList no confirman su propia vinculación.
        assertTrue(sync.identifier.evidenceTitles(w).none { it.kind == WorkTitleEntity.MAL })
    }

    /** §14.2: autores, catálogos y portada automática de la equivocada no se quedan; la portada elegida a mano sí. */
    @Test fun relinkDropsDependentMetadataButKeepsManualCover() = runBlocking {
        val w = add("md-p2", "El mago sin límites")
        sync.link(w, wrong)
        db.externalMetaDao().upsert(ExternalMetaEntity(w, "MANGAUPDATES", "9", null, "Archmage of the Endless Tower", null, null, null, null, null, "", "", "HIGH", null, null, 5, null))
        db.coverDao().upsert(WorkCoverEntity(w, "https://covers.test/elegida.jpg", "MAL", "mal:${wrong.id}", manual = true, updatedAt = 1))
        assertTrue(db.workPeopleDao().of(w).any { it.name == "Kim Daho" && it.source == WorkPersonEntity.SOURCE_MAL })
        sync.link(w, right)
        val people = db.workPeopleDao().of(w).filter { it.source == WorkPersonEntity.SOURCE_MAL }.map { it.name }
        assertEquals(listOf("Lee Soran"), people)
        val mu = db.externalMetaDao().get(w, "MANGAUPDATES")!!
        assertEquals("NONE", mu.identity)
        assertEquals(0L, mu.fetchedAt)
        assertEquals("https://covers.test/elegida.jpg", db.coverDao().get(w)!!.url)
        assertTrue(db.coverDao().get(w)!!.manual)
    }

    /** §14.3: un alias tuyo se queda como tuyo aunque una vinculación traiga el mismo nombre (antes pasaba a ser de MyAnimeList). */
    @Test fun userAliasSurvivesLinkAndRelink() = runBlocking {
        val w = add("md-p3", "El mago sin límites")
        sync.addAlias(w, "Torre Sin Fin", "El mago sin límites")
        sync.addAlias(w, "Mi mago favorito", "El mago sin límites")
        sync.link(w, wrong)
        assertEquals(WorkTitleEntity.USER, kinds(w)["Torre Sin Fin"])
        sync.link(w, right)
        assertEquals(WorkTitleEntity.USER, kinds(w)["Torre Sin Fin"])
        assertEquals(WorkTitleEntity.USER, kinds(w)["Mi mago favorito"])
        assertTrue(active(w).containsAll(listOf("Torre Sin Fin", "Mi mago favorito")))
    }

    /** §14.4: un nombre que traen la equivocada y una fuente no se pierde al retirarla (conserva la fuente). */
    @Test fun titleSharedWithAProviderIsKept() = runBlocking {
        val w = add("md-p4", "El mago sin límites")
        sync.identifier.rememberTitles(w, listOf("Endless Tower Archmage"), WorkTitleEntity.PROVIDER, "md-p4")
        sync.link(w, wrong)
        // Al revés también: primero de MyAnimeList y luego lo trae la fuente.
        sync.identifier.rememberTitles(w, listOf("Torre Sin Fin"), WorkTitleEntity.PROVIDER, "md-p4")
        sync.link(w, right)
        val now = active(w)
        assertTrue(now.containsAll(listOf("Endless Tower Archmage", "Torre Sin Fin")))
        assertFalse(wrong.title in now)
        val refs = db.workTitleRefDao().of(w).filter { it.norm == TitleQueries.norm("Torre Sin Fin") }.map { it.ref }
        assertEquals(listOf("md-p4"), refs)
    }

    /** Lo que dejó la 1.0.199: dos números de MyAnimeList y los nombres de ambos, sin procedencia. */
    private suspend fun legacy(ref: String): String {
        val w = add(ref, "El mago sin límites")
        repository.works.attach(w, MalIds.of(wrong.id))
        repository.works.attach(w, MalIds.of(right.id), prefer = true)
        db.workTitleDao().upsertAll(
            (listOf(wrong.title) + wrong.altTitles + right.title + right.altTitles + "Nombre dudoso de MyAnimeList")
                .map { WorkTitleEntity(w, TitleQueries.norm(it), it, WorkTitleEntity.MAL, 1) },
        )
        db.workTitleDao().upsert(WorkTitleEntity(w, TitleQueries.norm("Mi alias"), "Mi alias", WorkTitleEntity.USER, 1))
        meta(wrong)
        meta(right)
        return w
    }

    /** §14.5: la reparación retira la referencia antigua y sus nombres; los del número vigente quedan respaldados por él. */
    @Test fun repairCleansInheritedData() = runBlocking {
        val w = legacy("md-p5")
        assertEquals(2, repository.works.malRefs(w).size)
        assertTrue(sync.identifier.repair(w) > 0)
        assertEquals(listOf(right.id), repository.works.malRefs(w))
        val now = active(w)
        assertFalse(now.any { it in listOf(wrong.title) + wrong.altTitles })
        assertTrue(now.containsAll(listOf(right.title) + right.altTitles))
        val backed = db.workTitleRefDao().of(w).filter { it.ref == MalIds.of(right.id) }.map { it.norm }.toSet()
        assertEquals((listOf(right.title) + right.altTitles).map(TitleQueries::norm).toSet(), backed)
    }

    /** §14.6: repetir la reparación no cambia nada más ni duplica nada. */
    @Test fun repairIsRepeatable() = runBlocking {
        val w = legacy("md-p6")
        sync.identifier.repair(w)
        val titles = db.workTitleDao().ofIncludingFormer(w).sortedBy { it.norm }
        val refs = db.workTitleRefDao().of(w).sortedBy { it.norm + it.ref }
        assertEquals(0, sync.identifier.repair(w))
        assertEquals(0, sync.identifier.repairAll())
        assertEquals(titles, db.workTitleDao().ofIncludingFormer(w).sortedBy { it.norm })
        assertEquals(refs, db.workTitleRefDao().of(w).sortedBy { it.norm + it.ref })
    }

    /** §14.34: la reparación conserva lo válido: alias, el dudoso (sin usarlo como prueba), lectura y vinculación vigente. */
    @Test fun repairKeepsValidData() = runBlocking {
        val w = legacy("md-p7")
        db.progressDao().upsert(ChapterProgressEntity("md-p7:c1", w, "1", 10, 10, true, 1, sourceId = "md-p7"))
        repository.people.save(w, WorkPersonEntity.SOURCE_PROVIDER, listOf(com.mangamanhwa.app.data.people.Credit("Lee Soran")))
        sync.identifier.repair(w)
        val k = kinds(w)
        assertEquals(WorkTitleEntity.USER, k["Mi alias"])
        assertEquals(WorkTitleEntity.MAL, k["Nombre dudoso de MyAnimeList"])
        assertFalse(sync.identifier.evidenceTitles(w).any { it.title == "Nombre dudoso de MyAnimeList" })
        assertEquals(1, db.progressDao().forManga(w).size)
        assertEquals(right.id, malOf(w))
        assertTrue(db.workPeopleDao().of(w).any { it.source == WorkPersonEntity.SOURCE_PROVIDER })
    }

    /** §14.33: una copia con la vinculación antigua no la vuelve a añadir ni resucita sus nombres. */
    @Test fun restoringAnOldBackupKeepsTheCurrentLink() = runBlocking {
        val w = add("md-p8", "El mago sin límites")
        sync.link(w, wrong)
        val old = com.mangamanhwa.app.data.backup.ShioriBackup(
            createdAt = 1, works = listOfNotNull(db.workDao().work(w)), workRefs = db.workDao().allRefs(),
            workTitles = db.workTitleDao().all(), library = db.libraryDao().getAll(), malLinks = db.malLinkDao().all(),
        )
        sync.link(w, right)
        meta(wrong)
        val backups = com.mangamanhwa.app.data.backup.BackupManager(context, db, SettingsRepository(context), manager)
        backups.afterRestore = { sync.identifier.repairAll() }
        backups.restoreData(old)
        assertEquals(listOf(right.id), repository.works.malRefs(w))
        assertFalse(active(w).any { it in listOf(wrong.title) + wrong.altTitles })
    }

    /** §14.35: retirar un número de otra obra no toca su lectura (solo lo que venía de ese número). */
    @Test fun movingALinkNeverTouchesTheOtherWorksProgress() = runBlocking {
        val other = add("md-p9a", "Obra que se quitó")
        sync.link(other, wrong)
        db.progressDao().upsert(ChapterProgressEntity("md-p9a:c1", other, "1", 3, 10, false, 1, sourceId = "md-p9a"))
        db.libraryDao().delete(other)
        val w = add("md-p9b", "El mago sin límites")
        sync.link(w, wrong)
        assertEquals(wrong.id, malOf(w))
        assertEquals(null, malOf(other))
        assertEquals(listOf(3), db.progressDao().forManga(other).map { it.lastPage })
        assertEquals(WorkTitleEntity.FORMER, kinds(other)["Torre Sin Fin"])
        assertTrue("Torre Sin Fin" in active(w))
    }
}
