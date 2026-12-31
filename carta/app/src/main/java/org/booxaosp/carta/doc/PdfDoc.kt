package org.booxaosp.carta.doc

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Point
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.pdf.LoadParams
import android.graphics.pdf.PdfRenderer
import android.graphics.pdf.models.selection.PageSelection
import android.graphics.pdf.models.selection.SelectionBoundary
import android.os.ParcelFileDescriptor
import java.io.File

/** The PDF engine of the system. It keeps one page open at a time, so the last one is held on to. */
class PdfDoc(file: File, password: String? = null) : Doc {
    private val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private val pdf = try {
        if (password == null) PdfRenderer(descriptor)
        else PdfRenderer(descriptor, LoadParams.Builder().setPassword(password).build())
    } catch (e: Exception) {
        descriptor.close()
        throw e
    }
    private var open: PdfRenderer.Page? = null
    private val sizes = HashMap<Int, PointF>()

    override val count = pdf.pageCount

    private fun page(index: Int): PdfRenderer.Page {
        open?.let { if (it.index == index) return it else it.close() }
        open = null
        return pdf.openPage(index).also { open = it }
    }

    override fun size(page: Int) = sizes.getOrPut(page) { page(page).let { PointF(it.width.toFloat(), it.height.toFloat()) } }

    override fun draw(page: Int, into: Bitmap, matrix: Matrix) =
        page(page).render(into, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

    override fun passage(page: Int, from: PointF, to: PointF): Passage? {
        val p = page(page)
        val drawn = p.selectContent(boundary(from), boundary(to)) ?: return null
        val all = p.textContents.joinToString("") { it.text }
        // The engine tells where a selection is on the page, not where it is in the text: the text before it does
        val first = drawn.start.point?.let { p.selectContent(SelectionBoundary(0), SelectionBoundary(it)) }?.let(::text)?.length ?: 0
        val length = text(drawn).length
        val known = all.startsWith(text(drawn), first)
        val (start, stop) = if (known) words(all, first, first + length) else first to first + length
        val found = if (stop - start == length) drawn else p.selectContent(SelectionBoundary(start), SelectionBoundary(stop)) ?: drawn
        val lines = lines(found.selectedTextContents.flatMap { it.bounds })
        val text = text(found).trim()
        if (text.isEmpty() || lines.isEmpty()) return null
        return Passage(start, stop, text, lines)
    }

    private fun text(found: PageSelection) = found.selectedTextContents.joinToString("") { it.text }

    private fun boundary(p: PointF) = SelectionBoundary(Point(p.x.toInt(), p.y.toInt()))

    override fun search(page: Int, text: String) = page(page).searchText(text).flatMap { it.bounds }

    override fun link(page: Int, at: PointF) =
        page(page).gotoLinks.firstOrNull { l -> l.bounds.any { it.contains(at.x, at.y) } }?.destination?.pageNumber

    override fun close() {
        open?.close()
        open = null
        pdf.close()
    }

    companion object {
        /** From start to stop, stop excluded, made longer until no word is cut. */
        fun words(text: String, start: Int, stop: Int): Pair<Int, Int> {
            if (start < 0 || stop > text.length || start >= stop) return start to stop
            fun inside(i: Int) = i in 1..<text.length && part(text[i - 1]) && part(text[i])
            var a = start
            var b = stop
            while (inside(a)) a--
            while (inside(b)) b++
            return a to b
        }

        private fun part(c: Char) = c.isLetterOrDigit() || c == '\'' || c == '\u2019' || c == '-' || c == '\u00ad'

        /** The engine gives a box for each run of characters: one for each line is what a pen would draw. */
        fun lines(boxes: List<RectF>): List<RectF> {
            val out = ArrayList<RectF>()
            for (b in boxes) {
                if (b.width() <= 0 || b.height() <= 0) continue
                val last = out.lastOrNull()
                val shared = last?.let { minOf(it.bottom, b.bottom) - maxOf(it.top, b.top) } ?: 0f
                val near = last != null && b.left <= last.right + 2 * last.height() && b.right >= last.left - 2 * last.height()
                if (last != null && near && shared > .5f * minOf(last.height(), b.height())) last.union(b) else out += RectF(b)
            }
            return out
        }
    }
}
