package org.booxaosp.carta.doc

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Path
import android.graphics.pdf.PdfRenderer
import android.graphics.pdf.component.PdfPagePathObject
import android.os.ParcelFileDescriptor
import org.booxaosp.carta.data.Mark
import org.booxaosp.carta.data.Outline
import org.booxaosp.carta.data.Sheet
import org.booxaosp.carta.data.Stroke
import org.booxaosp.carta.data.Style
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel

/**
 * A copy of a PDF with what was written on it. What the pen wrote becomes part of the page: it may be a signature, that
 * must be seen and printed by any program, and not come off. So do the marks: of the annotations that Android writes,
 * the highlights have no bounds, and other programs leave them out. The text stays text and lines stay lines. The book
 * itself is never touched.
 */
object PdfNotes {
    fun write(book: File, to: File, sheets: Map<Int, Sheet>) {
        val corners = corners(book, File(to.path + ".part"), sheets.keys)
        copy(book, to, sheets.keys) { at, page ->
            val hand = Hand(corners[at])
            // The marks first: the pen goes over them
            sheets.getValue(at).marks.forEach { page.addPageObject(hand.mark(it)) }
            sheets.getValue(at).strokes.forEach { page.addPageObject(hand.ink(it)) }
        }
    }

    private fun corners(book: File, probe: File, pages: Set<Int>): Map<Int, Corner> {
        val found = try { probed(book, probe, pages) } finally { probe.delete() }
        val left = pages - found.keys
        if (left.isEmpty()) return found
        // What is written in a protected book cannot be read again. But one can see if a page is as most are
        return found + PdfRenderer(ParcelFileDescriptor.open(book, ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
            left.filter { it in 0 until pdf.pageCount && pdf.openPage(it).use(::usual) }.associateWith { Corner.USUAL }
        }
    }

    /** Whether a small shape made large covers the first quarter of the page, and nothing else changes. */
    private fun usual(page: PdfRenderer.Page): Boolean {
        val w = page.width
        val h = page.height
        fun look() = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).let { b ->
            b.eraseColor(Color.WHITE)
            page.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
            IntArray(w * h).also { b.getPixels(it, 0, w, 0, 0, w, h) }.also { b.recycle() }
        }
        val before = look()
        page.addPageObject(PdfPagePathObject(Path().apply { addRect(0f, 0f, w * 64f, h * 64f, Path.Direction.CW) }).apply {
            renderMode = PdfPagePathObject.RENDER_MODE_FILL
            fillColor = Color.BLACK
            setMatrix(Matrix().apply { setScale(1 / 128f, 1 / 128f) })
        })
        val after = look()
        return after.indices.all {
            val x = it % w
            val y = it / w
            if (x < w / 2 - 2 && y < h / 2 - 2) after[it] == Color.BLACK else x <= w / 2 + 2 && y <= h / 2 + 2 || after[it] == before[it]
        }
    }

    private fun probed(book: File, probe: File, pages: Set<Int>): Map<Int, Corner> {
        copy(book, probe, pages) { at, page ->
            page.addPageObject(PdfPagePathObject(Path().apply {
                moveTo(0f, 0f)
                lineTo(Corner.SIDE.toFloat(), 0f)
                lineTo(at + 1f, 0f)
                lineTo(0f, Corner.SIDE.toFloat())
            }).apply {
                renderMode = PdfPagePathObject.RENDER_MODE_FILL
                fillColor = Color.BLACK
                setMatrix(Matrix().apply { setScale(.5f, .5f) })
            })
        }
        return RandomAccessFile(probe, "r").use { Corner.read(it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length())) }
    }

    private fun copy(book: File, to: File, pages: Set<Int>, each: (Int, PdfRenderer.Page) -> Unit) {
        PdfRenderer(ParcelFileDescriptor.open(book, ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
            for (at in pages) if (at in 0 until pdf.pageCount) pdf.openPage(at).use { each(at, it) }
            // Not true: Android would free the book of its protection, but leave out what was added
            ParcelFileDescriptor.open(to, ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE or ParcelFileDescriptor.MODE_READ_WRITE).use { pdf.write(it, false) }
        }
    }
}

/**
 * Draws on one page. Android writes the points of a shape as whole numbers, a third of a millimetre apart: too few for a
 * signature. So it is given a large shape, to be made small again. Where the [corner] is not known it stays rough, but
 * in its place.
 */
private class Hand(private val corner: Corner?) {
    private val fine = if (corner == null) 1f else 128f

    private fun shape(path: Path) = PdfPagePathObject(path.apply { transform(Matrix().apply { setScale(fine, fine) }) }).apply {
        if (corner != null) setMatrix(Matrix().apply {
            setScale(1 / fine, 1 / fine)
            postTranslate(corner.right(1 / fine), corner.down(1 / fine))
        })
    }

    fun mark(m: Mark) = if (m.style == Style.GREY) veiled(m) else drawn(m)

    /** The text is below: a veil of black makes the paper grey and leaves the letters black. */
    private fun veiled(m: Mark) = shape(Path().apply { m.lines.forEach { addRect(it, Path.Direction.CW) } }).apply {
        renderMode = PdfPagePathObject.RENDER_MODE_FILL
        fillColor = VEIL
    }

    fun ink(s: Stroke) = shape(Path().apply {
        Outline.of(s).forEach { shape ->
            moveTo(shape[0], shape[1])
            for (i in 2 until shape.size step 2) lineTo(shape[i], shape[i + 1])
            close()
        }
    }).apply {
        renderMode = PdfPagePathObject.RENDER_MODE_FILL
        fillColor = Color.BLACK
    }

    /** The line under a passage, as on the page of the tablet, see PageView. */
    private fun drawn(m: Mark) = shape(Path().apply {
        for (l in m.lines) {
            val y = l.bottom + .8f
            fun line(from: Float, to: Float, at: Float = y) {
                moveTo(from, at)
                lineTo(to, at)
            }
            when (m.style) {
                Style.DOUBLE -> { line(l.left, l.right); line(l.left, l.right, y + 1.8f) }
                Style.DASHED -> generateSequence(l.left) { it + 5.5f }.takeWhile { it < l.right }.forEach { line(it, minOf(it + 3.5f, l.right)) }
                Style.WAVE -> {
                    moveTo(l.left, y)
                    var x = l.left
                    var i = 0
                    while (x < l.right) {
                        x = minOf(x + .55f, l.right)
                        lineTo(x, y - .9f * WAVE[++i % WAVE.size])
                    }
                }
                Style.UNDERLINE, Style.GREY -> line(l.left, l.right)
            }
        }
    }).apply {
        renderMode = PdfPagePathObject.RENDER_MODE_STROKE
        strokeColor = Color.BLACK
        strokeWidth = fine * if (m.style == Style.DOUBLE) .75f else if (m.style == Style.WAVE) .85f else 1.1f
    }

    private companion object {
        val WAVE = floatArrayOf(0f, .71f, 1f, .71f, 0f, -.71f, -1f, -.71f)
        val VEIL = Color.argb(255 - 196, 0, 0, 0)
    }
}
