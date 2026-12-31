package org.booxaosp.carta

import org.booxaosp.carta.doc.PdfDoc
import org.junit.Assert.assertEquals
import org.junit.Test

class WordsTest {
    private val text = "la penna passa sull'acqua, e segna.\r\nLa riga"

    private fun whole(from: Int, to: Int) = PdfDoc.words(text, from, to).let { (a, b) -> text.substring(a, b) }

    @Test fun cutWordsAreTakenWhole() = assertEquals("penna passa", whole(5, 11))

    @Test fun wholeWordsStay() = assertEquals("penna", whole(3, 8))

    @Test fun apostropheIsPartOfTheWord() = assertEquals("sull'acqua", whole(16, 18))

    @Test fun nothingBeyondTheLine() = assertEquals("segna", whole(29, 31))

    @Test fun edgesOfThePage() = assertEquals(text, whole(1, text.length - 1))

    @Test fun outOfTheTextStaysAsItIs() = assertEquals(3 to 900, PdfDoc.words(text, 3, 900))
}
