package org.booxaosp.carta

import org.booxaosp.carta.page.Grays
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GraysTest {
    private fun flat(gray: Int, contrast: Int = 0): List<Int> {
        val w = 160
        val pixels = IntArray(w) { gray * 0x010101 }
        var error = IntArray(w + 2)
        var below = IntArray(w + 2)
        val out = ByteArray(w * w)
        for (y in 0 until w) {
            Grays.line(pixels, 0, w, Grays.curve(contrast), error, below, out, y * w)
            error = below.also { below = error }
            below.fill(0)
        }
        return out.map { 255 - (it.toInt() and 255) }
    }

    /** What the driver does to a pixel: the four high bits are kept, and what is cut is spread only from 8 up. */
    @Test fun `only whole levels are sent`() {
        for (g in 0..255) for (v in flat(g)) assertTrue("$g gives $v", v == 0 || v == 255 || v and 15 == 4)
    }

    @Test fun `a gray keeps its lightness`() {
        for (g in 12..243) assertEquals(g.toDouble(), flat(g).map { if (it == 255) 255 else it / 16 * 17 }.average(), 1.2)
    }

    @Test fun `paper and black stay clean`() {
        assertTrue(flat(255).all { it == 255 } && flat(251).all { it == 255 } && flat(0).all { it == 0 })
    }

    @Test fun `contrast whitens a gray paper and blackens the text`() {
        assertTrue(flat(225, 3).all { it == 255 } && flat(50, 3).all { it == 0 })
    }
}
