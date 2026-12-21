package com.mangamanhwa.app.data

import com.mangamanhwa.app.data.mal.AltTitleParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M4.3 §3: listas largas de nombres alternativos. Hasta la v1.0.194 una lista con más de 18 palabras tras la etiqueta
 * se tomaba por una frase de la sinopsis y se descartaba entera (0 nombres). La obra, los nombres y la sinopsis son
 * inventados; la estructura reproduce la de una descripción real (sinopsis larga, «Alt name(s):», «·» y « / »,
 * español, inglés, coreano y japonés, variantes repetidas).
 */
class AltTitleParserM43Test {
    private fun p(text: String) = AltTitleParser.fromDescription(text)

    private val synopsis =
        "Fui el caballero más joven de la orden, ¿por qué nadie recuerda mi nombre? En la Era de la Ceniza, Aren venció al " +
            "Rey Sin Rostro, el origen de la plaga.\n" +
            "Mil años después renació como Theo con todos sus recuerdos intactos.\n" +
            "Sus compañeros, la arquera Mira, el herrero Doran y el sabio Velis, fueron proclamados héroes.\n" +
            "Pero el «Libro de las Gestas», que registra los logros de cada héroe, no tenía ninguna página sobre Aren.\n" +
            "Molesto, Theo se inscribe en la Academia Solenne.\n" +
            "\"Bien.\n" +
            "Supongo que tendré que ser el mejor alumno para averiguar por qué me borraron\".\n"

    private val altLine =
        "Alt name(s): 별빛 기사단의 막내 · The Youngest of the Starlight Knights · Youngest of the Starlight Knights · " +
            "星明かりの騎士団の末っ子 · El Menor De Los Caballeros De La Luz Estelar · 별빛 기사단의 막내 / The Youngest of the " +
            "Starlight Knights · El menor de los caballeros de la luz estelar · Starlight Knights' Youngest"

    /** La regresión que impedía vincular: con la v1.0.194 este texto daba 0 nombres. */
    @Test fun longAltNameListAfterLongSynopsis() {
        assertTrue(altLine.split(Regex("\\s+")).size > 18)
        val found = p(synopsis + "\n" + altLine)
        assertEquals(
            listOf(
                "별빛 기사단의 막내", "The Youngest of the Starlight Knights", "Youngest of the Starlight Knights",
                "星明かりの騎士団の末っ子", "El Menor De Los Caballeros De La Luz Estelar", "Starlight Knights' Youngest",
            ),
            found,
        )
        // Nada de la sinopsis ni de los personajes.
        assertTrue(found.toString(), found.none { "Aren" in it || "Theo" in it || "Academia" in it || "Bien" in it })
    }

    @Test fun headerVariants() {
        for (label in listOf(
            "Alt name", "Alt names", "ALT NAME(S)", "Alternative name", "Alternative titles", "Other names", "Associated Names",
            "Also known as", "Nombres alternativos", "Títulos alternativos", "Otros nombres", "Nombre original",
            "Nombres internacionales", "**Alt Names**", "【Other names】",
        )) {
            assertEquals(label, listOf("Moonlit Smith", "달빛 대장장이"), p("Sinopsis breve.\n\n$label: Moonlit Smith · 달빛 대장장이"))
        }
    }

    @Test fun mixedSeparatorsAndHtml() {
        assertEquals(
            listOf("Moonlit Smith", "달빛 대장장이", "月明かりの鍛冶屋", "Herrero de la Luna"),
            p("<p>Sinopsis.</p><p><b>Associated Names</b>: Moonlit Smith | 달빛 대장장이; 月明かりの鍛冶屋 · Herrero de la Luna</p>"),
        )
    }

    @Test fun firstNameInlineAndTheRestBelow() = assertEquals(
        listOf("Moonlit Smith", "달빛 대장장이", "Tsukiakari no Kajiya"),
        p("Sinopsis.\n\nAlt names: Moonlit Smith\n달빛 대장장이\nTsukiakari no Kajiya\n\nUn herrero que forja de noche."),
    )

