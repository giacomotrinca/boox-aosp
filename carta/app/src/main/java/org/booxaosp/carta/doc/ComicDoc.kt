package org.booxaosp.carta.doc

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/** Drawings in a zip, in the order a person would give them: 2 before 10. */
class ComicDoc(file: File) : Doc {
    private val zip = ZipFile(file)
    private val pages: List<ZipEntry> = zip.entries().asSequence()
        .filter { !it.isDirectory && !it.name.substringAfterLast('/').startsWith(".") && it.name.substringAfterLast('.').lowercase() in IMAGES }
        .sortedWith { a, b -> natural(a.name, b.name) }.toList()
    private val sizes = ConcurrentHashMap<Int, PointF>()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    override val count = pages.size

    override fun size(page: Int) = sizes.getOrPut(page) {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        zip.getInputStream(pages[page]).use { BitmapFactory.decodeStream(it, null, o) }
        PointF(maxOf(1, o.outWidth).toFloat(), maxOf(1, o.outHeight).toFloat())
    }

    override fun draw(page: Int, into: Bitmap, matrix: Matrix) {
        val scale = matrix.mapRadius(1f)
        val o = BitmapFactory.Options().apply { inSampleSize = sample(scale) }
        val size = size(page)
        if (size.x * size.y / (o.inSampleSize * o.inSampleSize) > LARGE && part(page, into, matrix, o)) return
        val image = zip.getInputStream(pages[page]).use { BitmapFactory.decodeStream(it, null, o) } ?: return
        val m = Matrix().apply { setScale(size.x / image.width, size.y / image.height); postConcat(matrix) }
        Canvas(into).drawBitmap(image, m, paint)
        image.recycle()
    }

    /** Of a very long strip only what is in sight is read: whole, it would not fit in the memory. False if it cannot be cut. */
    private fun part(page: Int, into: Bitmap, matrix: Matrix, o: BitmapFactory.Options): Boolean = try {
        val seen = RectF(0f, 0f, into.width.toFloat(), into.height.toFloat())
        Matrix().also { matrix.invert(it) }.mapRect(seen)
        val cut = Rect().also(seen::roundOut).apply { inset(-2, -2) }
        val size = size(page)
        val decoder = zip.getInputStream(pages[page]).use { BitmapRegionDecoder.newInstance(it) }
        if (decoder == null) false else try {
            if (cut.intersect(0, 0, size.x.toInt(), size.y.toInt())) decoder.decodeRegion(cut, o)?.let { image ->
                Canvas(into).run {
                    concat(matrix)
                    drawBitmap(image, null, cut, paint)
                }
                image.recycle()
            }
            true
        } finally {
            decoder.recycle()
        }
    } catch (e: IOException) {
        false
    }

    override fun key(page: Int) = pages[page].name

    override fun pageOf(key: String) = pages.indexOfFirst { it.name == key }.coerceAtLeast(0)

    override fun close() = zip.close()

    companion object {
        private val IMAGES = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "avif")

        /** Pixels: 8 millions are 32 MB. */
        private const val LARGE = 8_000_000

        fun sample(scale: Float): Int {
            var s = 1
            while (scale * s * 2 <= 1f) s *= 2
            return s
        }

        fun natural(a: String, b: String): Int {
            var i = 0
            var j = 0
            while (i < a.length && j < b.length) {
                if (a[i].isDigit() && b[j].isDigit()) {
                    val x = a.substring(i).takeWhile(Char::isDigit)
                    val y = b.substring(j).takeWhile(Char::isDigit)
                    val p = x.trimStart('0')
                    val q = y.trimStart('0')
                    val c = if (p.length != q.length) p.length - q.length else p.compareTo(q)
                    if (c != 0) return c
                    i += x.length
                    j += y.length
                } else {
                    val c = a[i].lowercaseChar().compareTo(b[j].lowercaseChar())
                    if (c != 0) return c
                    i++
                    j++
                }
            }
            return (a.length - i) - (b.length - j)
        }
    }
}
