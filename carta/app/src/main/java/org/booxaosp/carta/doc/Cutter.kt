package org.booxaosp.carta.doc

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Rows of an image: art, or the blank between two panels, of a certain [gray]. */
class Band(val top: Int, val bottom: Int, val blank: Boolean, val gray: Int = 255)

/** What the cutter knows of an image. [busy] tells how much each row changes from left to right. */
class Rows(val width: Int, val height: Int, val busy: ByteArray, val bands: List<Band>)

/** Rows of an image and how high they are on the page. */
class Slice(val page: Int, val top: Int, val bottom: Int, val high: Int)

/** A place in the strip. */
data class Pos(val page: Int, val row: Int)

/** What goes in one column. [paper] is the gray of what comes after, if it was cut in a blank: it goes on to the bottom. */
class Lane(val slices: List<Slice>, val high: Int, val paper: Int? = null)

/**
 * Divides a long strip in columns as high as the page. It cuts in the blank between the panels, and takes out the blank
 * that is too much: on paper it is only paper.
 */
class Cutter(private val images: List<Rows>, private val wide: Int, private val high: Int) {
    private val gap = (wide * MAX_GAP).roundToInt()

    /** Columns side by side, as many as [across], and the place where each page begins. */
    fun pages(across: Int): List<Pair<Pos, List<Lane>>> {
        val out = mutableListOf<Pair<Pos, List<Lane>>>()
        var pos: Pos? = Pos(0, 0)
        while (pos != null) {
            val start = pos
            val lanes = mutableListOf<Lane>()
            while (pos != null && lanes.size < across) {
                val (lane, next) = cut(pos)
                if (lane.high > 0) lanes += lane
                pos = next
            }
            if (lanes.isNotEmpty() || out.isEmpty()) out += start to lanes
        }
        return out
    }

    /** One column, and where the next begins, or null at the end. */
    fun cut(from: Pos): Pair<Lane, Pos?> = fill(from, Pos(images.size, 0))

    private class Run(val slices: List<Slice>, val high: Int, val end: Pos, val whole: Boolean, val gray: Int? = null)

    private fun fill(from: Pos, end: Pos): Pair<Lane, Pos?> {
        val out = mutableListOf<Slice>()
        var y = 0
        var pos = from
        while (true) {
            val blank = blank(pos, end)
            // The paper above the first panel is already there
            val space = if (y == 0) null else blank.slices.maxByOrNull { it.high }
            val spaceHigh = if (space == null) 0 else min(gap, blank.high)
            pos = blank.end
            if (!before(pos, end)) return done(out, y, null, blank.gray)

            val block = block(pos, end)
            val room = high - y - spaceHigh
            fun add(slices: List<Slice>) {
                if (space != null) {
                    out += Slice(space.page, space.top, space.bottom, spaceHigh)
                    y += spaceHigh
                }
                out += slices
                y += slices.sumOf { it.high }
            }
            if (block.whole && block.high <= room) {
                add(block.slices)
                pos = block.end
                continue
            }
            // It does not fit: whole on the next column, if it can be whole somewhere
            if (block.whole && block.high <= high && y >= high * ENOUGH) return done(out, y, pos, blank.gray)
            if (y > 0 && room < high * TOO_LITTLE) return done(out, y, pos, blank.gray)
            val (part, next) = split(block, room)
            add(part)
            return done(out, y, next)
        }
    }

    private fun done(slices: List<Slice>, y: Int, next: Pos?, paper: Int? = null) =
        Lane(slices, y, paper) to next

    private fun before(a: Pos, b: Pos) = a.page < b.page || a.page == b.page && a.row < b.row

    private fun scaled(r: Rows, n: Int) = (n.toFloat() * wide / r.width).roundToInt()

    /** The band at a place, from there on; images one after the other are one strip. */
    private inline fun walk(from: Pos, end: Pos, each: (Int, Rows, Int, Int, Band) -> Boolean): Pos {
        var pos = from
        while (before(pos, end)) {
            val r = images[pos.page]
            if (pos.row >= r.height) {
                pos = Pos(pos.page + 1, 0)
                continue
            }
            val band = r.bands.first { pos.row < it.bottom }
            val bottom = if (pos.page == end.page) min(band.bottom, end.row) else band.bottom
            if (!each(pos.page, r, pos.row, bottom, band)) return pos
            pos = Pos(pos.page, bottom)
        }
        return pos
    }

    private fun blank(from: Pos, end: Pos): Run {
        val out = mutableListOf<Slice>()
        var gray: Int? = null
        val stop = walk(from, end) { page, r, top, bottom, band ->
            if (band.blank) {
                out += Slice(page, top, bottom, scaled(r, bottom - top))
                if (gray == null) gray = band.gray
            }
            band.blank
        }
        return Run(out, out.sumOf { it.high }, stop, true, gray)
    }

