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
import org.booxaosp.carta.data.Shapes
import org.booxaosp.carta.data.Sheet
import org.booxaosp.carta.data.Stroke
import org.booxaosp.carta.data.Style
import java.util.concurrent.ConcurrentHashMap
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
        /** [last] is the last page in sight, [rest] how much of a comic that goes down is still below the screen, else null. */
        fun onPage(page: Int, last: Int, rest: Float?)
        /** A link was touched. */
        fun onLink(to: Int)

        /** One goes on where there is nothing more, or back from the beginning. */
        fun onEnd(forward: Boolean)
        fun onEdited()
        fun onMark(page: Int, mark: Mark)
        fun onSelected(count: Int)
        fun onFailure(e: Exception)
    }

    /** Where a page goes. Two pages lean on the line between them: 1 to the right of their place, -1 to the left. */
    private class Slot(val page: Int, val area: Rect, val lean: Int = 0, val top: Float = 0f)

    /** A page ready to be shown. */
    private class Ready(val look: String, val lean: Int, val top: Float, val page: Int, val matrix: Matrix, val back: Matrix, val picture: Bitmap, val ink: Bitmap, val key: String, val sheet: Sheet, var marks: List<Pair<Mark, List<RectF>>>, val found: List<RectF>)

    lateinit var listener: Listener
    private var scope: CoroutineScope? = null
    var book: Book? = null
        private set
    private var page = 0
    private var slots = emptyList<Slot>()
    private var shown = emptyList<Ready>()
    private var ahead = emptyList<Ready>()
    private var job: Job? = null

    /** The sheets written on while the next pages were being prepared: those may have the old ink. */
    private val touched = HashSet<String>()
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

    /** Only comics go another way than to the right. */
    var way = Way.RIGHT
        set(value) {
            if (field == value) return
            field = value
            zoom = 1f
            panY = 0f
            measured = -1
            refresh()
        }

    private val density = resources.displayMetrics.density
    private val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.BLACK
    }
    /** Where the pen last rested, and whether this line has already become a neat one. */
    private var restX = 0f
    private var restY = 0f
    private var neat = false
    private val tidy = Runnable { straighten() }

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
        removeCallbacks(tidy)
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
        if (ow > 0 && zoom == 1f) panY *= w.toFloat() / ow
        lay()
    }

    fun open(book: Book, page: Int, way: Way = Way.RIGHT, rest: Float? = null) {
        this.book = null // so that a new way does not draw the old book again
        this.way = way
        this.book = book
        this.page = page
        zoom = 1f
        panY = 0f
        resting = rest
        measured = -1
        known.clear()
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

    /** Where to go in a strip, as soon as it is known how wide the screen is. */
    private var resting: Float? = null

    /** What is still to be read of the page [measured]. */
    private var below = 0f
    private var measured = -1
    private var back = false

    /** The sizes of the pages around, for a comic that goes down: they are read by the worker, and a turn needs them. */
    private val known: MutableMap<Int, PointF> = ConcurrentHashMap()

    private suspend fun learn(b: Book, vararg pages: Int) {
        val new = pages.filter { it in 0 until b.doc.count && it !in known }
        // A page that cannot be read has no size; that it cannot be drawn is told when it is its turn
        if (new.isNotEmpty()) withContext(worker) { new.map { runCatching { b.doc.size(it) }.getOrDefault(PointF(1f, 1f)) } }.let { if (book === b) known.putAll(new.zip(it)) }
    }

    private val spread get() = way != Way.DOWN && width > height && zoom == 1f && book?.upright == true

    /** The scale at which a page fills its place: a strip that goes down is as wide as the screen. */
    private fun fit(size: PointF, area: Rect) =
        if (way == Way.DOWN && Column.isStrip(size.x, size.y, area.width(), area.height())) area.width() / size.x
        else minOf(area.width() / size.x, area.height() / size.y)

    private fun column(b: Book, zoom: Float = 1f) = Rect(0, 0, width, height).let { area -> Column(height.toFloat(), b.doc.count) { p -> known[p]?.let { it.y * fit(it, area) * zoom } ?: 1f } }

    /** Turned on its side, or enlarged, the screen holds less of the page: what was read stays read, unless one goes back. */
    private fun measure(b: Book) {
        val now = column(b, zoom).rest(Spot(page, panY))
        below = if (page == measured && !back) minOf(below, now) else now
        measured = page
        back = false
    }

    fun go(to: Int) {
        val count = book?.doc?.count ?: return
        val p = to.coerceIn(0, count - 1)
        if (p == page && shown.isNotEmpty()) return
        page = p
        panY = 0f
        measured = -1
        lay()
    }

    fun turn(forward: Boolean) {
        back = !forward
        if (zoom > 1f && scroll(if (forward) 1 else -1)) return
        val b = book ?: return
        if (way == Way.DOWN && zoom == 1f) {
            scope?.launch {
                learn(b, page - 1, page, page + 1)
                if (book !== b || way != Way.DOWN || zoom != 1f) return@launch
                val to = column(b).step(Spot(page, panY), forward) ?: return@launch listener.onEnd(forward)
                back = !forward
                page = to.page
                panY = to.top
                lay()
            }
            return
        }
        val (first, last) = if (spread) b.pair(page) else page to page
        val to = if (forward) last + 1 else first - 1
        if (to !in 0 until b.doc.count) return listener.onEnd(forward)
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
        if (way == Way.DOWN && page !in known) {
            job?.cancel()
            job = s.launch {
                learn(b, page)
                if (book === b) lay()
            }
            return
        }
        slots = if (spread) {
            val (first, second) = b.pair(page)
            val left = Rect(0, 0, width / 2, height)
            val right = Rect(width / 2, 0, width / 2 * 2, height)
            listOf(Slot(first, if (way == Way.LEFT) right else left, lean(true)), Slot(second, if (way == Way.LEFT) left else right, lean(false))).filter { it.page in 0 until b.doc.count }
        } else {
            if (zoom == 1f) panY = if (way != Way.DOWN) 0f else column(b).run { resting?.let { top(page, it) } ?: panY.coerceIn(0f, limit(page)) }
            resting = null
            listOf(Slot(page, Rect(0, 0, width, height), top = panY))
        }
        if (way == Way.DOWN) measure(b)
        touched.clear()
        drop()
        val now = slots
        job?.cancel()
        listener.onPage(if (now.any { it.page == page }) page else now.first().page, now.last().page, if (way == Way.DOWN) below else null)
        val kept = (shown + ahead).filter { zoom == 1f && it.look == look && it.picture.width == now.first().area.width() && it.picture.height == height }
        job = s.launch {
            try {
                val fresh = withContext(worker) { now.map { slot -> ensureActive(); kept.firstOrNull { it.fills(slot) } ?: prepare(b, slot) } }
                shown = fresh
                armInk()
                invalidate()
                if (zoom == 1f) {
                    val step = now.size
                    val side = { p: Int -> if (step == 1 && now.first().lean == 0) 0 else lean(b.pair(p).first == p) }
                    if (way == Way.DOWN) learn(b, page - 1, page + 1)
                    val next = withContext(worker) {
                        if (way == Way.DOWN) column(b).let { c -> listOf(true, false).mapNotNull { c.step(Spot(now.first().page, now.first().top), it) } }
                            .map { ensureActive(); Slot(it.page, now.first().area, top = it.top).let { s -> kept.firstOrNull { it.fills(s) } ?: prepare(b, s) } }
                        else (if (step == 1) listOf(now.last().page + 1, now.first().page - 1) else listOf(now.last().page + 1, now.last().page + 2, now.first().page - 1, now.first().page - 2)).filter { it in 0 until b.doc.count }
                            .map { p -> ensureActive(); Slot(p, now.first().area, side(p)).let { s -> kept.firstOrNull { it.fills(s) } ?: prepare(b, s) } }
                    }
                    ahead = next.filter { it.key !in touched }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Carta", "Page not drawn", e)
                listener.onFailure(e)
            }
        }
    }

    /** The first of two pages is on the left, unless one reads to the left: both lean on the middle. */
    private fun lean(first: Boolean) = if (first == (way != Way.LEFT)) 1 else -1

    private fun Ready.fills(s: Slot) = page == s.page && lean == s.lean && top == s.top

    private fun prepare(b: Book, slot: Slot): Ready {
        val page = slot.page
        val area = slot.area
        val lean = slot.lean
        val began = SystemClock.uptimeMillis()
        val size = b.doc.size(page)
        val scale = fit(size, area) * zoom
        val w = size.x * scale
        val h = size.y * scale
        val x = if (w <= area.width()) (area.width() - w) * (1 + lean) / 2 else -panX.coerceIn(0f, w - area.width())
        val y = if (h <= area.height()) (area.height() - h) / 2 else -slot.top.coerceIn(0f, h - area.height())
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
        return Ready(look, lean, slot.top, page, matrix, Matrix().also { matrix.invert(it) }, picture, ink, b.key(page), sheet, b.marks(page, sheet), found)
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
            if (shown.size > 1 && area.left > 0) canvas.drawLine(area.left.toFloat(), 0f, area.left.toFloat(), height.toFloat(), inkPaint.apply { strokeWidth = 2f })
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
            r.sheet.strokes.forEach { if ((near == null || RectF.intersects(it.bounds, near)) && it !in rubbed) it.draw(this, inkPaint) }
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
        touched += edit.key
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
    /** What the rubber has touched since it came down: already gone from the screen, not yet from the sheet. */
    private val rubbed = LinkedHashSet<Stroke>()
    private val unmarked = LinkedHashSet<Mark>()
    private var wiped: RectF? = null
    private var penAt = 0L

    // What the lasso holds
    private var held = emptyList<Stroke>()
    private var frame: RectF? = null
    private var grip: PointF? = null

    private fun area(r: Ready) = slots.getOrNull(shown.indexOf(r))?.area ?: Rect(0, 0, width, height)

    private fun armInk() {
        val r = shown.firstOrNull()
        val t = tool
        if (r != null && hasWindowFocus() && t == Tool.Eraser) return LiveInk.wake(this)
        if (r == null || !hasWindowFocus() || frame != null || t is Tool.Pen && book?.writable != true) return LiveInk.stop()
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
                neat = false
                restX = x
                restY = y
                wiped = null
                add(r, x, y, e.getPressure(i))
                wipe(r)
                rest(x, y, true)
            }
            MotionEvent.ACTION_MOVE -> {
                val r = active ?: return
                if (trailSize == 0) return
                val area = area(r)
                for (h in 0 until e.historySize) add(r, e.getHistoricalX(i, h) - area.left, e.getHistoricalY(i, h) - area.top, e.getHistoricalPressure(i, h))
                add(r, e.getX(i) - area.left, e.getY(i) - area.top, e.getPressure(i))
                wipe(r)
                rest(e.getX(i) - area.left, e.getY(i) - area.top, false)
                if (!LiveInk.available && !erasing) invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                if (e.actionIndex != i) return
                removeCallbacks(tidy)
                if (neat) armInk()
                neat = false
                val r = active ?: return
                if (trailSize > 0) finish(r)
                trailSize = 0
                trail = FloatArray(0)
            }
            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(tidy)
                if (neat) armInk()
                neat = false
                trailSize = 0
                trail = FloatArray(0)
                active?.let(::unwipe)
                invalidate()
            }
        }
    }

    /** The pen that stops at the end of a line, still on the paper, asks for the neat one. */
    private fun rest(x: Float, y: Float, begins: Boolean) {
        if (!begins && hypot(x - restX, y - restY) < 4 * density) return
        restX = x
        restY = y
        removeCallbacks(tidy)
        if (tool is Tool.Pen && !erasing && grip == null) postDelayed(tidy, REST)
    }

    /** Two steps, so that undoing once gives back the line of the hand. */
    private fun straighten() {
        val r = active ?: return
        val t = tool as? Tool.Pen ?: return
        if (trailSize == 0 || erasing || book?.writable != true) return
        val drawn = onPage(r, trail.copyOf(trailSize))
        val shape = Shapes.of(drawn, r.back.mapRadius(density)) ?: return
        val hand = Stroke(t.width, drawn)
        trailSize = 0
        neat = true
        LiveInk.stop() // until the pen is lifted
        commit(r, Edit(r.key, added = listOf(hand)))
        commit(r, Edit(r.key, gone = listOf(hand), added = listOf(Stroke(t.width, shape))))
    }

    /** From the points of the view to those of the page. */
    private fun onPage(r: Ready, points: FloatArray) = points.copyOf().also {
        val pair = FloatArray(2)
        for (k in it.indices step 3) {
            pair[0] = it[k]
            pair[1] = it[k + 1]
            r.back.mapPoints(pair)
            it[k] = pair[0]
            it[k + 1] = pair[1]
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
        r.sheet.strokes.forEach {
            if (it !in rubbed && it.touches(p[0], p[1], p[2], p[3], reach)) {
                rubbed += it
                wiped = (wiped ?: RectF(it.bounds)).apply { union(it.bounds) }
            }
        }
        r.marks.forEach { (m, lines) ->
            if (m !in unmarked && lines.any { l -> p[2] in l.left - reach..l.right + reach && p[3] in l.top..l.bottom + 2 * reach }) unmarked += m
        }
    }

    /** What the rubber has just touched goes from the screen at once, all that came with one event together. */
    private fun wipe(r: Ready) {
        if (!erasing) return
        val area = wiped
        val marks = r.marks.size
        if (unmarked.isNotEmpty()) r.marks = r.marks.filter { it.first !in unmarked }
        if (area != null) redraw(r, area)
        wiped = null
        if (area != null || r.marks.size != marks) invalidate()
    }

    /** The system took the pen away: nothing has been erased. */
    private fun unwipe(r: Ready) {
        if (rubbed.isEmpty() && unmarked.isEmpty()) return
        rubbed.clear()
        unmarked.clear()
        redraw(r)
        book?.let { r.marks = it.marks(r.page, r.sheet) }
    }

    private fun finish(r: Ready) {
        val b = book ?: return
        val from = grip
        val points = trail.copyOf(trailSize)
        when {
            erasing -> if (rubbed.isNotEmpty() || unmarked.isNotEmpty()) {
                val edit = Edit(r.key, gone = rubbed.toList(), lost = unmarked.toList())
                // Before: who undoes it must see them again
                rubbed.clear()
                unmarked.clear()
                commit(r, edit)
            }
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
            tool is Tool.Pen -> if (b.writable) commit(r, Edit(r.key, added = listOf(Stroke((tool as Tool.Pen).width, onPage(r, points)))))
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
        if (way == Way.DOWN && abs(dy) > abs(dx)) {
            if (abs(dy) > 40 * density) turn(dy < 0)
        } else if (abs(dx) > 40 * density && abs(dx) > abs(dy)) {
            if (side(from.x) * dx < 0) turn(onward(from.x, from.y) > 0)
        }
    }

    /** Only the two sides turn the page, so that the middle can be touched and leaned on: -1 left, 1 right, 0 the middle. */
    private fun side(x: Float): Int {
        val edge = minOf(width * .14f, 170 * density)
        return if (x < edge) -1 else if (x > width - edge) 1 else 0
    }

    /** Where a touch leads: 1 on, -1 back, 0 nowhere. Going down, also the top and the bottom turn the page. */
    private fun onward(x: Float, y: Float): Int {
        val side = side(x)
        val edge = minOf(height * .14f, 170 * density)
        return if (way == Way.LEFT) -side else if (way == Way.RIGHT || side != 0) side else if (y < edge) -1 else if (y > height - edge) 1 else 0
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
        val scale = fit(size, Rect(0, 0, width, height)) * z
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
                if (to != null) listener.onLink(to) else onward(x, y).let { if (it != 0) turn(it > 0) }
            }
        }
    }

    override fun performClick(): Boolean = super.performClick()

    private companion object {
        /** After the pen has been near, a touch is the hand that holds it. */
        const val PALM_MS = 500

        /** How long the pen rests, in milliseconds, before its line becomes a neat one. */
        const val REST = 500L
    }
}
