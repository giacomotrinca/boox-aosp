package org.booxaosp.carta.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** A touch without waves: the panel would show them when the finger is already gone. */
@Composable
fun Modifier.touch(label: String? = null, enabled: Boolean = true, onClick: () -> Unit): Modifier =
    clickable(remember { MutableInteractionSource() }, null, enabled, label, Role.Button, onClick)

@Composable
fun Modifier.choice(on: Boolean, onClick: () -> Unit): Modifier =
    selectable(on, remember { MutableInteractionSource() }, null, true, Role.RadioButton, onClick)

@Composable
fun Words(text: String, style: TextStyle = Look.Body, modifier: Modifier = Modifier, lines: Int = 1) =
    BasicText(text, modifier, style, maxLines = lines, overflow = TextOverflow.Ellipsis)

/** The black notch: here one is, this is chosen. The same on the ruler, on a tool and on a row. */
fun Modifier.notch(on: Boolean, side: Notch = Notch.LEFT): Modifier = if (!on) this else drawBehind {
    val a = 11.dp.toPx()
    val b = 18.dp.toPx()
    drawPath(Path().apply {
        if (side == Notch.LEFT) {
            moveTo(b, size.height / 2)
            lineTo(0f, size.height / 2 - a)
            lineTo(0f, size.height / 2 + a)
        } else {
            moveTo(size.width / 2, size.height - b)
            lineTo(size.width / 2 - a, size.height)
            lineTo(size.width / 2 + a, size.height)
        }
        close()
    }, Look.Ink)
}

enum class Notch { LEFT, BELOW }

private fun DrawScope.stroke(a: Offset, b: Offset) = drawLine(Look.Ink, a, b, Look.Line.toPx())

@Composable
fun Glyph(icon: ImageVector, modifier: Modifier = Modifier) = Image(icon, null, modifier.size(Look.Icon))

/** One place on the strip. */
@Composable
fun Tool(label: String, on: Boolean = false, enabled: Boolean = true, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.size(Look.Strip).notch(on).semantics { contentDescription = label }.touch(null, enabled, onClick),
        Alignment.Center,
    ) { if (enabled) content() }
}

/** The free strip beside the page. All commands are here, and nowhere else. */
@Composable
fun Strip(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Column(
    modifier.width(Look.Strip).fillMaxHeight().background(Look.Paper).drawBehind {
        val x = size.width - Look.Line.toPx() / 2
        stroke(Offset(x, 0f), Offset(x, size.height))
    }.padding(vertical = 8.dp),
    horizontalAlignment = Alignment.CenterHorizontally, content = content,
)

/**
 * A scale that stands still and a notch that moves along it: only the notch is redrawn, and nothing black grows or
 * shrinks to leave its ghost. Steps go from 0 to count - 1. The value is given when the finger is lifted, or at each
 * step with [live].
 */
@Composable
fun Ruler(
    at: Int, count: Int, label: String, modifier: Modifier = Modifier, vertical: Boolean = false, live: Boolean = false,
    ticks: Collection<Float> = emptyList(), onMove: (Int) -> Unit = {}, onSet: (Int) -> Unit,
) {
    var held by remember { mutableIntStateOf(-1) }
    val last by rememberUpdatedState(maxOf(1, count - 1))
    val set by rememberUpdatedState(onSet)
    val move by rememberUpdatedState(onMove)
    Canvas(
        modifier.systemGestureExclusion().semantics {
            contentDescription = label
            progressBarRangeInfo = ProgressBarRangeInfo(at.toFloat(), 0f..last.toFloat(), maxOf(0, count - 2))
            setProgress { set(it.roundToInt().coerceIn(0, last)); true }
        }.pointerInput(vertical) {
            awaitEachGesture {
                fun step(p: Offset): Int {
                    val pad = PAD.toPx()
                    val f = if (vertical) (p.y - pad) / (size.height - 2 * pad) else (p.x - pad) / (size.width - 2 * pad)
                    return (f * last).roundToInt().coerceIn(0, last)
                }
                val down = awaitFirstDown()
                down.consume()
                held = step(down.position)
                move(held)
                if (live) set(held)
                while (true) {
                    val e = awaitPointerEvent()
                    val c = e.changes.firstOrNull { it.id == down.id } ?: break
                    c.consume()
                    if (!c.pressed) {
                        set(held)
                        break
                    }
                    val s = step(c.position)
                    if (s != held) {
                        held = s
                        move(s)
                        if (live) set(s)
                    }
                }
                held = -1
                move(-1)
            }
        },
    ) {
        val pad = PAD.toPx()
        val long = (if (vertical) size.height else size.width) - 2 * pad
        val base = if (vertical) size.width * .3f else size.height * .5f
        fun point(along: Float, across: Float) = if (vertical) Offset(base + across, pad + along) else Offset(pad + along, base - across)
        stroke(point(0f, 0f), point(long, 0f))
        val n = if (count in 2..41) count - 1 else 20
        val big = if (n % 5 == 0) 5 else if (n % 4 == 0) 4 else n
        for (i in 0..n) stroke(point(long * i / n, 0f), point(long * i / n, (if (i % big == 0) 16 else 9).dp.toPx()))
        ticks.forEach { stroke(point(long * it, 23.dp.toPx()), point(long * it, 38.dp.toPx())) }
        val f = (if (held >= 0) held else at).coerceIn(0, last).toFloat() / last
        val a = 12.dp.toPx()
        val b = 22.dp.toPx()
        drawPath(Path().apply {
            point(long * f, -1f).let { moveTo(it.x, it.y) }
            point(long * f - a, -b).let { lineTo(it.x, it.y) }
            point(long * f + a, -b).let { lineTo(it.x, it.y) }
            close()
        }, Look.Ink)
    }
}

private val PAD = 16.dp

/** A box that opens beside the command that asked for it. Nothing behind it is darkened. */
@Composable
fun Panel(onDismiss: () -> Unit, modifier: Modifier = Modifier, top: Dp = 0.dp, width: Dp = 560.dp, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxHeight().fillMaxWidth().touch(onClick = onDismiss)) {
        Column(
            modifier.padding(top = top).width(width).background(Look.Paper).border(Look.Line, Look.Ink).touch { }.padding(Look.Line),
            content = content,
        )
    }
}

