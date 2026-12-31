package org.booxaosp.carta.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * The edge of the book, seen from the side: a pile of sheets as thick as the book is long, resting on the bottom.
 * What was read is black, the rest gray; marked pages stick out; the bookmark carries the number of the page.
 * A turned page changes one line and moves the bookmark, so little of the panel is drawn again.
 */
@Composable
fun BookEdge(at: Int, count: Int, label: String, marked: Set<Int>, modifier: Modifier = Modifier, onMove: (Int) -> Unit, onSet: (Int) -> Unit) {
    var held by remember { mutableIntStateOf(-1) }
    val n by rememberUpdatedState(maxOf(1, count))
    val set by rememberUpdatedState(onSet)
    val move by rememberUpdatedState(onMove)
    val measurer = rememberTextMeasurer()
    Canvas(
        modifier.systemGestureExclusion().semantics {
            contentDescription = label
            progressBarRangeInfo = ProgressBarRangeInfo(at.toFloat(), 0f..maxOf(1, n - 1).toFloat(), maxOf(0, n - 2))
            setProgress { set(it.roundToInt().coerceIn(0, n - 1)); true }
        }.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                val pile = Pile(this, size.height.toFloat(), n)
                var y = down.position.y
                var last = down.position
                fun show(p: Int) {
                    if (p == held) return
                    held = p
                    move(p)
                }
                show(pile.page(y))
                while (true) {
                    val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    c.consume()
                    if (!c.pressed) {
                        set(held)
                        break
                    }
                    // Over the page the same movement of the finger goes five times slower, to choose among many sheets
                    y = (y + (c.position.y - last.y) * if (c.position.x > size.width * 1.6f) .2f else 1f).coerceIn(pile.top, pile.bottom)
                    last = c.position
                    show(pile.page(y))
                }
                held = -1
                move(-1)
            }
        },
    ) {
        val pile = Pile(this, size.height, n)
        val left = 16.dp.toPx()
        val right = size.width - 20.dp.toPx()
        val here = (if (held >= 0) held else at).coerceIn(0, n - 1)
        sheets(pile, left, right, here)
        marked.forEach { p ->
            if (p < n) drawRect(Look.Ink, Offset(right - 2.dp.toPx(), pile.y(p) - 2.dp.toPx()), Size(14.dp.toPx(), 4.dp.toPx()))
        }

        val h = 32.dp.toPx()
        val tip = 10.dp.toPx()
        val end = size.width - 12.dp.toPx()
        val y = pile.y(here)
        val total = measurer.measure("$n", Look.Note, softWrap = false, maxLines = 1)
        drawText(total, topLeft = Offset((size.width - total.size.width) / 2, size.height - total.size.height))

        // A white edge lifts the bookmark from the sheets
        drawRect(Look.Paper, Offset(0f, y - h / 2 - 3.dp.toPx()), Size(end + 2.dp.toPx(), h + 6.dp.toPx()))
        drawPath(Path().apply {
            moveTo(0f, y - h / 2)
            lineTo(end, y - h / 2)
            lineTo(end - tip, y)
            lineTo(end, y + h / 2)
            lineTo(0f, y + h / 2)
            close()
        }, Look.Ink)
        val text = measurer.measure("${here + 1}", if (here < 999) Look.Number.copy(color = Look.Paper) else Look.Number.copy(color = Look.Paper, fontSize = Look.Note.fontSize), softWrap = false, maxLines = 1)
        drawText(text, topLeft = Offset(((end - tip - text.size.width) / 2).coerceAtLeast(0f), y - text.size.height / 2f))
    }
}

/** Where each sheet lies. Few sheets lie apart, as much as a finger needs; many are pressed into the height there is. */
private class Pile(density: Density, height: Float, private val count: Int) {
    private val room = with(density) { 20.dp.toPx() }
    val bottom = height - with(density) { 44.dp.toPx() }
    private val pitch = minOf((bottom - room) / count, with(density) { 36.dp.toPx() })
    val top = bottom - pitch * count

    fun y(page: Int) = top + pitch * (page + .5f)

    fun page(y: Float) = floor((y - top) / pitch).toInt().coerceIn(0, count - 1)
}

private fun DrawScope.sheets(pile: Pile, left: Float, right: Float, here: Int) {
    // Lines closer than this melt into a gray on the panel
    val gap = 5f
    val lines = floor((pile.bottom - pile.top) / gap).toInt()
    val pages = pile.page(pile.bottom) + 1
    val n = minOf(lines, pages)
    for (i in 0 until n) {
        val page = if (n == pages) i else (i.toLong() * pages / n).toInt()
        val y = if (n == pages) pile.y(page) else pile.top + (pile.bottom - pile.top) * (i + .5f) / n
        // Sheets are never perfectly even. The same sheet always lies in the same way
        val a = (i * 2654435761L ushr 7 and 7).toFloat()
        val b = (i * 2246822519L ushr 9 and 7).toFloat()
        drawLine(if (page <= here) Look.Ink else Look.Unread, Offset(left + a * .5f, y.roundToInt() + .5f), Offset(right - b, y.roundToInt() + .5f), if (n < 60) 3f else 2f)
    }
}
