package org.booxaosp.carta.page

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import android.view.View
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import org.booxaosp.carta.data.Mark
import org.booxaosp.carta.data.Sheet
import org.booxaosp.carta.data.Stroke
import org.booxaosp.carta.data.Style
import kotlin.math.abs
import kotlin.math.hypot

sealed interface Tool {
    /** Width in points of an A4 page. */
    data class Pen(val width: Float) : Tool
    data object Marker : Tool
    data object Eraser : Tool
    data object Lasso : Tool
}

/**
 * The page, or two of them side by side when the tablet lies on its long side. The pen writes, marks or erases; the
 * finger turns and enlarges. Whatever the finger does is drawn once, when it is lifted: the panel cannot follow it.
 */
@SuppressLint("ViewConstructor")
class PageView(context: Context, private val worker: CoroutineDispatcher) : View(context) {
    interface Listener {
        fun onPage(page: Int)
        fun onEdited()
        fun onMark(page: Int, mark: Mark)
        fun onSelected(count: Int)
        fun onFailure(e: Exception)
    }

    /** Where a page goes. Two pages lean on the line between them: 1 to the right of their place, -1 to the left. */
    private class Slot(val page: Int, val area: Rect, val lean: Int = 0)

    /** A page ready to be shown. */
    private class Ready(val look: String, val lean: Int, val page: Int, val matrix: Matrix, val back: Matrix, val picture: Bitmap, val ink: Bitmap, val key: String, val sheet: Sheet, var marks: List<Pair<Mark, List<RectF>>>, val found: List<RectF>)

    lateinit var listener: Listener
    private var scope: CoroutineScope? = null
    private var book: Book? = null
    private var page = 0
    private var slots = emptyList<Slot>()
    private var shown = emptyList<Ready>()
    private var ahead = emptyList<Ready>()
    private var job: Job? = null
    private var zoom = 1f
    private var panX = 0f
    private var panY = 0f
    private var wanted = ""

    var tool: Tool = Tool.Pen(1.15f)
        set(value) {
            field = value
            drop()
            armInk()
        }
    var style = Style.UNDERLINE

    /** From 0, as the page is, to 4. */
    var contrast = 0
        set(value) {
            if (field == value) return
            field = value
            refresh()
        }

