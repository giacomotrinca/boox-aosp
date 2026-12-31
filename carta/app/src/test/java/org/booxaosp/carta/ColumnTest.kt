package org.booxaosp.carta

import org.booxaosp.carta.page.Column
import org.booxaosp.carta.page.Spot
import org.booxaosp.carta.page.Way
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ColumnTest {
    private val tall = listOf(1000f, 2500f, 1000f)
    private val column = Column(1000f, 3) { tall[it] }

    @Test fun `one goes down a screen at a time and then to the next page`() =
        assertEquals(listOf(Spot(0, 0f), Spot(1, 0f), Spot(1, 900f), Spot(1, 1500f), Spot(2, 0f)), generateSequence(Spot(0, 0f)) { column.step(it, true) }.toList())

    @Test fun `going back one finds the bottom of the page before`() =
        assertEquals(listOf(Spot(2, 0f), Spot(1, 1500f), Spot(1, 600f), Spot(1, 0f), Spot(0, 0f)), generateSequence(Spot(2, 0f)) { column.step(it, false) }.toList())

    @Test fun `nothing before the first and after the last`() {
        assertNull(column.step(Spot(0, 0f), false))
        assertNull(column.step(Spot(2, 0f), true))
    }

    @Test fun `the place is found again, also on another screen`() {
        assertEquals(0f, column.rest(Spot(1, 1500f)))
        assertEquals(900f, column.top(1, column.rest(Spot(1, 900f))), .5f)
        val wide = Column(500f, 3) { tall[it] * 2 }
        assertEquals("the same line is at the bottom", 1900f * 2 - 500, wide.top(1, column.rest(Spot(1, 900f))), 1f)
    }

    @Test fun `where no step is left the page is read`() {
        val c = Column(1556f, 1) { 2964f }
        val end = generateSequence(Spot(0, 0f)) { c.step(it, true) }.last()
        assertEquals(0f, c.rest(end))
        assertTrue(c.rest(Spot(0, 0f)) > 0)
    }

    @Test fun `only long pages are strips`() {
        assertTrue(Column.isStrip(720f, 4500f, 1556, 2200))
        assertFalse(Column.isStrip(720f, 1050f, 1556, 2200))
        assertFalse(Column.isStrip(860f, 1300f, 1556, 2200))
    }

    @Test fun `strips go down by themselves, pages do not`() {
        assertEquals(Way.DOWN, Way.guess(listOf(1.46f, 6.5f, 6.4f, 7.3f, 7.4f)))
        assertEquals(Way.RIGHT, Way.guess(listOf(1.02f, 1.5f, 1.53f, 1.5f, 3f)))
        assertEquals(Way.RIGHT, Way.guess(emptyList()))
    }

    private fun assertEquals(a: Float, b: Float) = assertEquals(a, b, 0f)
}
