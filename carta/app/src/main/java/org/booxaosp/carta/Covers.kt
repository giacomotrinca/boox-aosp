package org.booxaosp.carta

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import org.booxaosp.carta.data.Binder
import org.booxaosp.carta.data.Item
import org.booxaosp.carta.data.Library
import org.booxaosp.carta.doc.ComicDoc
import org.booxaosp.carta.doc.Kind
import org.booxaosp.carta.doc.NotebookDoc
import org.booxaosp.carta.doc.PdfDoc
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipFile

/** The first page of each document, or the last one written of a notebook. Drawn once and kept. */
class Covers(private val context: Context, private val library: Library) {
    fun of(item: Item): Bitmap? = file(item)?.let { BitmapFactory.decodeFile(it.path) }

    /** The picture as a PNG file, or null if there is nothing to draw. */
    fun file(item: Item): File? {
        val file = library.cover(item)
        if (file.exists()) return file
        val picture = runCatching { draw(item) }.getOrNull() ?: return null
        return runCatching {
            file.parentFile!!.mkdirs()
            val part = File.createTempFile("cover", null, file.parentFile)
            FileOutputStream(part).use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
            part.renameTo(file)
            file
        }.getOrNull()
    }

    private fun draw(item: Item): Bitmap? {
        val b = Bitmap.createBitmap(COVER, COVER * 4 / 3, Bitmap.Config.ARGB_8888)
        b.eraseColor(Color.WHITE)
        if (item.kind == Kind.EPUB) {
            val image = ZipFile(item.file).use { zip ->
                val all = zip.entries().asSequence().filter { it.name.substringAfterLast('.').lowercase() in setOf("jpg", "jpeg", "png") }.toList()
                (all.firstOrNull { "cover" in it.name.lowercase() } ?: all.firstOrNull())?.let { e -> zip.getInputStream(e).use(BitmapFactory::decodeStream) }
            } ?: return titled(b, item.title)
            Canvas(b).drawBitmap(image, fill(image.width.toFloat(), image.height.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
            return b
        }
        val binder = if (item.kind == Kind.NOTEBOOK) Binder(item.file, item.title) else null
        val doc = if (binder != null) NotebookDoc(binder) else if (item.kind == Kind.PDF) PdfDoc(item.file) else ComicDoc(item.file)
        doc.use { d ->
            if (d.count == 0) return null
            val at = if (item.kind == Kind.COMIC) 0 else item.page.coerceIn(0, d.count - 1)
            val size = d.size(at)
            val m = fill(size.x, size.y)
            d.draw(at, b, m)
            if (binder != null) Canvas(b).run {
                concat(m)
                val paint = ink()
                binder.sheet(binder.leaves[at].id).strokes.forEach { it.draw(this, paint) }
            }
        }
        return b
    }

    /** A book without a picture gets its title, as on a plain binding. */
    private fun titled(b: Bitmap, title: String): Bitmap {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 34f
            typeface = context.resources.getFont(R.font.literata)
        }
        val text = StaticLayout.Builder.obtain(title, 0, title.length, paint, COVER - 72).setMaxLines(6).setEllipsize(TextUtils.TruncateAt.END).build()
        Canvas(b).run {
            val y = COVER * .4f
            drawLine(36f, y - 24, COVER - 36f, y - 24, paint.apply { strokeWidth = 2f })
            drawLine(36f, y + text.height + 24, COVER - 36f, y + text.height + 24, paint)
            translate(36f, y)
            text.draw(this)
        }
        return b
    }

    private fun fill(w: Float, h: Float) = Matrix().apply {
        val s = maxOf(COVER / w, COVER * 4 / 3 / h)
        setScale(s, s)
        postTranslate((COVER - w * s) / 2, 0f)
    }

    companion object {
        const val COVER = 330

        fun ink() = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
    }
}
