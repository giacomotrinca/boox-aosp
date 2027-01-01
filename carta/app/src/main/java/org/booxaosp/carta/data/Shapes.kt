package org.booxaosp.carta.data

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * What a line of the hand wanted to be: a straight line, a rectangle, a circle or an ellipse. Asked only when the pen has stopped at the
 * end of it. Points as everywhere, x, y and pressure; [unit] is a 160th of an inch in the same measure.
 */
object Shapes {
    private const val STEP = Stroke.STEP
    private const val TURN = 96
    private const val SIDE = 16

    /** The neat line, or null: then it stays as it is. */
    fun of(points: FloatArray, unit: Float): FloatArray? {
        val n = points.size / STEP
        if (n < 3) return null
        var left = points[0]; var right = left; var top = points[1]; var bottom = top
        for (i in points.indices step STEP) {
            left = minOf(left, points[i]); right = maxOf(right, points[i])
            top = minOf(top, points[i + 1]); bottom = maxOf(bottom, points[i + 1])
        }
        if (hypot(right - left, bottom - top) < 40 * unit) return null // six millimetres: it is writing
        // The same force all along: the ends of a line are lighter, and a figure has none
        val force = (points.indices step STEP).map { points[it + 2] }.sorted()[n / 2]
        return line(points, force, unit) ?: rectangle(points, force) ?: ellipse(points, force)
    }

    private fun line(p: FloatArray, force: Float, unit: Float): FloatArray? {
        val last = p.size - STEP
        var dx = p[last] - p[0]
        var dy = p[last + 1] - p[1]
        val long = hypot(dx, dy)
        if (long < 40 * unit) return null
        var way = 0f
        for (i in 0..last step STEP) {
            if (abs((p[i] - p[0]) * dy - (p[i + 1] - p[1]) * dx) / long > .05f * long + unit) return null
            if (i > 0) way += hypot(p[i] - p[i - STEP], p[i + 1] - p[i - STEP + 1])
        }
        if (way > 1.25f * long) return null // there and back
        if (abs(dy) < .05f * long) dy = 0f else if (abs(dx) < .05f * long) dx = 0f
        // More than two points, so that the lasso and the rubber find it as any other
        return FloatArray(17 * STEP) { val t = it / STEP / 16f; when (it % STEP) { 0 -> p[0] + t * dx; 1 -> p[1] + t * dy; else -> force } }
    }

    /** The box, turned as needed, that the line follows best. A circle stays away from its corners. */
    private fun rectangle(p: FloatArray, force: Float): FloatArray? {
        val n = end(p) ?: return null
        var best = Double.MAX_VALUE
        var turn = 0.0
        var box = DoubleArray(4)
        for (degree in -45 until 45) {
            val t = degree * PI / 180
            val b = box(p, n, t)
            val off = (0 until n).sumOf { i -> sides(p, i, t, b).min() } / n
            if (off < best) { best = off; turn = t; box = b }
        }
        if (abs(turn) < .12) { turn = 0.0; box = box(p, n, turn) } // seven degrees
        val short = minOf(box[2] - box[0], box[3] - box[1])
        if (short < .12 * maxOf(box[2] - box[0], box[3] - box[1]) || best > .04 * short) return null
        for (x in listOf(box[0], box[2])) for (y in listOf(box[1], box[3])) {
            if ((0 until n).minOf { hypot(along(p, it, turn) - x, across(p, it, turn) - y) } > .12 * short) return null
        }
        // Each side goes through the middle of its points, not by the one that is farthest out
        val sum = DoubleArray(4)
        val count = IntArray(4)
        for (i in 0 until n) {
            val d = sides(p, i, turn, box)
            val k = d.indices.minBy { d[it] }
            if (d[k] > .12 * short) return null
            if (d.indices.any { it % 2 != k % 2 && d[it] < .12 * short }) continue // a corner is of two sides
            sum[k] += if (k % 2 == 0) along(p, i, turn) else across(p, i, turn)
            count[k]++
        }
        if (count.any { it == 0 }) return null
        for (k in 0 until 4) box[k] = sum[k] / count[k]
        var w = (box[2] - box[0]) / 2
        var h = (box[3] - box[1]) / 2
        val x = (box[0] + box[2]) / 2
        val y = (box[1] + box[3]) / 2
        if (minOf(w, h) > .88 * maxOf(w, h)) { w = (w + h) / 2; h = w }
        return FloatArray((4 * SIDE + 1) * STEP) {
            val k = it / STEP / SIDE % 4
            val u = 2.0 * (it / STEP % SIDE) / SIDE - 1
            val a = x + w * when (k) { 0 -> u; 1 -> 1.0; 2 -> -u; else -> -1.0 }
            val b = y + h * when (k) { 0 -> -1.0; 1 -> u; 2 -> 1.0; else -> -u }
            when (it % STEP) {
                0 -> (p[0] + a * cos(turn) - b * sin(turn)).toFloat()
                1 -> (p[1] + a * sin(turn) + b * cos(turn)).toFloat()
                else -> force
            }
        }
    }

