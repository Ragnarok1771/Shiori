package com.mangamanhwa.app.data

import com.mangamanhwa.app.data.local.LibraryEntity
import com.mangamanhwa.app.data.mal.IdConfidence
import com.mangamanhwa.app.data.mal.IdStatus
import com.mangamanhwa.app.data.mal.IdentityScorer
import com.mangamanhwa.app.data.mal.MalEntry
import com.mangamanhwa.app.data.mal.WorkFacts
import com.mangamanhwa.app.data.mal.WorkMatcher
import com.mangamanhwa.app.data.people.Credit
import com.mangamanhwa.app.data.people.WorkPersonEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * M4.4 §4 y §14 (pruebas 7–12): confianza de la identificación sin excepciones por título. Un nombre corto o compartido
 * no basta por sí solo, los autores se comparan por nombre completo (no por letras ni por un apellido) y una candidata
 * poco respaldada no corta la búsqueda por las páginas siguientes. Obras y autores inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MalConfidenceM44Test : MalTestBase() {
    private fun entry(id: Int, title: String, type: String = "manhwa", alts: List<String> = emptyList(), authors: List<String> = emptyList()) =
        MalEntry(id, title, alts, null, 0, mediaType = type, authors = authors)

    /** §14.7: un nombre alternativo que comparten dos obras distintas no vincula ninguna sola. */
    @Test fun alternativeSharedByTwoWorksNeedsConfirmation() {
        val v = IdentityScorer.evaluate(
            WorkFacts(listOf("Crimson Blade Chronicle"), "ko"),
            listOf(entry(801, "Blade of Crimson", alts = listOf("Crimson Blade Chronicle")), entry(802, "Red Sword Saga", alts = listOf("Crimson Blade Chronicle"))),
        )
        assertNotEquals(IdConfidence.HIGH, v.confidence)
    }

    /** §14.8: un título corto y genérico sin ningún otro dato se confirma a mano (antes se vinculaba solo). */
    @Test fun genericTitleWithoutEvidenceIsNotLinkedAlone() {
        val alone = IdentityScorer.evaluate(WorkFacts(listOf("Return")), listOf(entry(811, "Return")))
        assertEquals(IdConfidence.MEDIUM, alone.confidence)
        assertTrue(alone.reason, "poco distintivo" in alone.reason)
        // Con algo a favor (mismo país de origen) o un título distintivo, sí.
        assertEquals(IdConfidence.HIGH, IdentityScorer.evaluate(WorkFacts(listOf("Return"), "ko"), listOf(entry(811, "Return"))).confidence)
        assertEquals(IdConfidence.HIGH, IdentityScorer.evaluate(WorkFacts(listOf("Return of the Ninth Sword")), listOf(entry(812, "Return of the Ninth Sword"))).confidence)
    }

    /** §14.9: un manga japonés con el mismo título que el manhwa coreano de la Biblioteca no se vincula solo. */
    @Test fun japaneseMangaVersusKoreanManhwa() {
        val v = IdentityScorer.evaluate(WorkFacts(listOf("Moonlit Swordsman Returns"), "ko"), listOf(entry(821, "Moonlit Swordsman Returns", type = "manga")))
        assertNotEquals(IdConfidence.HIGH, v.confidence)
        assertTrue(v.best!!.conflict)
    }

    /** §14.10: un apellido compartido no son «los mismos autores» (antes desempataba entre homónimos). */
    @Test fun sharedSurnameIsNotTheSameAuthor() {
        assertEquals(null, WorkMatcher.authorsAgree(listOf("Kim Daho"), listOf("Kim Soran")))
        assertEquals(true, WorkMatcher.authorsAgree(listOf("Kim Daho"), listOf("Daho Kim")))
        assertEquals(false, WorkMatcher.authorsAgree(listOf("Kim Daho"), listOf("Park Jiwoo")))
        val v = IdentityScorer.evaluate(
            WorkFacts(listOf("Silent Tower"), "ko", listOf("Kim Daho")),
            listOf(entry(831, "Silent Tower", authors = listOf("Kim Soran")), entry(832, "Silent Tower", authors = listOf("Lee Haneul"))),
        )
        assertNotEquals(IdConfidence.HIGH, v.confidence)
    }

    /** §14.11: dos nombres distintos con las mismas letras no son el mismo autor (antes se ordenaban las letras). */
    @Test fun anagramAuthorsAreDifferent() {
        assertFalse(WorkMatcher.authorsStrong(listOf("Lee Min"), listOf("Mil Nee")))
        assertFalse(WorkMatcher.authorsStrong(listOf("Kang Ira"), listOf("Gina Kar")))
        // Lo que sí es el mismo nombre se sigue reconociendo.
        assertTrue(WorkMatcher.authorsStrong(listOf("Kim Ji-hoon"), listOf("Jihoon Kim")))
        assertTrue(WorkMatcher.authorsStrong(listOf("Chu-Gong"), listOf("Chugong")))
        assertTrue(WorkMatcher.authorsStrong(listOf("Seo Yun Ha"), listOf("Ha Seo Yun")))
    }

    /** §14.12: la primera página trae una homónima sin más datos; la de verdad está en la siguiente y se encuentra. */
    @Test fun weakExactCandidateDoesNotStopThePages() = runBlocking {
        val w = repository.works.ensure("md-cf12", "Return")
        db.libraryDao().upsert(LibraryEntity(w, "Return", null, null, ReadingStatus.READING.name, 1, 1, sourceId = "md-cf12"))
        repository.people.save(w, WorkPersonEntity.SOURCE_PROVIDER, listOf(Credit("Han Seol")))
        val filler = (1..49).map { node(890000 + it, "Other Story $it") }
        searchByQuery["Return"] = pageWithMore(*(filler + node(891001, "Return", type = "manga")).toTypedArray())
        searchByQuery["Return@50"] = page(node(891002, "Return", authors = listOf("Seol" to "Han")))
        val out = sync.identifier.identify(w, force = true)
        assertTrue(pagesAsked.toList().toString(), "Return@50" in pagesAsked)
        assertEquals(out.message, IdStatus.LINKED, out.status)
        assertEquals(891002, malOf(w))
    }
}
