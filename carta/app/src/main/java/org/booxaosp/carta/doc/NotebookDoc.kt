package org.booxaosp.carta.doc

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PointF
import org.booxaosp.carta.data.Binder
import org.booxaosp.carta.data.Paper

/** The paper of a notebook, A4 in points. What is written on it is in the binder, as for any other document. */
class NotebookDoc(private val binder: Binder) : Doc {
    override val count get() = binder.leaves.size

    override fun size(page: Int) = PointF(WIDTH, HEIGHT)

    override fun draw(page: Int, into: Bitmap, matrix: Matrix) = Canvas(into).run {
        concat(matrix)
        paper(this, binder.leaves[page].paper)
    }

    override fun key(page: Int) = binder.leaves[page].id

    override fun pageOf(key: String) = binder.leaves.indexOfFirst { it.id == key }.coerceAtLeast(0)

    override fun close() = Unit

    companion object {
        const val WIDTH = 595f
        const val HEIGHT = 842f
        private const val MM = 72 / 25.4f

        fun paper(canvas: Canvas, paper: Paper) {
            val line = Paint().apply {
                color = 0xff999999.toInt()
                strokeWidth = .4f
            }
            val dark = Paint().apply {
                color = Color.BLACK
                strokeWidth = .5f
            }
            val five = 5 * MM
            when (paper) {
                Paper.BLANK -> Unit
                Paper.DOTS -> {
                    line.color = 0xff777777.toInt()
                    line.strokeWidth = 1.2f
                    line.strokeCap = Paint.Cap.ROUND
                    var y = five
                    while (y < HEIGHT) {
                        var x = five
                        while (x < WIDTH) {
                            canvas.drawPoint(x, y, line)
                            x += five
                        }
                        y += five
                    }
                }
                Paper.GRID -> {
                    var x = five
                    while (x < WIDTH) {
                        canvas.drawLine(x, 0f, x, HEIGHT, line)
                        x += five
                    }
                    var y = five
                    while (y < HEIGHT) {
                        canvas.drawLine(0f, y, WIDTH, y, line)
                        y += five
                    }
                }
                Paper.LINES -> {
                    var y = 20 * MM
                    while (y < HEIGHT - 10 * MM) {
                        canvas.drawLine(0f, y, WIDTH, y, line)
                        y += 8 * MM
                    }
                }
                Paper.STAFF -> staves(canvas, dark, 5, 2 * MM, 22 * MM)
                Paper.TAB -> {
                    var y = 18 * MM
                    while (y + 40 * MM < HEIGHT) {
                        rows(canvas, dark, y, 5, 1.8f * MM)
                        rows(canvas, dark, y + 17 * MM, 6, 3 * MM)
                        y += 46 * MM
                    }
                }
            }
        }

        private fun staves(canvas: Canvas, paint: Paint, lines: Int, gap: Float, step: Float) {
            var y = 18 * MM
            while (y + lines * gap < HEIGHT - 10 * MM) {
                rows(canvas, paint, y, lines, gap)
                y += step
            }
        }

        private fun rows(canvas: Canvas, paint: Paint, top: Float, lines: Int, gap: Float) {
            for (i in 0 until lines) canvas.drawLine(12 * MM, top + i * gap, WIDTH - 12 * MM, top + i * gap, paint)
        }
    }
}
