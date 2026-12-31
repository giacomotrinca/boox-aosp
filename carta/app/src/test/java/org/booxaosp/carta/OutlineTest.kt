package org.booxaosp.carta

import org.booxaosp.carta.data.Outline
import org.booxaosp.carta.data.Stroke
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class OutlineTest {
    /** Twice the area, positive one way around and negative the other. */
    private fun turn(s: FloatArray) = s.indices.step(2).sumOf { i ->
        val j = (i + 2) % s.size
        (s[i] * s[j + 1] - s[j] * s[i + 1]).toDouble()
    }

    private fun covers(shapes: List<FloatArray>, x: Float, y: Float) = shapes.any { Stroke.contains(it, x, y) }

    private val wave = Stroke(2f, FloatArray(600) { val t = it / 3; when (it % 3) { 0 -> t * .5f; 1 -> 20 * sin(t / 10f); else -> .5f + .4f * sin(t / 25f) } })

    @Test fun `all shapes go around the same way, so that nothing is left empty`() {
        val back = Stroke(1f, floatArrayOf(0f, 0f, 1f, 10f, 0f, .2f, 0f, .1f, 1f, 10f, 5f, .5f, 10f, 5f, .5f))
        for (s in listOf(wave, back)) assertEquals(1, Outline.of(s).map { turn(it) > 0 }.toSet().size)
    }

    @Test fun `the whole line is covered, and no more than its width`() {
        val shapes = Outline.of(wave)
        for (i in wave.points.indices step 3) assertTrue("point ${i / 3}", covers(shapes, wave.points[i] + .01f, wave.points[i + 1] + .01f))
        assertTrue(!covers(shapes, wave.points[150], wave.points[151] + 3f))
    }

    @Test fun `a dot is a disc`() = assertTrue(covers(Outline.of(Stroke(2f, floatArrayOf(5f, 5f, 1f))), 5.5f, 5f))

    @Test fun `a corner where the pen stops and presses has no notch`() {
        val shapes = Outline.of(Stroke(2f, floatArrayOf(0f, 0f, .5f, 10f, 0f, .5f, 10f, 0f, .9f, 10f, 10f, .9f)))
        assertTrue(covers(shapes, 10.25f, -.25f))
    }

    @Test fun `points on the way are left out, corners and pressure stay`() {
        val straight = FloatArray(300) { when (it % 3) { 0 -> it / 3f; 1 -> 0f; else -> .5f } }
        assertArrayEquals(floatArrayOf(0f, 0f, .5f, 99f, 0f, .5f), Outline.thin(straight), 0f)
        // The point out of the line, and its two neighbours
        assertEquals(5 * 3, Outline.thin(straight.copyOf().also { it[151] = 4f }).size)
        val slow = FloatArray(6000) { val t = it / 3; when (it % 3) { 0 -> t * .05f; 1 -> 20 * sin(t / 100f); else -> .5f } }
        assertTrue(Outline.thin(slow).size < slow.size / 10)
    }
}
