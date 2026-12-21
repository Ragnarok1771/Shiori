package com.mangamanhwa.app.data

import com.mangamanhwa.app.data.mal.AltTitleParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M4.4 §13 (prueba 31 de §14): una lista delimitada de nombres que termina en punto ya no se descarta entera; las frases
 * de la sinopsis siguen fuera. Obra, nombres y sinopsis inventados.
 */
class AltTitleParserM44Test {
    private fun p(text: String) = AltTitleParser.fromDescription(text)

    @Test fun aLongDelimitedListEndingInAPeriodUnderTheLabel() = assertEquals(
        listOf("Moonlit Smith of the Northern Mountains", "달빛 대장장이", "Tsukiakari no Kajiya", "Herrero de la Luna"),
        p("Sinopsis.\n\nOtros nombres:\nMoonlit Smith of the Northern Mountains; 달빛 대장장이; Tsukiakari no Kajiya; Herrero de la Luna.\n\nUn herrero que forja de noche."),
    )

    @Test fun aDelimitedLineEndingInAPeriodAfterTheFirstName() = assertEquals(
        listOf("Moonlit Smith", "달빛 대장장이", "Tsukiakari no Kajiya"),
        p("Alt names: Moonlit Smith\n달빛 대장장이 · Tsukiakari no Kajiya.\n\nSinopsis: un herrero."),
    )

    @Test fun aJapaneseFullStopAlsoClosesTheList() = assertEquals(
        listOf("Moonlit Smith", "月明かりの鍛冶屋", "달빛 대장장이"),
        p("Alt names: Moonlit Smith\n月明かりの鍛冶屋 / 달빛 대장장이。"),
    )

    // ---- Negativas: la protección contra la sinopsis sigue ----

    @Test fun aSentenceWithSemicolonsIsStillNotNames() {
        assertEquals(listOf("Moonlit Smith"), p("Alt names: Moonlit Smith\nUn herrero forja espadas; cada noche las vende a la reina."))
        assertEquals(listOf("Moonlit Smith"), p("Alt names: Moonlit Smith\nForja espadas · después las vende. Luego viaja a la capital."))
    }

    @Test fun aSynopsisParagraphAfterTheLabelIsStillNotNames() {
        assertTrue(p("Otros nombres:\nEl herrero forja espadas de noche y las vende a la reina del norte, que paga con oro.").isEmpty())
        assertEquals(listOf("Moonlit Smith"), p("Alt names: Moonlit Smith\nSinopsis\nUn herrero · una reina."))
        assertEquals(listOf("Moonlit Smith"), p("Alt names: Moonlit Smith\nEtc...; y más."))
    }
}