    @Test fun namesOverSeveralLinesWithoutBullets() = assertEquals(
        listOf("Moonlit Smith", "달빛 대장장이", "Tsukiakari no Kajiya", "Herrero de la Luna"),
        p("Otros nombres:\nMoonlit Smith\n달빛 대장장이 · Tsukiakari no Kajiya\nHerrero de la Luna\n\nSinopsis: un herrero."),
    )

    @Test fun veryLongSingleTitleInsideAList() {
        val long = "I Became the Youngest Knight of the Starlight Order and Now Everyone Wants Me to Teach at the Royal Academy Forever"
        assertTrue(long.split(' ').size > 18)
        assertEquals(listOf(long, "별빛 기사단의 막내"), p("Sinopsis.\n\nAlt names: $long · 별빛 기사단의 막내"))
    }

    @Test fun legitimateSlashesDotsAndDashesStayWhole() {
        assertEquals(listOf("Dr. Moonlit", "Fate/Smith", "닥터 문릿"), p("Sinopsis.\n\nAlt names: Dr. Moonlit · Fate/Smith · 닥터 문릿"))
        assertEquals(listOf("Moonlit Smith - Side Stories"), p("Sinopsis.\n\nOther names: Moonlit Smith - Side Stories"))
    }

    @Test fun mixedScriptsInOneSegmentStayTogether() =
        assertEquals(listOf("달빛 Smith", "Moonlit Smith"), p("Sinopsis.\n\nAlt names: 달빛 Smith · Moonlit Smith"))

    @Test fun longCommaListIsAList() = assertEquals(
        listOf("Moonlit Smith of the Northern Mountains", "달빛 대장장이", "Tsukiakari no Kajiya of the North", "Herrero de la Luna del Norte", "Moon Smith"),
        p("Sinopsis.\n\nNombres alternativos: Moonlit Smith of the Northern Mountains, 달빛 대장장이, Tsukiakari no Kajiya of the North, Herrero de la Luna del Norte, Moon Smith"),
    )

    // ---- Negativas: la sinopsis, los personajes y los campos siguen fuera ----

    @Test fun longSynopsisAfterALabelIsNotNames() {
        assertTrue(p("Otros nombres: el herrero se llama Doran y forja espadas de noche. Después, viaja a la capital, conoce a la reina, y lucha contra el dragón del norte.").isEmpty())
        assertTrue(p("Alt names: The smith wakes up. He forges swords, sells them, and becomes the most famous smith in the whole kingdom.").isEmpty())
    }

    @Test fun charactersGenresAndFieldsAreNotNames() {
        val found = p("Sinopsis.\n\nAlt names: Moonlit Smith · 달빛 대장장이\nAutor: Kim Doran\nGéneros: Acción · Fantasía · Aventura\nOtros nombres de la protagonista: Mira")
        assertEquals(listOf("Moonlit Smith", "달빛 대장장이"), found)
        assertFalse(found.any { it == "Acción" || it == "Mira" })
    }

    @Test fun synopsisLineAfterInlineNameIsNotTaken() = assertEquals(
        listOf("Moonlit Smith"),
        p("Alt names: Moonlit Smith\nUn herrero forja espadas cada noche para la reina."),
    )

    // Revisión independiente: una frase con separadores de lista o un encabezado de sinopsis no son nombres.
    @Test fun sentenceWithListSeparatorsAfterNamesIsNotTaken() {
        assertEquals(listOf("Moonlit Smith"), p("Alt names: Moonlit Smith\nUn herrero forja espadas; cada noche las vende a la reina."))
        assertEquals(listOf("Moonlit Smith"), p("Alt names: Moonlit Smith\nSinopsis\nUn herrero · una reina"))
    }
}
