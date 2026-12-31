package org.booxaosp.carta.doc

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.PointF
import android.graphics.RectF
import java.io.Closeable

/** What can be opened. All of it is pages; only the way they are drawn changes. */
enum class Kind { NOTEBOOK, PDF, EPUB, COMIC }

/** A piece of text on a page: its lines, in page units, and its place in the text. */
class Passage(val start: Int, val end: Int, val text: String, val lines: List<RectF>)

/**
 * A document made of pages. Page units are points for PDF and notebooks, pixels for the rest: whoever draws asks for the
 * size and scales. Everything here is slow and is called on one background thread, see [org.booxaosp.carta.page.Desk].
 */
interface Doc : Closeable {
    val count: Int

    /** Width and height of a page, in its own units. */
    fun size(page: Int): PointF

    /** Draws the page on a white bitmap. The matrix goes from page units to pixels. */
    fun draw(page: Int, into: Bitmap, matrix: Matrix)

    /** The words between two points, or null where there is no text. */
    fun passage(page: Int, from: PointF, to: PointF): Passage? = null

    /** The pages where the text is found. */
    fun search(page: Int, text: String): List<RectF> = emptyList()

    /** The page a link under this point leads to, or null. */
    fun link(page: Int, at: PointF): Int? = null

    /** A name for a page that lasts when the layout changes: marks and place are kept under it. */
    fun key(page: Int): String = page.toString()

    fun pageOf(key: String): Int = key.toIntOrNull()?.coerceIn(0, maxOf(0, count - 1)) ?: 0
}
