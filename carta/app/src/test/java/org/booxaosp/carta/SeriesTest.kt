package org.booxaosp.carta

import org.booxaosp.carta.data.Item
import org.booxaosp.carta.data.NATURAL
import org.booxaosp.carta.data.Series
import org.booxaosp.carta.data.Single
import org.booxaosp.carta.data.finished
import org.booxaosp.carta.data.pieces
import org.booxaosp.carta.doc.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SeriesTest {
    private val loose = setOf(File("/s/Books"), File("/s/Books/Telegram"))
    private val titan = "/s/Documents/downloads/Mangaworld (IT)/Shingeki no Kyojin"

    private fun item(path: String, opened: Long = 0, page: Int = 0, count: Int = 0, kind: Kind = Kind.COMIC) =
        File(path).let { Item(it, kind, it.nameWithoutExtension, opened, page, count, null) }

    private fun series(vararg chapters: Item) = pieces(chapters.toList(), loose).single() as Series

    @Test fun `chapters of a folder become one series with its name`() {
        val s = series(item("$titan/Capitolo 10.cbz"), item("$titan/Capitolo 02.cbz"), item("$titan/Capitolo 09.5.cbz"), item("$titan/Capitolo 09.cbz"))
        assertEquals("Shingeki no Kyojin", s.title)
        assertEquals(listOf("Capitolo 02", "Capitolo 09", "Capitolo 09.5", "Capitolo 10"), s.chapters.map { it.title })
    }

    @Test fun `two titles are two series, the last used first`() {
        val all = pieces(listOf(item("$titan/Capitolo 1.cbz", 5), item("$titan/Capitolo 2.cbz", 1), item("/s/Documents/downloads/Mangaworld (IT)/Solo Leveling/Capitolo 1.cbz", 3), item("/s/Books/a.pdf", 4, kind = Kind.PDF)), loose)
        assertEquals(listOf("Shingeki no Kyojin", "a", "Solo Leveling"), all.map { it.title })
    }

    @Test fun `comics in a common folder stay by themselves`() =
        assertTrue(pieces(listOf(item("/s/Books/a.cbz"), item("/s/Books/b.cbz"), item("/s/Books/Telegram/c.cbz"), item("/s/Books/Telegram/d.cbz")), loose).all { it is Single })

    @Test fun `a comic alone is a series only if Manga has put it there`() {
        assertTrue(pieces(listOf(item("/s/Books/Maus/Maus.cbz")), loose).single() is Single)
        assertEquals("Shingeki no Kyojin", series(item("$titan/Capitolo 1.cbz")).title)
        assertEquals("Berserk", series(item("/s/Documents/local/Berserk/1.cbz")).title)
    }

    @Test fun `a book among the chapters is not one of them`() {
        val all = pieces(listOf(item("/s/Books/X/1.cbz"), item("/s/Books/X/2.cbz"), item("/s/Books/X/guide.pdf", kind = Kind.PDF)), loose)
        assertEquals(2, all.filterIsInstance<Series>().single().chapters.size)
        assertEquals("guide", all.filterIsInstance<Single>().single().title)
    }

    @Test fun `one goes on from the chapter opened last`() {
        fun at(vararg chapters: Item) = series(*chapters).at
        val new = item("$titan/3.cbz", 99)
        assertNull(at(item("$titan/1.cbz"), item("$titan/2.cbz")))
        assertEquals("half read", 1, at(item("$titan/1.cbz", 1, 9, 10), item("$titan/2.cbz", 2, 4, 10), new))
        assertEquals("finished: the next", 2, at(item("$titan/1.cbz", 1, 9, 10), item("$titan/2.cbz", 2, 9, 10), new))
        assertEquals("finished, and none after", 1, at(item("$titan/1.cbz", 1, 9, 10), item("$titan/2.cbz", 2, 9, 10)))
    }

    @Test fun `a last page that goes down is finished at its bottom`() {
        val last = item("$titan/1.cbz", 1, 9, 10)
        assertTrue(last.finished && last.copy(rest = 0f).finished)
        assertFalse(last.copy(rest = .4f).finished)
    }

    @Test fun `after a chapter comes the next one, and before it the one before`() {
        val s = series(item("$titan/9.cbz"), item("$titan/10.cbz"), item("$titan/9.5.cbz"))
        assertEquals("9.5", s.beside("$titan/9.cbz", true)?.title)
        assertEquals("9.5", s.beside("$titan/10.cbz", false)?.title)
        assertNull(s.beside("$titan/10.cbz", true))
        assertNull(s.beside("$titan/9.cbz", false))
        assertNull(s.beside("/s/Books/a.cbz", true))
    }

    @Test fun `who translated a chapter does not change the order`() {
        val names = listOf("Alpha_Capitolo 1", "Beta_Capitolo 2_ffffff", "Alpha_Capitolo 2.5_000000", "Capitolo 3_ La fine", "Capitolo 10")
        assertEquals(names, series(*names.reversed().map { item("$titan/$it.cbz") }.toTypedArray()).chapters.map { it.file.nameWithoutExtension })
    }

    @Test fun `a series is found by its name and by its chapters`() {
        val s = series(item("/s/Books/Fumetti/Maus.cbz"), item("/s/Books/Fumetti/Watchmen.cbz"))
        assertTrue(s.has("fumetti") && s.has("maus"))
        assertFalse(s.has("Berserk"))
    }

    @Test fun `numbers are ordered by value`() {
        val order = listOf("Capitolo 00", "Capitolo 9", "Capitolo 09.5", "Capitolo 99", "Capitolo 139", "Capitolo 139 - Fine", "Capitolo 139.1", "Capitolo 139.5", "Capitolo 180 - Side Story 01", "Vol. 2 Cap. 1")
        assertEquals(order, order.shuffled(java.util.Random(7)).sortedWith(NATURAL))
        assertEquals(listOf("a 9", "A 10"), listOf("A 10", "a 9").sortedWith(NATURAL))
    }
}
