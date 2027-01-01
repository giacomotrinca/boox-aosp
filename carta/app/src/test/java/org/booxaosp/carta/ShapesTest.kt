package org.booxaosp.carta

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random
import org.booxaosp.carta.data.Shapes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShapesTest {
    /** As a hand does it: it trembles, waves a little and presses less at the ends. */
    private fun hand(n: Int, seed: Int, at: (Float) -> Pair<Float, Float>): FloatArray {
        val r = Random(seed)
        val wave = r.nextFloat() * 6
        return FloatArray(n * 3) { i ->
            val t = i / 3 / (n - 1f)
            val (x, y) = at(t)
            when (i % 3) { 0 -> x + 4 * sin(5 * t + wave) + r.nextFloat(); 1 -> y + 4 * cos(4 * t + wave) + r.nextFloat(); else -> if (t < .1f || t > .9f) .2f else .5f }
        }
    }

    private fun round(a: Float, b: Float, turn: Float, turns: Float = 1f) = { t: Float ->
        val w = t * turns * 2 * PI.toFloat() + 1
        Pair(800 + a * cos(w) * cos(turn) - b * sin(w) * sin(turn), 900 + a * cos(w) * sin(turn) + b * sin(w) * cos(turn))
    }

    private fun size(p: FloatArray, c: Int) = (c until p.size step 3).let { i -> i.maxOf { p[it] } - i.minOf { p[it] } }

    @Test fun `a straight line, level when it almost is`() {
        for (s in 0..20) {
            val p = Shapes.of(hand(120, s) { Pair(100 + 900 * it, 300 + 15 * it) }, 1.3f)!!
            assertEquals(p[1], p[p.size - 2], 0f)
            assertEquals(900f, size(p, 0), 12f)
            val q = Shapes.of(hand(120, s) { Pair(100 + 600 * it, 300 + 500 * it) }, 1.3f)!!
            for (i in q.indices step 3) assertEquals(0f, ((q[i] - q[0]) * (q[q.size - 2] - q[1]) - (q[i + 1] - q[1]) * (q[q.size - 3] - q[0])) / 781, .1f)
            assertEquals(.5f, q[2], 0f)
        }
    }

    @Test fun `a circle, also past its beginning or not closed`() {
        for (s in 0..20) for (turns in listOf(.95f, 1f, 1.12f)) {
            val p = Shapes.of(hand(200, s, round(200f, 190f, 0f, turns)), 1.3f)
            assertNotNull("$s $turns", p)
            assertEquals(size(p!!, 0), size(p, 1), .5f)
            assertEquals(390f, size(p, 0), 20f)
            assertEquals(0f, hypot(p[0] - p[p.size - 3], p[1] - p[p.size - 2]), 0f)
        }
    }

    @Test fun `an ellipse, straight when it almost is`() {
        for (s in 0..20) {
            val p = Shapes.of(hand(200, s, round(300f, 150f, .05f)), 1.3f)!!
            assertEquals(600f, size(p, 0), 25f)
            assertEquals(300f, size(p, 1), 25f)
            val q = Shapes.of(hand(200, s, round(300f, 120f, .7f)), 1.3f)!!
            assertTrue(size(q, 0) in 440f..530f && size(q, 1) in 400f..480f)
        }
    }

    private fun corners(vararg c: Pair<Float, Float>) = { t: Float ->
        val k = (t * (c.size - 1)).toInt().coerceAtMost(c.size - 2)
        val u = t * (c.size - 1) - k
        Pair(c[k].first + u * (c[k + 1].first - c[k].first), c[k].second + u * (c[k + 1].second - c[k].second))
    }

    private fun box(w: Float, h: Float, turn: Float) = corners(*listOf(-w to -h, w to -h, w to h, -w to h, -w to -h)
        .map { (x, y) -> Pair(700 + x * cos(turn) - y * sin(turn), 700 + x * sin(turn) + y * cos(turn)) }.toTypedArray())

    @Test fun `a square and a rectangle, also turned`() {
        for (s in 0..20) {
            val p = Shapes.of(hand(200, s, box(200f, 190f, .05f)), 1.3f)!!
            assertEquals("square $s", size(p, 0), size(p, 1), .5f)
            assertEquals(390f, size(p, 0), 20f)
            assertEquals(65 * 3, p.size)
            val q = Shapes.of(hand(200, s, box(300f, 120f, 0f)), 1.3f)!!
            assertEquals(600f, size(q, 0), 20f)
            assertEquals(240f, size(q, 1), 20f)
            val r = Shapes.of(hand(200, s, box(300f, 150f, .6f)), 1.3f)
            assertNotNull("turned $s", r)
            assertEquals(65 * 3, r!!.size)
            assertEquals(2 * (300 * cos(.6f) + 150 * sin(.6f)), size(r, 0), 30f)
        }
        // Not taken for one another
        for (s in 0..20) for (k in listOf(1f, .8f, .5f)) assertEquals("round $s $k", 97 * 3, Shapes.of(hand(200, s, round(200f, 200 * k, .3f)), 1.3f)!!.size)
    }

    @Test fun `all the rest stays as the hand made it`() {
        for (s in 0..20) {
            assertNull("triangle", Shapes.of(hand(200, s, corners(0f to 0f, 400f to 0f, 200f to 350f, 0f to 0f)), 1.3f))
            assertNull("half a circle", Shapes.of(hand(200, s, round(200f, 200f, 0f, .5f)), 1.3f))
            assertNull("wave", Shapes.of(hand(200, s) { Pair(900 * it, 120 * sin(12 * it)) }, 1.3f))
            assertNull("eight", Shapes.of(hand(200, s) { Pair(200 * sin(4 * PI.toFloat() * it), 300 * sin(2 * PI.toFloat() * it)) }, 1.3f))
            assertNull("there and back", Shapes.of(hand(200, s, corners(0f to 0f, 600f to 0f, 300f to 0f)), 1.3f))
        }
        assertNull("a letter", Shapes.of(hand(60, 1) { Pair(15 * cos(6.3f * it), 15 * sin(6.3f * it)) }, 1.3f))
        assertNull("a dot", Shapes.of(floatArrayOf(5f, 5f, .5f), 1.3f))
    }
}
