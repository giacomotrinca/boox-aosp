package org.booxaosp.carta.page

import android.graphics.Bitmap
import java.nio.ByteBuffer

/**
 * Turns a page into the sixteen grays of the panel.
 *
 * The driver of the panel only keeps the four high bits of each pixel, so drawings become steps and every gray comes out
 * darker. The choice is made here instead, and what is lost on a pixel is given to its neighbors. A value that ends with
 * 4 goes through the driver untouched, with room for the rounding of the GPU.
 */
object Grays {
    /** What to send for each of the sixteen levels. */
    fun code(level: Int) = when (level) {
        0 -> 0
        15 -> 255
        else -> level * 16 + 4
    }

    private val CODES = IntArray(16, ::code)

    /** From color to gray value, with the contrast asked: 0 leaves the page as it is. */
    fun curve(contrast: Int): IntArray {
        val k = 1 + contrast * .3f
        return IntArray(256) { (it * k + 255 * (1 - k) * .55f).toInt().coerceIn(0, 255) }
    }

    /** The ink of the page: 0 is paper, 255 is black. A quarter of the memory of the colors, drawn with a black paint. */
    fun of(page: Bitmap, contrast: Int): Bitmap {
        val w = page.width
        val h = page.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8)
        val stride = out.rowBytes
        val bytes = ByteArray(stride * h)
        val rows = 32
        val pixels = IntArray(w * rows)
        val curve = curve(contrast)
        var error = IntArray(w + 2)
        var below = IntArray(w + 2)
        var y = 0
        while (y < h) {
            val n = minOf(rows, h - y)
            page.getPixels(pixels, 0, w, 0, y, w, n)
            for (r in 0 until n) {
                line(pixels, r * w, w, curve, error, below, bytes, (y + r) * stride)
                val t = error
                error = below
                below = t
                below.fill(0)
            }
            y += n
        }
        out.copyPixelsFromBuffer(ByteBuffer.wrap(bytes))
        return out
    }

    /** One row, after Floyd and Steinberg. Paper and full black take no error and give none: text stays clean. */
    fun line(pixels: IntArray, from: Int, w: Int, curve: IntArray, error: IntArray, below: IntArray, out: ByteArray, at: Int) {
        var right = 0
        for (x in 0 until w) {
            val c = pixels[from + x]
            val gray = curve[((c shr 16 and 255) * 77 + (c shr 8 and 255) * 150 + (c and 255) * 29) shr 8]
            if (gray >= 250) {
                right = 0
                continue // already 0, paper
            }
            if (gray <= 5) {
                out[at + x] = -1
                right = 0
                continue
            }
            val v = gray + ((right + error[x + 1]) shr 4)
            val level = ((v * 15 + 127) / 255).coerceIn(0, 15)
            out[at + x] = (255 - CODES[level]).toByte()
            val e = v - level * 17
            right = e * 7
            below[x] += e * 3
            below[x + 1] += e * 5
            below[x + 2] += e
        }
    }
}
