package com.mangamanhwa.app.data

import com.mangamanhwa.app.data.mal.AltTitleParser
import com.mangamanhwa.app.data.mal.IdConfidence
import com.mangamanhwa.app.data.mal.IdentityScorer
import com.mangamanhwa.app.data.mal.MalEntry
import com.mangamanhwa.app.data.mal.WorkFacts
import com.mangamanhwa.app.data.mal.MalClient
import com.mangamanhwa.app.data.mal.WorkMatcher
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M4.2 §1.1: los nombres alternativos en los formatos reales con que las webs y extensiones los ponen en la
 * descripción (etiqueta con o sin «:», nombres debajo, listas por idioma, HTML, Markdown, separadores). Los títulos
 * son inventados; los formatos son los de las plantillas de extensiones más comunes (Madara, MangaThemesia, la de
 * MangaDex) y de webs que listan los nombres por idioma.
 */
class AltTitleParserM42Test {
    private fun p(text: String) = AltTitleParser.fromDescription(text)

    @Test fun madaraStyleCommaList() = assertEquals(
        listOf("마법사의 정원", "The Wizard's Garden", "Mahoutsukai no Niwa"),
        p("Un mago retirado cuida su jardín.\n\nNombres alternativos: 마법사의 정원, The Wizard's Garden, Mahoutsukai no Niwa"),
    )

    @Test fun mangaDexStyleBoldHeaderAndBullets() = assertEquals(
        listOf("The Last Archmage", "마지막 대마법사", "Saigo no Daimadoushi"),
        p("Sinopsis.\n\n---\n\n**Títulos alternativos:**\n• The Last Archmage\n• 마지막 대마법사\n• Saigo no Daimadoushi"),
    )

    @Test fun headerWithoutColonAndDashBullets() = assertEquals(
        listOf("Iron Blood Knight", "철혈의 기사"),
        p("Alternative Titles\n- Iron Blood Knight\n- 철혈의 기사\n\nSinopsis: un caballero vuelve."),
    )

    @Test fun languageListUnderHeader() = assertEquals(
        listOf("The Last Archmage", "마지막 대마법사", "最後の大魔導士", "最后的大魔导师", "Đại Pháp Sư Cuối Cùng"),
        p("Nombres alternativos\nInglés: The Last Archmage\nCoreano: 마지막 대마법사\nJaponés: 最後の大魔導士\nChino: 最后的大魔导师\nVietnamita: Đại Pháp Sư Cuối Cùng"),
    )

    @Test fun languageListWithoutHeader() {
        assertEquals(listOf("The Iron Knight", "철의 기사"), p("Sinopsis corta.\n[EN] The Iron Knight\n[KR] 철의 기사"))
        assertEquals(listOf("Second Spring", "두 번째 봄"), p("Sinopsis.\nEnglish: Second Spring\nKorean (Native): 두 번째 봄\nAutor: Alguien"))
    }

    @Test fun htmlEntitiesAndBreaks() = assertEquals(
        listOf("Moon Garden", "Sun & Stars", "나의 정원"),
        p("<p>Sinopsis.</p><p><strong>Otros nombres:</strong> Moon&nbsp;Garden / Sun &amp; Stars<br/>나의 정원</p>"),
    )

    @Test fun inlineAfterSynopsis() = assertEquals(
        listOf("Second Life Mage", "두 번째 삶의 마법사"),
        p("Un joven despierta en otro mundo. Nombres alternativos: Second Life Mage; 두 번째 삶의 마법사"),
    )

    @Test fun languageTagsInsideNames() = assertEquals(
        listOf("The Pale Knight", "창백한 기사"),
        p("Títulos alternativos: The Pale Knight (English), 창백한 기사 (Korean)"),
    )

    @Test fun pluralMarkersAndPipes() = assertEquals(listOf("Blue Tower", "푸른 탑"), p("Título(s) alternativo(s): Blue Tower | 푸른 탑"))

    @Test fun headerWithDashSeparatorAndBrackets() {
        assertEquals(listOf("Blue Tower", "Aoi Tou"), p("Alternative Names - Blue Tower ; Aoi Tou"))
        assertEquals(listOf("Blue Tower", "푸른 탑"), p("【Otros nombres】\r\nBlue Tower\r\n푸른 탑"))
    }

    @Test fun nativeTitleLineInLatinDescription() =
        assertEquals(listOf("창백한 기사"), p("La historia de un guerrero que lo pierde todo.\n창백한 기사\nMás texto aquí."))

    @Test fun ambiguousSeparatorsKeepWholeTitles() {
        assertEquals(listOf("Fate/Night"), p("Nombres alternativos: Fate/Night"))
        assertEquals(listOf("Moonlit Path/The Night Road", "Moonlit Path", "The Night Road"), p("Nombres alternativos: Moonlit Path/The Night Road"))
        assertEquals(listOf("Re:Start - Kara"), p("Nombres alternativos: Re:Start - Kara"))
        assertEquals(listOf("The Wizard’s Garden"), p("Nombres alternativos: The Wizard’s Garden"))
    }

