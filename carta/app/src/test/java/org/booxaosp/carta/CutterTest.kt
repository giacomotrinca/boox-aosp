package org.booxaosp.carta

import org.booxaosp.carta.doc.Cutter
import org.booxaosp.carta.doc.Lane
import org.booxaosp.carta.doc.Pos
import org.booxaosp.carta.doc.Rows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CutterTest {
    /** An image 100 wide, of bands: height to art (true) or blank. */
    private fun image(vararg bands: Pair<Int, Boolean>): Rows {
        val rows = bands.flatMap { (h, art) -> List(h) { art } }
        return Cutter.read(100, rows.size, 50) { y, g -> for (i in g.indices) g[i] = if (rows[y] && i % 2 == 0) 0 else 250 }
    }

    private fun lanes(images: List<Rows>, high: Int) = Cutter(images, 100, high).pages(1).flatMap { it.second }

    private fun art(images: List<Rows>, lanes: List<Lane>) = lanes.sumOf { c ->
        c.slices.sumOf { s -> images[s.page].bands.filter { !it.blank }.sumOf { maxOf(0, minOf(it.bottom, s.bottom) - maxOf(it.top, s.top)) } }
    }

    @Test fun `panels stay whole and the blank shrinks`() {
        val i = listOf(image(300 to false, 80 to true, 200 to false, 90 to true, 40 to false, 120 to true))
        assertEquals(listOf(80 + 7 + 90, 120), lanes(i, 200).map { it.high })
        assertEquals(290, art(i, lanes(i, 200)))
    }

    @Test fun `a panel across two images is one`() {
        val i = listOf(image(100 to true, 20 to false, 60 to true), image(90 to true, 20 to false, 50 to true))
        assertEquals(listOf(100, 150, 50), lanes(i, 200).map { it.high })
        assertEquals(300, art(i, lanes(i, 200)))
    }

    @Test fun `a panel too high is split and nothing is lost`() {
        val i = listOf(image(950 to true), image(400 to true, 30 to false, 10 to true))
        assertTrue(lanes(i, 200).all { it.high <= 200 })
        assertEquals(1360, art(i, lanes(i, 200)))
    }

    @Test fun `columns fill the pages, and each page knows where it begins`() {
        val i = listOf(image(150 to true, 20 to false, 150 to true), image(20 to false, 150 to true))
        val pages = Cutter(i, 100, 200).pages(2)
        assertEquals(listOf(2, 1), pages.map { it.second.size })
        assertEquals(Pos(0, 0), pages[0].first)
        assertEquals("after the blank", Pos(1, 20), pages[1].first)
    }

    @Test fun `a row is looked at from edge to edge`() {
        for (width in listOf(1, 100, 360, 400, 800)) Cutter.across(width, 130).let {
            assertEquals(0, it.first())
            assertEquals(width - 1, it.last())
            assertTrue(it.toList().zipWithNext().all { (a, b) -> b - a in 1..width / 130 + 1 })
        }
    }

    @Test fun `only blank, or nothing, is one empty page`() {
        assertEquals(listOf(0), Cutter(listOf(image(500 to false)), 100, 200).pages(2).map { it.second.size })
        assertEquals(1, Cutter(emptyList(), 100, 200).pages(2).size)
    }
}
