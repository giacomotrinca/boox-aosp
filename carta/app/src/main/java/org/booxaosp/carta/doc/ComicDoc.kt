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
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import kotlin.concurrent.thread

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

    /** A whole image, made smaller by [sample]; null if it cannot be read. */
    fun image(page: Int, sample: Int, config: Bitmap.Config = Bitmap.Config.ARGB_8888): Bitmap? = try {
        zip.getInputStream(pages[page]).use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = config }) }
    } catch (e: IOException) {
        null
    }

    /** Whether an image is too large to be read whole. */
    fun isLarge(page: Int, sample: Int) = size(page).let { it.x * it.y / (sample * sample) > LARGE }

    /** Some rows of an image; null if they cannot be read by themselves. */
    fun part(page: Int, top: Int, bottom: Int, sample: Int): Bitmap? = try {
        zip.getInputStream(pages[page]).use { BitmapRegionDecoder.newInstance(it) }?.run {
            try {
                decodeRegion(Rect(0, top, width, minOf(bottom, height)), BitmapFactory.Options().apply { inSampleSize = sample })
            } finally {
                recycle()
            }
        }
    } catch (e: IOException) {
        null
    }

    /** What there is on the rows of each image, at half of its size: enough to see where a strip can be cut. */
    val rows: List<Rows> by lazy {
        val out = arrayOfNulls<Rows>(count)
        val next = AtomicInteger()
        List(4) {
            thread {
                while (true) {
                    val p = next.getAndIncrement()
                    if (p >= count) break
                    // Whatever goes wrong with an image, also that it is too large, the others can be read
                    out[p] = runCatching { image(p, 2, Bitmap.Config.RGB_565)?.let { b -> read(b).also { b.recycle() } } }.getOrNull()
                }
            }
        }.forEach { it.join() }
        out.map { it ?: Rows(100, 60, ByteArray(60), listOf(Band(0, 60, false))) }
    }

    private fun read(b: Bitmap): Rows {
        val at = Cutter.across(b.width, POINTS)
        val band = IntArray(b.width * CHUNK)
        var loaded = -1
        return Cutter.read(b.width, b.height, at.size) { y, g ->
            if (y / CHUNK != loaded) {
                loaded = y / CHUNK
                b.getPixels(band, 0, b.width, 0, loaded * CHUNK, b.width, minOf(CHUNK, b.height - loaded * CHUNK))
            }
            for (i in at.indices) {
                val c = band[y % CHUNK * b.width + at[i]]
                // What is transparent is white: it is drawn on paper
                val solid = c ushr 24
                g[i] = 255 - solid + (((c shr 16 and 0xff) * 77 + (c shr 8 and 0xff) * 150 + (c and 0xff) * 29) shr 8) * solid / 255
            }
        }
    }

    override fun key(page: Int) = pages[page].name

    /** Also of a point of an image, as a [StripDoc] gives it. */
    override fun pageOf(key: String): Int {
        val at = pages.indexOfFirst { it.name == key }
        return if (at >= 0) at else key.substringBeforeLast('#').let { k -> pages.indexOfFirst { it.name == k } }.coerceAtLeast(0)
    }

    override fun close() = zip.close()

    companion object {
        private val IMAGES = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "avif")

        private const val POINTS = 130
        private const val CHUNK = 64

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
