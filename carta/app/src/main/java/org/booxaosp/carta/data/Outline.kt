package org.booxaosp.carta.data

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * A line of the pen as a shape to fill, for files that know only lines of one width: a slab for each piece, and a disc
 * where the line begins, bends or ends. All go around in the same direction, so that where they overlap they add up.
 */
object Outline {
    /** Closed shapes, each as x and y. */
    fun of(stroke: Stroke): List<FloatArray> {
        val p = thin(stroke.points)
        val n = p.size / Stroke.STEP
        fun half(i: Int) = Stroke.thickness(stroke.width, p[i * Stroke.STEP + 2]) / 2
        fun x(i: Int) = p[i * Stroke.STEP]
        fun y(i: Int) = p[i * Stroke.STEP + 1]
        val out = ArrayList<FloatArray>()
        for (i in 0 until n) {
            if (i == 0 || i == n - 1 || bends(p, i)) out += disc(x(i), y(i), half(i))
            if (i == n - 1) break
            val dx = x(i + 1) - x(i)
            val dy = y(i + 1) - y(i)
            val l = hypot(dx, dy)
            if (l == 0f) continue
            val a = half(i) / l
            val b = half(i + 1) / l
            out += floatArrayOf(x(i) - dy * a, y(i) + dx * a, x(i) + dy * a, y(i) - dx * a, x(i + 1) + dy * b, y(i + 1) - dx * b, x(i + 1) - dy * b, y(i + 1) + dx * b)
        }
        return out
    }

    /** Whether the line turns enough here to leave a gap between two slabs: more than about 4 degrees, or the pen has stopped. */
    private fun bends(p: FloatArray, i: Int): Boolean {
        val s = Stroke.STEP
        val ax = p[i * s] - p[i * s - s]
        val ay = p[i * s + 1] - p[i * s - s + 1]
        val bx = p[i * s + s] - p[i * s]
        val by = p[i * s + s + 1] - p[i * s + 1]
        return ax * bx + ay * by <= .9976f * hypot(ax, ay) * hypot(bx, by)
    }

    private fun disc(x: Float, y: Float, r: Float) = FloatArray(2 * SIDES) {
        val a = 2 * PI * (it / 2) / SIDES
        if (it % 2 == 0) x + r * cos(a).toFloat() else y + r * sin(a).toFloat()
    }

    /** Leaves out the points that say nothing new: the pen gives hundreds of them in a second. */
    fun thin(p: FloatArray): FloatArray {
        val s = Stroke.STEP
        val n = p.size / s
        if (n < 3) return p
        val keep = BooleanArray(n).also { it[0] = true; it[n - 1] = true }
        val todo = ArrayDeque(listOf(0 to n - 1))
        while (todo.isNotEmpty()) {
            val (a, b) = todo.removeLast()
            var worst = 1f
            var at = -1
            for (i in a + 1 until b) {
                val away = Stroke.distance(p[i * s], p[i * s + 1], p[a * s], p[a * s + 1], p[b * s], p[b * s + 1]) / NEAR
                val pressure = abs(p[i * s + 2] - p[a * s + 2] - (p[b * s + 2] - p[a * s + 2]) * (i - a) / (b - a)) / FIRM
                if (maxOf(away, pressure) > worst) {
                    worst = maxOf(away, pressure)
                    at = i
                }
            }
            if (at < 0) continue
            keep[at] = true
            todo += a to at
            todo += at to b
        }
        return FloatArray(keep.count { it } * s).also { out ->
            var k = 0
            for (i in 0 until n) if (keep[i]) for (j in 0 until s) out[k++] = p[i * s + j]
        }
    }

    private const val SIDES = 12

    /** In points: a twentieth of the finest pen. */
    private const val NEAR = .04f
    private const val FIRM = .08f
}