    private fun along(p: FloatArray, i: Int, t: Double) = (p[i * STEP] - p[0]) * cos(t) + (p[i * STEP + 1] - p[1]) * sin(t)
    private fun across(p: FloatArray, i: Int, t: Double) = (p[i * STEP + 1] - p[1]) * cos(t) - (p[i * STEP] - p[0]) * sin(t)

    /** Left, top, right and bottom, seen with the head turned. */
    private fun box(p: FloatArray, n: Int, t: Double) = doubleArrayOf(
        (0 until n).minOf { along(p, it, t) }, (0 until n).minOf { across(p, it, t) },
        (0 until n).maxOf { along(p, it, t) }, (0 until n).maxOf { across(p, it, t) })

    /** How far a point is from each of the four. */
    private fun sides(p: FloatArray, i: Int, t: Double, b: DoubleArray): DoubleArray {
        val x = along(p, i, t)
        val y = across(p, i, t)
        return doubleArrayOf(x - b[0], y - b[1], b[2] - x, b[3] - y)
    }

    /** From the area that the line goes around: its centre and how it is spread give the axes at once. */
    private fun ellipse(p: FloatArray, force: Float): FloatArray? {
        val n = end(p) ?: return null
        // From the first point: the sums stay small
        var area = 0.0; var mx = 0.0; var my = 0.0; var xx = 0.0; var yy = 0.0; var xy = 0.0
        for (i in 0 until n) {
            val a = i * STEP
            val b = (i + 1) % n * STEP
            val x0 = (p[a] - p[0]).toDouble(); val y0 = (p[a + 1] - p[1]).toDouble()
            val x1 = (p[b] - p[0]).toDouble(); val y1 = (p[b + 1] - p[1]).toDouble()
            val c = x0 * y1 - x1 * y0
            area += c / 2
            mx += (x0 + x1) * c / 6; my += (y0 + y1) * c / 6
            xx += (x0 * x0 + x0 * x1 + x1 * x1) * c / 12; yy += (y0 * y0 + y0 * y1 + y1 * y1) * c / 12
            xy += (x0 * y1 + 2 * x0 * y0 + 2 * x1 * y1 + x1 * y0) * c / 24
        }
        if (abs(area) < 1e-3) return null
        mx /= area; my /= area
        xx = xx / area - mx * mx; yy = yy / area - my * my; xy = xy / area - mx * my
        val mid = (xx + yy) / 2
        val off = hypot((xx - yy) / 2, xy)
        if (mid - off <= 0) return null
        var a = 2 * sqrt(mid + off)
        var b = 2 * sqrt(mid - off)
        var turn = atan2(2 * xy, xx - yy) / 2
        if (b < .12 * a) return null

        // How far the hand went from it: a square stays out for its corners
        var sum = 0.0
        for (i in 0 until n) {
            val x = p[i * STEP] - p[0] - mx
            val y = p[i * STEP + 1] - p[1] - my
            val away = abs(hypot((x * cos(turn) + y * sin(turn)) / a, (y * cos(turn) - x * sin(turn)) / b) - 1)
            if (away > .25) return null
            sum += away
        }
        if (sum / n > .08) return null

        if (b > .85 * a) {
            a = sqrt(a * b); b = a; turn = 0.0
        } else {
            val right = Math.round(turn / (PI / 2)) * (PI / 2)
            if (abs(turn - right) < .12) turn = right // seven degrees
        }
        return FloatArray((TURN + 1) * STEP) {
            val t = it / STEP % TURN * 2 * PI / TURN
            when (it % STEP) {
                0 -> (p[0] + mx + a * cos(t) * cos(turn) - b * sin(t) * sin(turn)).toFloat()
                1 -> (p[1] + my + a * cos(t) * sin(turn) + b * sin(t) * cos(turn)).toFloat()
                else -> force
            }
        }
    }

    /** How many points make one turn: a hand goes past the beginning, or stops a little before. Null if it does not come back. */
    private fun end(p: FloatArray): Int? {
        val n = p.size / STEP
        var way = 0f
        val at = FloatArray(n) { if (it > 0) way += hypot(p[it * STEP] - p[it * STEP - STEP], p[it * STEP + 1] - p[it * STEP - STEP + 1]); way }
        var best = -1
        var near = Float.MAX_VALUE
        for (i in 0 until n) if (at[i] > .6f * way) {
            val d = hypot(p[i * STEP] - p[0], p[i * STEP + 1] - p[1])
            if (d < near) { near = d; best = i }
        }
        return if (best >= 8 && near < .15f * way) best + 1 else null
    }
}