    private val density = resources.displayMetrics.density
    private val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.BLACK
    }
    private val erasePaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
    private val markPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val greyPaint = Paint().apply {
        color = Color.rgb(Grays.code(12), Grays.code(12), Grays.code(12))
        blendMode = BlendMode.DARKEN
    }
    private val dashPaint = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        pathEffect = DashPathEffect(floatArrayOf(10f, 8f), 0f)
    }

    // Life

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        scope = MainScope()
        if (width > 0) lay()
    }

    override fun onDetachedFromWindow() {
        scope?.cancel()
        scope = null
        LiveInk.stop()
        super.onDetachedFromWindow()
    }

    override fun onWindowFocusChanged(focused: Boolean) {
        super.onWindowFocusChanged(focused)
        if (focused) armInk() else LiveInk.stop()
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        // The stroke that turns the page from the right side is ours, not the one to go back
        systemGestureExclusionRects = listOf(Rect(w - (170 * density).toInt(), 0, w, h))
        lay()
    }

    fun open(book: Book, page: Int) {
        this.book = book
        this.page = page
        zoom = 1f
        version++
        lay()
    }

    /** Draws everything again: the text looked for, the paper or the pages have changed. */
    fun refresh(page: Int = this.page, find: String = wanted) {
        this.page = page
        wanted = find
        ahead = emptyList()
        version++
        lay()
    }

    private var version = 0

    /** Where the documents draw, one page at a time, before the grays are chosen. Only for the worker. */
    private var colors: Bitmap? = null

    /** Two pages drawn with the same one are the same picture. */
    private val look get() = "$zoom/$version"

    private val spread get() = width > height && zoom == 1f && book?.upright == true

    fun go(to: Int) {
        val count = book?.doc?.count ?: return
        val p = to.coerceIn(0, count - 1)
        if (p == page && shown.isNotEmpty()) return
        page = p
        panY = 0f
        lay()
    }

    fun turn(forward: Boolean) {
        if (zoom > 1f && scroll(if (forward) 1 else -1)) return
        val b = book ?: return
        val (first, last) = if (spread) b.pair(page) else page to page
        val to = if (forward) last + 1 else first - 1
        if (to !in 0 until b.doc.count) return
        page = to
        if (zoom > 1f) panY = if (forward) 0f else Float.MAX_VALUE
        lay()
    }

    /** Within an enlarged page, a screen at a time, leaving a line of what was there. */
    private fun scroll(direction: Int): Boolean {
        val r = shown.firstOrNull() ?: return false
        val tall = r.matrix.mapRadius(1f) * (book?.doc?.size(r.page)?.y ?: return false)
        val limit = maxOf(0f, tall - height)
        val to = (panY + direction * height * .9f).coerceIn(0f, limit)
        if (abs(to - panY) < 8) return false
        panY = to
        lay()
        return true
    }

    // Layout and drawing

    private fun lay() {
        val b = book ?: return
        val s = scope ?: return
        if (width == 0 || height == 0) return
        slots = if (spread) {
            val (first, second) = b.pair(page)
            listOf(Slot(first, Rect(0, 0, width / 2, height), 1), Slot(second, Rect(width / 2, 0, width / 2 * 2, height), -1)).filter { it.page in 0 until b.doc.count }
        } else listOf(Slot(page, Rect(0, 0, width, height)))
        drop()
        val now = slots
        job?.cancel()
        listener.onPage(if (now.any { it.page == page }) page else now.first().page)
        val kept = (shown + ahead).filter { zoom == 1f && it.look == look && it.picture.width == now.first().area.width() && it.picture.height == height }
        job = s.launch {
            try {
                val fresh = withContext(worker) { now.map { slot -> ensureActive(); kept.firstOrNull { it.page == slot.page && it.lean == slot.lean } ?: prepare(b, slot.page, slot.area, slot.lean) } }
                shown = fresh
                armInk()
                invalidate()
                if (zoom == 1f) {
                    val step = now.size
                    val side = { p: Int -> if (step == 1 && slots.first().lean == 0) 0 else if (b.pair(p).first == p) 1 else -1 }
                    ahead = withContext(worker) {
                        (if (step == 1) listOf(now.last().page + 1, now.first().page - 1) else listOf(now.last().page + 1, now.last().page + 2, now.first().page - 1, now.first().page - 2)).filter { it in 0 until b.doc.count }
                            .map { p -> ensureActive(); kept.firstOrNull { it.page == p && it.lean == side(p) } ?: prepare(b, p, now.first().area, side(p)) }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Carta", "Page not drawn", e)
                listener.onFailure(e)
            }
        }
    }

    private fun prepare(b: Book, page: Int, area: Rect, lean: Int): Ready {
        val began = SystemClock.uptimeMillis()
        val size = b.doc.size(page)
        val fit = minOf(area.width() / size.x, area.height() / size.y)
        val scale = fit * zoom
        val w = size.x * scale
        val h = size.y * scale
        val x = if (w <= area.width()) (area.width() - w) * (1 + lean) / 2 else -panX.coerceIn(0f, w - area.width())
        val y = if (h <= area.height()) (area.height() - h) / 2 else -panY.coerceIn(0f, h - area.height())
        if (zoom > 1f) post {
            panX = maxOf(0f, -x)
            panY = maxOf(0f, -y)
        }
        val matrix = Matrix().apply {
            setScale(scale, scale)
            postTranslate(x, y)
        }
        val colors = colors?.takeIf { it.width == area.width() && it.height == area.height() }
            ?: Bitmap.createBitmap(area.width(), area.height(), Bitmap.Config.ARGB_8888).also { colors = it }
        colors.eraseColor(Color.WHITE)
        b.doc.draw(page, colors, matrix)
        val drawn = SystemClock.uptimeMillis()
        val picture = Grays.of(colors, contrast)
        val sheet = b.sheet(page)
        val ink = Bitmap.createBitmap(area.width(), area.height(), Bitmap.Config.ALPHA_8)
        Canvas(ink).run {
            concat(matrix)
            val paint = Paint(inkPaint)
            sheet.strokes.forEach { it.draw(this, paint) }
        }
        val found = if (wanted.isBlank()) emptyList() else b.doc.search(page, wanted)
        Log.d("Carta", "Page ${page + 1} drawn in ${drawn - began} ms, grays in ${SystemClock.uptimeMillis() - drawn}")
        return Ready(look, lean, page, matrix, Matrix().also { matrix.invert(it) }, picture, ink, b.key(page), sheet, b.marks(page, sheet), found)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.clipRect(0, 0, width, height)
        canvas.drawColor(Color.WHITE)
        shown.forEachIndexed { i, r ->
            val area = slots.firstOrNull { it.page == r.page }?.area ?: return@forEachIndexed
            canvas.save()
            canvas.clipRect(area)
            canvas.translate(area.left.toFloat(), area.top.toFloat())
            canvas.drawBitmap(r.picture, 0f, 0f, inkPaint)
            r.found.forEach { drawFrame(canvas, r, it) }
            r.marks.forEach { (m, lines) -> lines.forEach { drawMark(canvas, m.style, r, it) } }
            canvas.drawBitmap(r.ink, 0f, 0f, inkPaint)
            canvas.restore()
            if (i > 0) canvas.drawLine(area.left.toFloat(), 0f, area.left.toFloat(), height.toFloat(), inkPaint.apply { strokeWidth = 2f })
        }
        val r = active ?: return
        val area = area(r)
        canvas.save()
        canvas.translate(area.left.toFloat(), area.top.toFloat())
        if (!LiveInk.available && !erasing && trailSize >= 6) {
            inkPaint.strokeWidth = 3f
            for (k in 0 until trailSize - 5 step 3) canvas.drawLine(trail[k], trail[k + 1], trail[k + 3], trail[k + 4], inkPaint)
        }
        frame?.let { canvas.drawRect(it, dashPaint) }
        canvas.restore()
    }

    private val box = RectF()

    private fun drawFrame(canvas: Canvas, r: Ready, line: RectF) {
        r.matrix.mapRect(box, line)
        box.inset(-4f, -2f)
        markPaint.strokeWidth = 3f
        markPaint.pathEffect = null
        canvas.drawRect(box, markPaint)
    }

    private fun drawMark(canvas: Canvas, style: Style, r: Ready, line: RectF) {
        r.matrix.mapRect(box, line)
        val y = box.bottom + 1.5f * density
        markPaint.strokeWidth = 2.2f * density
        markPaint.pathEffect = null
        when (style) {
            Style.GREY -> canvas.drawRect(box, greyPaint)
            Style.UNDERLINE -> canvas.drawLine(box.left, y, box.right, y, markPaint)
            Style.DOUBLE -> {
                markPaint.strokeWidth = 1.5f * density
                canvas.drawLine(box.left, y, box.right, y, markPaint)
                canvas.drawLine(box.left, y + 3.5f * density, box.right, y + 3.5f * density, markPaint)
            }
            Style.DASHED -> {
                markPaint.pathEffect = DashPathEffect(floatArrayOf(7 * density, 4 * density), 0f)
                canvas.drawLine(box.left, y, box.right, y, markPaint)
            }
            Style.WAVE -> {
                markPaint.strokeWidth = 1.7f * density
                val step = 4.5f * density
                val path = Path().apply { moveTo(box.left, y + density) }
                var x = box.left
                var up = true
                while (x < box.right) {
                    path.rQuadTo(step / 2, if (up) -step * .8f else step * .8f, step, 0f)
                    x += step
                    up = !up
                }
                canvas.save()
                canvas.clipRect(box.left, y - 6 * density, box.right, y + 8 * density)
                canvas.drawPath(path, markPaint)
                canvas.restore()
            }
        }
    }

    // Edits

    private fun redraw(r: Ready, area: RectF? = null) {
        val part = RectF(0f, 0f, r.ink.width.toFloat(), r.ink.height.toFloat())
        if (area != null) {
            r.matrix.mapRect(box, area)
            box.inset(-3f, -3f)
            if (!part.intersect(box)) return
        }
        Canvas(r.ink).run {
            clipRect(part)
            drawRect(part, erasePaint)
            concat(r.matrix)
            val near = area?.let { RectF(it) }
            r.sheet.strokes.forEach { if (near == null || RectF.intersects(it.bounds, near)) it.draw(this, inkPaint) }
        }
    }

    private fun commit(r: Ready, edit: Edit) {
        val b = book ?: return
        b.apply(r.sheet, edit)
        settle(b, edit)
    }

    /** Shows what an edit has changed, with one redraw of the smallest part. */
    private fun settle(b: Book, edit: Edit) {
        // The sheets of the next pages may be the same one, in a book cut in chapters
        ahead = ahead.filter { it.key != edit.key }
        for (r in shown) if (r.key == edit.key) {
            if (edit.gone.isEmpty() && edit.added.isNotEmpty()) Canvas(r.ink).run {
                concat(r.matrix)
                edit.added.forEach { it.draw(this, inkPaint) }
            } else if (edit.gone.isNotEmpty()) redraw(r, RectF().apply { (edit.gone + edit.added).forEach { union(it.bounds) } })
            if (edit.lost.isNotEmpty() || edit.marked.isNotEmpty()) r.marks = b.marks(r.page, r.sheet)
        }
        invalidate()
        listener.onEdited()
    }

    fun undo() = step { b, sheets -> b.undo(sheets) }

    fun redo() = step { b, sheets -> b.redo(sheets) }

    private fun step(move: (Book, (String) -> Sheet) -> Edit?) {
        val b = book ?: return
        drop()
        val edit = move(b) { key -> (shown + ahead).firstOrNull { it.key == key }?.sheet ?: b.binder.sheet(key) } ?: return
        if (shown.any { it.key == edit.key }) settle(b, edit) else {
            ahead = emptyList()
            val at = b.doc.pageOf(edit.key.removePrefix("chapter-"))
            listener.onEdited()
            go(at)
        }
    }

    fun change(mark: Mark, style: Style?) {
        val r = shown.firstOrNull { mark in it.sheet.marks } ?: return
        commit(r, Edit(r.key, lost = listOf(mark), marked = listOfNotNull(style?.let { Mark(it, mark.start, mark.end, mark.text, mark.lines) })))
    }

    // The pen

    private var active: Ready? = null
    private var trail = FloatArray(0)
    private var trailSize = 0
    private var erasing = false
    private var rubbed = ArrayList<Stroke>()
    private var unmarked = ArrayList<Mark>()
    private var penAt = 0L

    // What the lasso holds
    private var held = emptyList<Stroke>()
    private var frame: RectF? = null
    private var grip: PointF? = null

    private fun area(r: Ready) = slots.getOrNull(shown.indexOf(r))?.area ?: Rect(0, 0, width, height)

    private fun armInk() {
        val r = shown.firstOrNull()
        val t = tool
        if (r == null || !hasWindowFocus() || t == Tool.Eraser || frame != null || t is Tool.Pen && book?.writable != true) return LiveInk.stop()
        val areas = slots.flatMap { listOf(it.area.left, it.area.top, it.area.right, it.area.bottom) }.toIntArray()
        LiveInk.start(this, areas, if (t is Tool.Pen) r.matrix.mapRadius(t.width) else 3f, t !is Tool.Pen)
    }

    private fun drop() {
        held = emptyList()
        grip = null
        if (frame != null) {
            frame = null
            invalidate()
            armInk()
            if (::listener.isInitialized) listener.onSelected(0)
        }
    }

    fun deleteHeld() {
        val r = active ?: return
        val what = held
        drop()
        if (what.isNotEmpty()) commit(r, Edit(r.key, gone = what))
    }

    fun copyHeld() {
        val r = active ?: return
        if (held.isEmpty()) return
        val copy = held.map { it.moved(12f, 12f) }
        commit(r, Edit(r.key, added = copy))
        hold(r, copy)
    }

    private fun hold(r: Ready, what: List<Stroke>) {
        held = what
        frame = if (what.isEmpty()) null else RectF().apply {
            what.forEach { union(it.bounds) }
            r.matrix.mapRect(this)
            inset(-10f, -10f)
        }
        armInk()
        invalidate()
        listener.onSelected(what.size)
    }

    override fun onHoverEvent(event: MotionEvent): Boolean {
        if (event.getToolType(0) != MotionEvent.TOOL_TYPE_FINGER) penAt = SystemClock.uptimeMillis()
        return super.onHoverEvent(event)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val pen = (0 until e.pointerCount).firstOrNull { e.getToolType(it) == MotionEvent.TOOL_TYPE_STYLUS || e.getToolType(it) == MotionEvent.TOOL_TYPE_ERASER }
        if (pen != null) {
            penAt = SystemClock.uptimeMillis()
            cancelFinger()
            onPen(e, pen)
        } else onFinger(e)
        return true
    }

    private fun onPen(e: MotionEvent, i: Int) {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (e.actionIndex != i) return
                requestUnbufferedDispatch(e)
                val at = slots.indexOfFirst { it.area.contains(e.getX(i).toInt(), e.getY(i).toInt()) }
                val r = shown.getOrNull(at) ?: return
                erasing = tool == Tool.Eraser || e.getToolType(i) == MotionEvent.TOOL_TYPE_ERASER || e.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY != 0
                val f = frame
                val x = e.getX(i) - slots[at].area.left
                val y = e.getY(i) - slots[at].area.top
                grip = if (f != null && active === r && f.contains(x, y)) PointF(x, y) else null
                if (grip == null) drop()
                active = r
                trailSize = 0
                rubbed.clear()
                unmarked.clear()
                add(r, x, y, e.getPressure(i))
            }
            MotionEvent.ACTION_MOVE -> {
                val r = active ?: return
                if (trailSize == 0) return
                val area = area(r)
                for (h in 0 until e.historySize) add(r, e.getHistoricalX(i, h) - area.left, e.getHistoricalY(i, h) - area.top, e.getHistoricalPressure(i, h))
                add(r, e.getX(i) - area.left, e.getY(i) - area.top, e.getPressure(i))
                if (!LiveInk.available && !erasing) invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                if (e.actionIndex != i) return
                val r = active ?: return
                if (trailSize > 0) finish(r)
                trailSize = 0
                trail = FloatArray(0)
            }
            MotionEvent.ACTION_CANCEL -> {
                trailSize = 0
                trail = FloatArray(0)
                invalidate()
            }
        }
    }

    private fun add(r: Ready, x: Float, y: Float, pressure: Float) {
        val n = trailSize
        if (n >= 3 && x == trail[n - 3] && y == trail[n - 2]) return
        if (n + 3 > trail.size) trail = trail.copyOf(maxOf(768, trail.size * 2))
        trail[n] = x
        trail[n + 1] = y
        trail[n + 2] = pressure.coerceIn(0f, 1f)
        trailSize = n + 3
        if (erasing) rub(r)
    }

    private fun rub(r: Ready) {
        val n = trailSize
        val p = floatArrayOf(trail[maxOf(0, n - 6)], trail[maxOf(1, n - 5)], trail[n - 3], trail[n - 2])
        r.back.mapPoints(p)
        val reach = r.back.mapRadius(5 * density)
        r.sheet.strokes.forEach { if (it !in rubbed && it.touches(p[0], p[1], p[2], p[3], reach)) rubbed += it }
        r.marks.forEach { (m, lines) ->
            if (m !in unmarked && lines.any { l -> p[2] in l.left - reach..l.right + reach && p[3] in l.top..l.bottom + 2 * reach }) unmarked += m
        }
    }

    private fun finish(r: Ready) {
        val b = book ?: return
        val from = grip
        val points = trail.copyOf(trailSize)
        when {
            erasing -> if (rubbed.isNotEmpty() || unmarked.isNotEmpty()) commit(r, Edit(r.key, gone = rubbed.toList(), lost = unmarked.toList()))
            from != null -> {
                val scale = r.back.mapRadius(1f)
                val dx = (points[points.size - 3] - from.x) * scale
                val dy = (points[points.size - 2] - from.y) * scale
                grip = null
                if (hypot(dx, dy) > 2) {
                    val moved = held.map { it.moved(dx, dy) }
                    commit(r, Edit(r.key, gone = held, added = moved))
                    hold(r, moved)
                }
            }
            tool is Tool.Pen -> if (b.writable) {
                val xy = FloatArray(points.size)
                val pair = FloatArray(2)
                for (k in points.indices step 3) {
                    pair[0] = points[k]
                    pair[1] = points[k + 1]
                    r.back.mapPoints(pair)
                    xy[k] = pair[0]
                    xy[k + 1] = pair[1]
                    xy[k + 2] = points[k + 2]
                }
                commit(r, Edit(r.key, added = listOf(Stroke((tool as Tool.Pen).width, xy))))
            }
            tool == Tool.Lasso -> {
                val shape = FloatArray(points.size / 3 * 2) { points[it / 2 * 3 + it % 2] }
                r.back.mapPoints(shape)
                hold(r, r.sheet.strokes.filter { it.inside(shape) })
            }
            tool == Tool.Marker -> mark(b, r, points)
        }
        if (!LiveInk.available) invalidate()
    }

    /** From where the pen went down to where it was lifted, snapped to the words. A tap marks nothing. */
    private fun mark(b: Book, r: Ready, p: FloatArray) {
        val n = p.size
        if (hypot(p[n - 3] - p[0], p[n - 2] - p[1]) < 12 * density) return
        // One draws under the words, not over them: look a little above the line of the pen
        val lift = 5 * density
        val ends = floatArrayOf(p[0], p[1] - lift, p[n - 3], p[n - 2] - lift)
        r.back.mapPoints(ends)
        val kind = style
        scope?.launch {
            val found = withContext(worker) {
                runCatching { b.doc.passage(r.page, PointF(ends[0], ends[1]), PointF(ends[2], ends[3])) }.getOrNull()
            } ?: return@launch
            // The same passage again changes its style, it does not add a second line
            val old = r.sheet.marks.filter { it.start < found.end && found.start < it.end && it.start >= found.start && it.end <= found.end }
            commit(r, Edit(r.key, lost = old, marked = listOf(Mark(kind, found.start, found.end, found.text, found.lines))))
        }
    }

    // The finger

    private var fingerDown: PointF? = null
    private var pinch = 0f
    private var pinched = 1f
    private var middle = PointF()

    private fun cancelFinger() {
        fingerDown = null
        pinch = 0f
    }

    private fun span(e: MotionEvent) = hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1))

    private fun onFinger(e: MotionEvent) {
        val palm = SystemClock.uptimeMillis() - penAt < PALM_MS
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                fingerDown = if (palm) null else PointF(e.x, e.y)
                pinch = 0f
                pinched = 1f
            }
            MotionEvent.ACTION_POINTER_DOWN -> if (fingerDown != null && e.pointerCount == 2) {
                pinch = maxOf(1f, span(e))
                middle.set((e.getX(0) + e.getX(1)) / 2, (e.getY(0) + e.getY(1)) / 2)
            } else cancelFinger()
            MotionEvent.ACTION_MOVE -> if (pinch > 0 && e.pointerCount == 2) pinched = span(e) / pinch
            MotionEvent.ACTION_UP -> {
                val from = fingerDown
                val was = pinch
                cancelFinger()
                if (from == null || palm) return
                if (was > 0) enlarge(zoom * pinched, middle) else stroke(from, e)
            }
            MotionEvent.ACTION_CANCEL -> cancelFinger()
        }
    }

    private fun stroke(from: PointF, e: MotionEvent) {
        val dx = e.x - from.x
        val dy = e.y - from.y
        if (maxOf(abs(dx), abs(dy)) < 12 * density) {
            performClick()
            return tap(e.x, e.y)
        }
        if (zoom > 1f) {
            panX -= dx
            panY -= dy
            return lay()
        }
        if (abs(dx) > 40 * density && abs(dx) > abs(dy)) {
            val side = side(from.x)
            if (side > 0 && dx < 0) turn(true) else if (side < 0 && dx > 0) turn(false)
        }
    }

    /** Only the two sides turn the page, so that the middle can be touched and leaned on: -1 left, 1 right, 0 the middle. */
    private fun side(x: Float): Int {
        val edge = minOf(width * .14f, 170 * density)
        return if (x < edge) -1 else if (x > width - edge) 1 else 0
    }

    private fun enlarge(to: Float, around: PointF) {
        val z = if (to < 1.12f) 1f else to.coerceAtMost(5f)
        if (z == zoom) return
        val at = slots.indexOfFirst { it.area.contains(around.x.toInt(), around.y.toInt()) }.coerceAtLeast(0)
        val r = shown.getOrNull(at) ?: return
        val p = floatArrayOf(around.x - slots[at].area.left, around.y - slots[at].area.top)
        r.back.mapPoints(p)
        page = r.page
        zoom = z
        val size = book?.doc?.size(page) ?: return
        val scale = minOf(width / size.x, height / size.y) * z
        panX = maxOf(0f, p[0] * scale - around.x)
        panY = maxOf(0f, p[1] * scale - around.y)
        lay()
    }

    private fun tap(x: Float, y: Float) {
        val b = book ?: return
        val at = slots.indexOfFirst { it.area.contains(x.toInt(), y.toInt()) }
        val r = shown.getOrNull(at)
        if (r != null) {
            val p = floatArrayOf(x - slots[at].area.left, y - slots[at].area.top)
            r.back.mapPoints(p)
            r.marks.firstOrNull { (_, lines) -> lines.any { it.contains(p[0], p[1]) } }?.let { return listener.onMark(r.page, it.first) }
            scope?.launch {
                val to = withContext(worker) { runCatching { b.doc.link(r.page, PointF(p[0], p[1])) }.getOrNull() }
                if (to != null) go(to) else side(x).let { if (it != 0) turn(it > 0) }
            }
        }
    }

    override fun performClick(): Boolean = super.performClick()

    private companion object {
        /** After the pen has been near, a touch is the hand that holds it. */
        const val PALM_MS = 500
    }
}
