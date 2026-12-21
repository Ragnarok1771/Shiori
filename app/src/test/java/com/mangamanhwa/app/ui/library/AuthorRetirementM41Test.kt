package com.mangamanhwa.app.ui.library

import com.mangamanhwa.app.data.ReadingStatus
import com.mangamanhwa.app.data.collections.RuleCondition
import com.mangamanhwa.app.data.collections.RuleField
import com.mangamanhwa.app.data.collections.SmartRules
import com.mangamanhwa.app.data.local.LibraryEntity
import com.mangamanhwa.app.data.people.Credit
import com.mangamanhwa.app.data.people.CreditRole
import com.mangamanhwa.app.data.people.WorkCredit
import com.mangamanhwa.app.data.tutorials.Tutorials
import com.mangamanhwa.app.ui.collections.ADDABLE_FIELDS
import com.mangamanhwa.app.ui.collections.CollectionRules
import com.mangamanhwa.app.ui.detail.creditLines
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

/** M4.1 §9–10 (pruebas 25–27 de §13): búsqueda por autor retirada, colecciones antiguas intactas y créditos discretos. */
class AuthorRetirementM41Test {
    private fun item(id: String, title: String, credits: List<WorkCredit> = emptyList()) = LibraryItem(
        entry = LibraryEntity(id, title, null, "ko", ReadingStatus.READING.name, 1, 1),
        progress = null,
        credits = credits,
    )

    private val jang = WorkCredit("n:jang sung-rak", "Jang Sung-rak", CreditRole.ART)
    private val library = listOf(
        item("w:1", "Lector Omnisciente", listOf(jang)),
        item("w:2", "Torre Ficticia", listOf(WorkCredit("n:otra", "Otra Persona", CreditRole.STORY))),
        item("w:3", "Sin Autores"),
    )

    // ---- 25: la búsqueda por autor está retirada del todo ----

    @Test fun t25_librarySearchesTitlesOnlyAndTutorialsNoLongerOfferAuthorSearch() {
        fun found(query: String) = organizeLibrary(library, LibraryFilters(query = query), ReadingStatus.entries, LocalDate.of(2026, 12, 1), ZoneOffset.UTC)
            .flatMap { it.items }.map { it.entry.mangaId }
        assertEquals(emptyList<String>(), found("Jang Sung-rak"))
        assertEquals(listOf("w:1"), found("omnisciente"))
        assertNull(Tutorials.topic("autor"))
        assertNull(Tutorials.topic("autores"))
        assertEquals(emptyList<Any>(), Tutorials.search("dibujante"))
        assertFalse(Tutorials.topics.any { t -> t.summary.contains("autor", ignoreCase = true) })
    }

    // ---- 26: una colección inteligente antigua con condición de autor no cambia ----

    @Test fun t26_oldSmartCollectionWithAuthorRuleKeepsItsWorksButNoNewOnes() {
        val rule = RuleCondition(RuleField.PERSON.name, listOf(CollectionRules.personRaw(jang.personId, jang.name)), scope = "ANY")
        val rules = SmartRules(true, listOf(rule))
        assertEquals(listOf("w:1"), library.filter { CollectionRules.matches(rules, it) }.map { it.entry.mangaId })
        assertEquals("Autor o artista: Jang Sung-rak", CollectionRules.describe(rule))
        assertFalse(RuleField.PERSON in ADDABLE_FIELDS)
        assertEquals(RuleField.entries.size - 1, ADDABLE_FIELDS.size)
    }

    // ---- 27: créditos secundarios: por función, sin repetir entre proveedores ----

    @Test fun t27_creditsGroupedByRoleWithoutDuplicatesAcrossProviders() {
        val lines = creditLines(
            listOf(
                Credit("Jang Sung-rak", CreditRole.ART),
                Credit("Sung-Rak Jang", CreditRole.ART), // el mismo, escrito como lo da otro proveedor
                Credit("Autora Ficticia", CreditRole.STORY),
                Credit("Autora Ficticia (Story)", CreditRole.UNKNOWN),
                Credit("Persona Doble", CreditRole.STORY),
                Credit("Persona Doble", CreditRole.ART),
            ),
        )
        assertEquals(
            listOf(
                "Historia" to listOf("Autora Ficticia"),
                "Arte" to listOf("Jang Sung-rak"),
                "Historia y arte" to listOf("Persona Doble"),
            ),
            lines,
        )
        assertTrue(creditLines(emptyList()).isEmpty())
    }
}