@Composable
fun Rule(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(Look.Line).background(Look.Ink))

/** A row of a panel: a word, and what it stands for. */
@Composable
fun Entry(text: String, on: Boolean = false, enabled: Boolean = true, onClick: () -> Unit, more: (@Composable () -> Unit)? = null) = Row(
    Modifier.fillMaxWidth().heightIn(min = 72.dp).notch(on).then(if (more != null) Modifier.choice(on, onClick) else Modifier.touch(enabled = enabled, onClick = onClick)).padding(horizontal = 32.dp, vertical = 12.dp),
    Arrangement.spacedBy(28.dp), Alignment.CenterVertically,
) {
    Words(text, if (on) Look.Strong else if (enabled) Look.Body else Look.Note, if (more != null) Modifier.weight(1f) else Modifier.fillMaxWidth())
    more?.invoke()
}

@Composable
fun Heading(text: String) = Words(text, Look.Strong, Modifier.padding(start = 32.dp, top = 24.dp, end = 32.dp, bottom = 8.dp))

/** A command written in a frame. */
@Composable
fun Command(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Box(modifier.heightIn(min = 60.dp).border(Look.Line, Look.Ink).touch(onClick = onClick).padding(28.dp, 16.dp), Alignment.Center) { Words(text) }

/** A line to write on. The cursor is ours and stands still: each blink would send the page to the panel. */
@Composable
fun Field(value: String, hint: String, modifier: Modifier = Modifier, action: ImeAction = ImeAction.Done, onChange: (String) -> Unit, onDone: () -> Unit) {
    val focus = remember { FocusRequester() }
    var text by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Box(modifier.heightIn(min = 60.dp).drawBehind { stroke(Offset(0f, size.height), Offset(size.width, size.height)) }, Alignment.CenterStart) {
        if (text.text.isEmpty()) Words(hint, Look.Note)
        BasicTextField(
            text, { text = it; onChange(it.text) },
            Modifier.fillMaxWidth().focusRequester(focus).drawBehind {
                val at = layout?.takeIf { text.selection.collapsed && text.selection.end <= it.layoutInput.text.length }?.getCursorRect(text.selection.end)
                if (at != null) stroke(at.topCenter, at.bottomCenter)
            },
            textStyle = Look.Body, singleLine = true, cursorBrush = SolidColor(Color.Transparent), onTextLayout = { layout = it },
            keyboardOptions = KeyboardOptions(imeAction = action), keyboardActions = KeyboardActions { onDone() },
        )
    }
}
