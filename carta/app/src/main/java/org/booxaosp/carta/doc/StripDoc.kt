package org.booxaosp.carta.doc

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF

/**
 * A comic made in long strips for a telephone, laid on pages as large as the screen: columns side by side, cut between
 * the panels. The pages are other ones on another screen, so nothing is written here, and the place is kept as a point
 * of an image.
 */
class StripDoc(val comic: ComicDoc, val width: Int, val height: Int, density: Float) : Doc {
    private val side = (18 * density).toInt()
    private val gap = (24 * density).toInt()
    private val edge = (14 * density).toInt()
    private val across = if (width > height) 3 else 2
    private val wide = (width - 2 * side - (across - 1) * gap) / across
    private val rows = comic.rows
    private val pages = Cutter(rows, wide, height - 2 * edge).pages(across)
    private val starts = pages.map { (at, _) -> at.page to part(at) }

    /** The images of the last page: the next one often begins in the same. */
    private var near = emptyMap<Int, Pair<Int, Bitmap>>()

    override val count = pages.size

    override fun size(page: Int) = PointF(width.toFloat(), height.toFloat())

    /** How far down in its image, in ten thousandths. */
    private fun part(at: Pos) = if (at.page < rows.size) at.row * 10_000 / rows[at.page].height else 0

    override fun key(page: Int) = starts[page].let { (image, part) -> if (image < comic.count) "${comic.key(image)}#$part" else "" }

    override fun pageOf(key: String): Int {
        val image = comic.pageOf(key)
        val part = if (comic.key(image) == key) 0 else key.substringAfterLast('#').toIntOrNull() ?: 0
        return starts.indexOfLast { (i, p) -> i < image || i == image && p <= part }.coerceAtLeast(0)
    }

    override fun draw(page: Int, into: Bitmap, matrix: Matrix) {
        val lanes = pages[page].second
        val scale = matrix.mapRadius(1f) * wide
        val samples = lanes.flatMap { l -> l.slices.map { it.page } }.distinct().associateWith { ComicDoc.sample(scale / comic.size(it).x) }
        val whole = samples.filter { (p, sample) -> !comic.isLarge(p, sample) }
        val old = near.filter { (p, i) -> whole[p] == i.first }
        near = old
        near = whole.mapNotNull { (p, sample) -> (old[p] ?: comic.image(p, sample)?.let { sample to it })?.let { p to it } }.toMap()
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        Canvas(into).run {
            concat(matrix)
            lanes.forEachIndexed { i, lane ->
                val x = side + i * (wide + gap)
                var y = edge
                for (s in lane.slices) {
                    val r = rows[s.page]
                    val to = RectF(x.toFloat(), y.toFloat(), (x + wide).toFloat(), (y + s.high).toFloat())
                    val b = near[s.page]?.second
                    if (b != null) drawBitmap(b, Rect(0, s.top * b.height / r.height, b.width, s.bottom * b.height / r.height), to, paint)
                    else if (s.page !in whole) {
                        // Of a very long image only these rows: whole, it would not fit in the memory
                        val tall = comic.size(s.page).y / r.height
                        comic.part(s.page, (s.top * tall).toInt(), (s.bottom * tall).toInt(), samples.getValue(s.page))?.let {
                            drawBitmap(it, null, to, paint)
                            it.recycle()
                        }
                    }
                    y += s.high
                }
                // A panel on black goes on in black, not to end as if it was cut
                lane.paper?.takeIf { it < WHITE }?.let { g ->
                    paint.color = Color.rgb(g, g, g)
                    drawRect(x.toFloat(), y - 1f, (x + wide).toFloat(), minOf(y + gap * 1.5f, (height - edge).toFloat()), paint)
                }
            }
        }
    }

    override fun close() {
        near = emptyMap()
        comic.close()
    }

    private companion object {
        const val WHITE = 236
    }
}