    /** Nunca la sinopsis, los géneros, los autores ni otros campos. */
    @Test fun neverSynopsisGenresOrAuthors() {
        assertTrue(p("Era conocido como el Rey de las Sombras, temido por todos los reinos del continente.").isEmpty())
        assertTrue(p("Autor: Kim Minsu\nGéneros: Acción, Fantasía, Aventura\nEstado: En emisión").isEmpty())
        assertTrue(p("Inglés: sí\nUna historia de magia.").isEmpty())
        assertTrue(p("Otros nombres de la protagonista son Ana y Lucía.").isEmpty())
        assertEquals(listOf("A Pale Title"), p("Nombres alternativos:\nA Pale Title\nAutor: Someone\nGéneros: Acción"))
        assertEquals(
            listOf("The Pale Knight"),
            p("Títulos alternativos:\nThe Pale Knight\nEsta es la historia de un caballero que pierde todo y debe empezar de nuevo en un mundo cruel."),
        )
        assertTrue(p("Nombres alternativos: N/A").isEmpty())
    }

    @Test fun longListsAreNotCutAtTen() {
        val names = (1..25).map { "Alternative Name Number $it" }
        assertEquals(names, p("Títulos alternativos:\n" + names.joinToString("\n") { "• $it" }))
    }

    /** §1.4: una búsqueda larga se corta en un espacio, no a mitad de palabra (MyAnimeList admite 64 caracteres). */
    @Test fun longQueriesAreCutAtAWordBoundary() {
        val long = "The Reincarnated Swordmaster Who Was Betrayed By Everyone Returns To The Academy"
        val q = MalClient.searchText(long)
        assertTrue(q.length <= 64)
        assertTrue(long.startsWith("$q "))
        assertEquals("Short Title", MalClient.searchText("  Short   Title "))
    }

    /** §1.5: el mismo autor escrito junto o separado coincide; autores distintos siguen siendo distintos. */
    @Test fun authorsWrittenTogetherOrApart() {
        assertEquals(true, WorkMatcher.authorsAgree(listOf("Chu-Gong"), listOf("Chugong")))
        assertEquals(true, WorkMatcher.authorsAgree(listOf("Kim Ji Hoon"), listOf("Jihoon Kim")))
        assertFalse(WorkMatcher.authorsAgree(listOf("Park Minho"), listOf("Lee Seojun"))!!)
    }

    // ---- Revisión de código M4.2 ----

    /** «Obra - Historia paralela»: la primera parte es el título de otra obra; solo se parte entre alfabetos distintos. */
    @Test fun dashKeepsSpinOffTitleWhole() {
        assertEquals(listOf("Iron Blood Knight - Side Stories"), AltTitleParser.split("Iron Blood Knight - Side Stories"))
        assertEquals(listOf("Iron Blood Knight", "철혈의 기사"), AltTitleParser.split("Iron Blood Knight - 철혈의 기사"))
    }

    /** Una sinopsis por idiomas no aporta nombres; una lista separada sí. */
    @Test fun perLanguageSynopsisIsNotNames() {
        val found = p("English: A young hunter wakes up in a dungeon, fights monsters, gains power, and slowly rises to the top of the guild.\nKorean: 철혈의 기사")
        assertTrue(found.toString(), found.none { "hunter" in it || it == "gains power" })
        assertTrue(found.toString(), "철혈의 기사" in found)
    }

    /** Un apellido compartido no confirma autores; el nombre completo, en cualquier orden o junto, sí. */
    @Test fun strongAuthorsNeedTheWholeName() {
        assertFalse(WorkMatcher.authorsStrong(listOf("Kim Minsu"), listOf("Kim Taeho")))
        assertTrue(WorkMatcher.authorsStrong(listOf("Kim Ji-hoon"), listOf("Jihoon Kim")))
        assertTrue(WorkMatcher.authorsStrong(listOf("Chu-Gong", "Dubu"), listOf("Chugong")))
    }

    private fun mal(id: Int, title: String, authors: List<String>, year: Int? = null) =
        MalEntry(id, title, emptyList(), null, 0, mediaType = "manhwa", authors = authors, startYear = year)

    /** Homónimos de otra gente: se elige la de los mismos autores; un remake (otro año) o un apellido suelto no basta. */
    @Test fun sameTitleRuleNeedsOnlyAuthorConflicts() {
        val facts = WorkFacts(listOf("Iron Blood Knight"), "ko", authors = listOf("Kim Minsu"), year = 2020)
        val homonym = IdentityScorer.evaluate(facts, listOf(mal(1, "Iron Blood Knight", listOf("Kim Minsu"), 2020), mal(2, "Iron Blood Knight", listOf("Park Seojun"), 2020)))
        assertEquals(IdConfidence.HIGH, homonym.confidence)
        assertEquals(1, homonym.best!!.entry.id)
        val remake = IdentityScorer.evaluate(facts, listOf(mal(1, "Iron Blood Knight", listOf("Kim Minsu"), 2020), mal(3, "Iron Blood Knight", listOf("Park Seojun"), 2009)))
        assertEquals(IdConfidence.MEDIUM, remake.confidence)
        val surname = IdentityScorer.evaluate(facts.copy(authors = listOf("Kim")), listOf(mal(1, "Iron Blood Knight", listOf("Kim Minsu"), 2020), mal(2, "Iron Blood Knight", listOf("Park Seojun"), 2020)))
        assertEquals(IdConfidence.MEDIUM, surname.confidence)
    }
}