    /** Art until a blank that is high enough to cut in, or until it is clear that it is too high for a page. */
    private fun block(from: Pos, end: Pos): Run {
        val out = mutableListOf<Slice>()
        var y = 0
        var thin = 0 // blank so thin that it belongs to the art
        var thinSlices = 0
        var art = from
        var whole = true
        walk(from, end) { page, r, top, bottom, band ->
            val h = scaled(r, bottom - top)
            if (band.blank) {
                if (thin + h >= wide * MIN_CUT) return@walk false
                thin += h
                thinSlices++
            } else {
                thin = 0
                thinSlices = 0
                art = Pos(page, bottom)
            }
            out += Slice(page, top, bottom, h)
            y += h
            whole = y <= high
            whole
        }
        repeat(thinSlices) { y -= out.removeAt(out.lastIndex).high }
        return Run(out, y, art, whole)
    }

    /** Where nothing better is found, the row where least happens. */
    private fun split(block: Run, room: Int): Pair<List<Slice>, Pos> {
        val low = (room * 0.72f).toInt()
        var y = 0
        var best = Int.MAX_VALUE
        var at: Pos? = null
        block.slices.forEach { s ->
            val r = images[s.page]
            val scale = r.width.toFloat() / wide
            for (d in max(0, low - y)..min(s.high - 1, room - y)) {
                val row = s.top + (d * scale).toInt()
                if (row <= s.top || row >= s.bottom) continue
                var sum = 0
                for (k in -SMOOTH..SMOOTH) sum += r.busy[(row + k).coerceIn(0, r.height - 1)].toInt() and 0xff
                // The lower the better, if they are alike
                val cost = sum * 16 + (room - y - d) * 40 / max(1, room - low)
                if (cost <= best) {
                    best = cost
                    at = Pos(s.page, row)
                }
            }
            y += s.high
        }
        val cut = at ?: block.end
        val out = mutableListOf<Slice>()
        for (s in block.slices) {
            if (s.page == cut.page && cut.row in s.top..<s.bottom) {
                if (cut.row > s.top) out += Slice(s.page, s.top, cut.row, scaled(images[s.page], cut.row - s.top))
                break
            }
            out += s
        }
        return out to cut
    }

    companion object {
        /** Blank kept between two panels, and the least that is a place to cut: parts of the width. */
        private const val MAX_GAP = 0.07f
        private const val MIN_CUT = 0.022f

        /** A column can end here to keep the next panel whole. */
        private const val ENOUGH = 0.3f
        private const val TOO_LITTLE = 0.25f
        private const val SMOOTH = 5

        /** A row is blank if its lightest and darkest points are this near. */
        private const val SAME = 22
        private const val MIN_BLANK = 6

        /** The points of a row to look at, from edge to edge: a panel may be no more than its frame. */
        fun across(width: Int, points: Int): IntArray = min(width, points).let { n -> IntArray(n) { if (n == 1) 0 else it * (width - 1) / (n - 1) } }

        /** @param line fills the gray levels of a few points of a row. */
        fun read(width: Int, height: Int, points: Int, line: (Int, IntArray) -> Unit): Rows {
            val busy = ByteArray(height)
            val bands = mutableListOf<Band>()
            val g = IntArray(points)
            val blank = BooleanArray(height)
            val gray = IntArray(height)
            for (y in 0..<height) {
                line(y, g)
                var lo = 255
                var hi = 0
                var change = 0
                for (i in 0..<points) {
                    val v = g[i]
                    if (v < lo) lo = v
                    if (v > hi) hi = v
                    if (i > 0) change += abs(v - g[i - 1])
                }
                blank[y] = hi - lo <= SAME
                gray[y] = (hi + lo) / 2
                busy[y] = min(255, change * 4 / points).toByte()
            }
            var top = 0
            fun add(bottom: Int, b: Boolean) {
                val last = bands.lastOrNull()
                if (last != null && last.blank == b) bands[bands.lastIndex] = Band(last.top, bottom, b, last.gray)
                else bands += Band(top, bottom, b, gray[top])
                top = bottom
            }
            var y = 0
            while (y < height) {
                val b = blank[y]
                var e = y + 1
                while (e < height && blank[e] == b) e++
                add(e, b && (e - y >= MIN_BLANK || y == 0 || e == height))
                y = e
            }
            if (bands.isEmpty()) bands += Band(0, max(1, height), false)
            return Rows(width, height, busy, bands)
        }
    }
}
