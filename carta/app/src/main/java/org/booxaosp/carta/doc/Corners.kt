package org.booxaosp.carta.doc

import java.nio.ByteBuffer
import java.util.zip.DataFormatException
import java.util.zip.Inflater
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Where the corner of a page is, in the space in which its content is written. Android knows it, since it puts the
 * points of a shape in the right place also on a page that is turned or cut, but it does not say it, and it forgets it
 * when a shape has a matrix. So a shape we know, see [SIDE], is written in a copy of the file, and read again here.
 */
class Corner(val x: Float, val y: Float, private val height: Float) {
    /** How far a shape made smaller by [scale] must be moved, right and down, to be where it was. */
    fun right(scale: Float) = x * (1 - scale)
    fun down(scale: Float) = (height - y) * (1 - scale)

    companion object {
        /** The shape: from the corner this far to the right, back to as many points as the number of the page and one, and this far down. */
        const val SIDE = 20000

        /** Of a page neither turned nor cut: nothing is to be moved. */
        val USUAL = Corner(0f, 0f, 0f)

        /** Of each page that has the shape, by number. */
        fun read(file: ByteBuffer): Map<Int, Corner> {
            val out = HashMap<Int, Corner>()
            var at = 0
            while (true) {
                at = file.find(STREAM, at)
                if (at < 0) return out
                val from = at + STREAM.size
                at = from
                // Ours are short, and of the others there may be a hundred megabytes
                val length = LENGTH.findAll(file.text(maxOf(0, from - 120), from)).lastOrNull()?.run { groupValues[1].toIntOrNull() } ?: continue
                if (length > 600 || from + 2 + length > file.limit()) continue
                val start = if (file[from] == '\r'.code.toByte()) from + 2 else from + 1
                val numbers = SHAPE.find(inflated(file, start, length))?.groupValues?.drop(1)?.map { it.toFloatOrNull() ?: Float.NaN } ?: continue
                val (moved, x, y, ax, ay) = numbers
                val (bx, by) = numbers.drop(5)
                val page = (hypot(bx - x, by - y) / hypot(ax - x, ay - y) * SIDE).let { if (it.isFinite()) it.roundToInt() - 1 else -1 }
                // The matrix was a half: it has been moved by half the height of the page
                if (page >= 0) out[page] = Corner(x, y, moved * 2)
                at = start + length
            }
        }

        private const val N = "(-?[0-9.]+)"
        private val SHAPE = Regex("0?\\.50* 0 0 0?\\.50* -?[0-9.]+ $N cm\\s+$N $N m\\s+$N $N l\\s+$N $N l\\s")
        private val LENGTH = Regex("/Length (\\d+)")
        private val STREAM = ">>stream".toByteArray()

        private fun ByteBuffer.find(what: ByteArray, from: Int): Int {
            for (i in from..limit() - what.size) if (get(i) == what[0] && what.indices.all { get(i + it) == what[it] }) return i
            return -1
        }

        private fun ByteBuffer.text(from: Int, to: Int) = String(ByteArray(to - from) { get(from + it) }, Charsets.ISO_8859_1)

        private fun inflated(file: ByteBuffer, from: Int, length: Int): String {
            val bytes = ByteArray(length) { file[from + it] }
            val inflater = Inflater()
            return try {
                inflater.setInput(bytes)
                val out = ByteArray(2000)
                String(out, 0, inflater.inflate(out), Charsets.ISO_8859_1)
            } catch (e: DataFormatException) {
                String(bytes, Charsets.ISO_8859_1)
            } finally {
                inflater.end()
            }
        }
    }
}
