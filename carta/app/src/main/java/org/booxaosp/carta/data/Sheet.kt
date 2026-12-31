package org.booxaosp.carta.data

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.hypot

/** A line of the pen. Points are x, y and pressure (0 to 1), in the units of the page. */
class Stroke(val width: Float, val points: FloatArray) {
    val bounds: RectF = RectF().apply {
        if (points.size >= STEP) set(points[0], points[1], points[0], points[1])
        for (i in points.indices step STEP) union(points[i], points[i + 1])
        inset(-width, -width)
    }

    fun moved(dx: Float, dy: Float) =
        Stroke(width, FloatArray(points.size) { points[it] + when (it % STEP) { 0 -> dx; 1 -> dy; else -> 0f } })

    /** Whether the line passes within a distance from a segment. */
    fun touches(x0: Float, y0: Float, x1: Float, y1: Float, reach: Float): Boolean {
        val r = reach + width / 2
        if (maxOf(x0, x1) + r < bounds.left || minOf(x0, x1) - r > bounds.right || maxOf(y0, y1) + r < bounds.top || minOf(y0, y1) - r > bounds.bottom) return false
        if (points.size == STEP) return distance(points[0], points[1], x0, y0, x1, y1) <= r
        for (i in 0 until points.size - STEP step STEP) {
            val ax = points[i]
            val ay = points[i + 1]
            val bx = points[i + STEP]
            val by = points[i + STEP + 1]
            if (crosses(ax, ay, bx, by, x0, y0, x1, y1) || distance(x0, y0, ax, ay, bx, by) <= r || distance(x1, y1, ax, ay, bx, by) <= r ||
                distance(ax, ay, x0, y0, x1, y1) <= r) return true
        }
        return false
    }

    /** Whether most of the line is inside a closed shape, given as x and y. */
    fun inside(shape: FloatArray): Boolean {
        var n = 0
        for (i in points.indices step STEP) if (contains(shape, points[i], points[i + 1])) n++
        return n * 2 * STEP > points.size
    }

    fun draw(canvas: Canvas, paint: Paint) {
        if (points.size == STEP) {
            paint.strokeWidth = thickness(width, points[2])
            canvas.drawPoint(points[0], points[1], paint)
        }
        for (i in 0 until points.size - STEP step STEP) {
            paint.strokeWidth = thickness(width, points[i + STEP + 2])
            canvas.drawLine(points[i], points[i + 1], points[i + STEP], points[i + STEP + 1], paint)
        }
    }

    companion object {
        const val STEP = 3

        /** As the system draws it while the pen moves, see PenInk: the line must not change when the pen is lifted. */
        fun thickness(width: Float, pressure: Float) = width * (.5f + .7f * pressure)

        fun distance(x: Float, y: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
            val dx = bx - ax
            val dy = by - ay
            val l = dx * dx + dy * dy
            val t = if (l == 0f) 0f else (((x - ax) * dx + (y - ay) * dy) / l).coerceIn(0f, 1f)
            return hypot(x - ax - t * dx, y - ay - t * dy)
        }

        private fun side(ax: Float, ay: Float, bx: Float, by: Float, x: Float, y: Float) = (bx - ax) * (y - ay) - (by - ay) * (x - ax)

        fun crosses(ax: Float, ay: Float, bx: Float, by: Float, cx: Float, cy: Float, dx: Float, dy: Float): Boolean =
            side(ax, ay, bx, by, cx, cy) * side(ax, ay, bx, by, dx, dy) < 0 && side(cx, cy, dx, dy, ax, ay) * side(cx, cy, dx, dy, bx, by) < 0

        fun contains(shape: FloatArray, x: Float, y: Float): Boolean {
            var odd = false
            var j = shape.size - 2
            for (i in shape.indices step 2) {
                if ((shape[i + 1] > y) != (shape[j + 1] > y) &&
                    x < (shape[j] - shape[i]) * (y - shape[i + 1]) / (shape[j + 1] - shape[i + 1]) + shape[i]) odd = !odd
                j = i
            }
            return odd
        }
    }
}

/** The ways to mark a text. The order is that of the menu; the name is what is saved. */
enum class Style { UNDERLINE, DOUBLE, DASHED, WAVE, GREY }

/** A marked passage. Lines are in page units; start and end are places in the text, for books that are set again. */
class Mark(val style: Style, val start: Int, val end: Int, val text: String, val lines: List<RectF>)

/** All that has been added to a page. The lists are replaced, never changed, so that they can be saved while one writes. */
class Sheet(strokes: List<Stroke> = emptyList(), marks: List<Mark> = emptyList()) {
    @Volatile var strokes = strokes
    @Volatile var marks = marks

    val isEmpty get() = strokes.isEmpty() && marks.isEmpty()

    fun toJson(): String = JSONObject().apply {
        put("strokes", JSONArray().apply {
            strokes.forEach { s ->
                put(JSONObject().put("w", round(s.width)).put("p", JSONArray().apply { s.points.forEach { put(round(it)) } }))
            }
        })
        put("marks", JSONArray().apply {
            marks.forEach { m ->
                put(JSONObject().put("style", m.style.name.lowercase()).put("from", m.start).put("to", m.end).put("text", m.text)
                    .put("lines", JSONArray().apply { m.lines.forEach { r -> put(JSONArray(listOf(r.left, r.top, r.right, r.bottom).map(::round))) } }))
            }
        })
    }.toString()

    companion object {
        private fun round(v: Float) = Math.round(v * 100.0) / 100.0

        private fun <T> JSONArray?.map(f: (JSONArray, Int) -> T): MutableList<T> =
            if (this == null) ArrayList() else (0 until length()).mapTo(ArrayList()) { f(this, it) }

        fun of(json: String): Sheet {
            val o = JSONObject(json)
            return Sheet(
                o.optJSONArray("strokes").map { a, i ->
                    val s = a.getJSONObject(i)
                    val p = s.getJSONArray("p")
                    Stroke(s.getDouble("w").toFloat(), FloatArray(p.length() / Stroke.STEP * Stroke.STEP) { p.getDouble(it).toFloat() })
                }.filterTo(ArrayList()) { it.points.isNotEmpty() },
                o.optJSONArray("marks").map { a, i ->
                    val m = a.getJSONObject(i)
                    Mark(
                        Style.entries.firstOrNull { it.name.equals(m.optString("style"), true) } ?: Style.UNDERLINE,
                        m.optInt("from"), m.optInt("to"), m.optString("text"),
                        m.optJSONArray("lines").map { l, j ->
                            val r = l.getJSONArray(j)
                            RectF(r.getDouble(0).toFloat(), r.getDouble(1).toFloat(), r.getDouble(2).toFloat(), r.getDouble(3).toFloat())
                        },
                    )
                },
            )
        }
    }
}
