package org.booxaosp.carta.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.booxaosp.carta.Desk
import org.booxaosp.carta.Desk.ToolKind
import org.booxaosp.carta.R
import org.booxaosp.carta.Share
import org.booxaosp.carta.data.Mark
import org.booxaosp.carta.data.Paper
import org.booxaosp.carta.data.Style
import org.booxaosp.carta.doc.EpubDoc
import org.booxaosp.carta.doc.Kind
import org.booxaosp.carta.doc.StripDoc
import org.booxaosp.carta.doc.NotebookDoc
import org.booxaosp.carta.page.Book
import org.booxaosp.carta.page.PageView
import org.booxaosp.carta.page.Way

private sealed interface Open {
    data class Pen(val which: Int) : Open
    data object Styles : Open
    data object More : Open
    data object Sheet : Open
    data object Find : Open
    data object Marked : Open
    data class About(val mark: Mark) : Open
}

@Composable
fun PageScreen(desk: Desk, book: Book) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf<Open?>(null) }
    var query by remember(book.item.path) { mutableStateOf("") }
    var held by remember { mutableIntStateOf(0) }
    var goal by remember { mutableIntStateOf(-1) }
    val view = remember { PageView(context, desk.worker) }
    val marked by remember(book) { mutableStateOf(emptySet<Int>()) }.also { state ->
        LaunchedEffect(book, desk.edits) { state.value = desk.marked().mapTo(HashSet()) { it.page } }
    }

    DisposableEffect(view) {
        view.listener = object : PageView.Listener {
            override fun onPage(page: Int, last: Int, rest: Float?) {
                // When a book is laid again, the pages of the old one no longer count
                if (view.book === desk.book) desk.onPage(page, last, rest)
            }
            override fun onLink(to: Int) { desk.leap(to, link = true); view.go(to) }
            override fun onEnd(forward: Boolean) = desk.follow(forward)
            override fun onEdited() = desk.onEdited()
            override fun onMark(page: Int, mark: Mark) { open = Open.About(mark) }
            override fun onSelected(count: Int) { held = count }
            override fun onFailure(e: Exception) = Unit
        }
        onDispose { }
    }
    LaunchedEffect(book) { view.open(book, desk.page, desk.way, desk.rest) }
    LaunchedEffect(desk.way) { view.way = desk.way }
    LaunchedEffect(desk.kind, desk.pen, desk.widths) { view.tool = desk.tool }
    LaunchedEffect(desk.style) { view.style = desk.style }
    LaunchedEffect(desk.contrast) { view.contrast = desk.contrast }

    BackHandler { if (open != null) open = null else if (query.isNotEmpty()) { query = ""; view.refresh(find = "") } else desk.close() }

    fun leap(to: Int) {
        desk.leap(to)
        view.go(to)
    }

    Box(Modifier.fillMaxSize().background(Look.Paper)) {
        Row(Modifier.fillMaxSize()) {
            Strip {
                Tool(stringResource(R.string.back), onClick = { desk.close() }) { Glyph(Icons.Back) }
                // The tool in the hand is touched again to change it: no window after each line
                fun use(kind: ToolKind, pen: Int = desk.pen, again: Open? = null) {
                    val same = desk.kind == kind && desk.pen == pen
                    open = if (same && open != again) again else null
                    if (!same) desk.take(kind, pen)
                }
                if (book.writable) for (i in 0..1) Tool(
                    stringResource(if (i == 0) R.string.pen_fine else R.string.pen_broad), desk.kind == ToolKind.PEN && desk.pen == i,
                    onClick = { use(ToolKind.PEN, i, Open.Pen(i)) },
                ) { Nib(desk.widths[i]) }
                if (book.item.kind == Kind.PDF || book.item.kind == Kind.EPUB) Tool(
                    stringResource(R.string.marker), desk.kind == ToolKind.MARKER || !book.writable && desk.kind != ToolKind.ERASER,
                    onClick = { use(ToolKind.MARKER, again = Open.Styles) },
                ) { Sample(desk.style) }
                if (book.doc !is StripDoc) Tool(stringResource(R.string.eraser), desk.kind == ToolKind.ERASER, onClick = { use(ToolKind.ERASER) }) { Glyph(Icons.Erase) }
                if (book.writable) Tool(stringResource(R.string.lasso), desk.kind == ToolKind.LASSO, onClick = { use(ToolKind.LASSO) }) { Glyph(Icons.Lasso) }
                val edited = desk.edits // read, so that the arrows follow each edit
                Tool(stringResource(R.string.undo), enabled = edited >= 0 && book.canUndo, onClick = { view.undo() }) { Glyph(Icons.Undo) }
                Tool(stringResource(R.string.redo), enabled = edited >= 0 && book.canRedo, onClick = { view.redo() }) { Glyph(Icons.Redo) }
                BookEdge(desk.page, book.doc.count, stringResource(R.string.page), marked, Modifier.weight(1f).fillMaxWidth().padding(top = 16.dp), { goal = it }) {
                    open = null
                    leap(it)
                }
                desk.jumpedFrom()?.let { from ->
                    Tool(stringResource(R.string.go_back, from + 1), onClick = { desk.leapBack()?.let { view.go(it) } }) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) { Glyph(Icons.Return); Words("${from + 1}", Look.Note) }
                    }
                }
                Tool(stringResource(R.string.more), open == Open.More, onClick = { open = if (open == Open.More) null else Open.More }) { Glyph(Icons.More) }
            }
            AndroidView({ view }, Modifier.weight(1f).fillMaxHeight().onSizeChanged { desk.measure(it.width, it.height) })
        }

        val close = { open = null }
        Box(Modifier.fillMaxSize().padding(start = Look.Strip - Look.Line)) {
            when (val o = open) {
                null -> Unit
                is Open.Pen -> Panel(close, top = 76.dp + 71.dp * o.which) {
                    Heading(stringResource(R.string.width))
                    val at = WIDTHS.indexOfFirst { it >= desk.widths[o.which] - .01f }.coerceAtLeast(0)
                    var now by remember { mutableIntStateOf(at) }
                    Canvas(Modifier.fillMaxWidth().height(80.dp).padding(horizontal = 48.dp)) { squiggle(WIDTHS[now] * 2.6f) }
                    Ruler(now, WIDTHS.size, stringResource(R.string.width), Modifier.fillMaxWidth().height(84.dp).padding(horizontal = 32.dp), live = true) { now = it; desk.widen(o.which, WIDTHS[it]) }
                }
                Open.Styles -> Panel(close, top = 8.dp + 71.dp * 3, width = 600.dp) {
                    Style.entries.forEachIndexed { i, s ->
                        if (i > 0) Rule()
                        Entry(stringResource(styleName(s)), s == desk.style, onClick = { desk.take(s); if (desk.kind != ToolKind.MARKER) desk.take(ToolKind.MARKER); close() }) { MarkedWords(stringResource(R.string.sample), s) }
                    }
                }
                is Open.About -> Panel(close, top = 8.dp, width = 600.dp) {
                    Words(o.mark.text, Look.Note, Modifier.padding(32.dp, 24.dp, 32.dp, 16.dp), 3)
                    Style.entries.forEach { s ->
                        Rule()
                        Entry(stringResource(styleName(s)), s == o.mark.style, onClick = { view.change(o.mark, s); close() }) { MarkedWords(stringResource(R.string.sample), s) }
                    }
                    Rule()
                    Entry(stringResource(R.string.copy_text), onClick = { copy(context, o.mark.text); close() })
                    Rule()
                    Entry(stringResource(R.string.remove_mark), onClick = { view.change(o.mark, null); close() })
                }
                Open.More -> Column(Modifier.fillMaxSize().touch(onClick = close), Arrangement.Bottom) {
                    Column(Modifier.width(560.dp).background(Look.Paper).drawBehind { drawRect(Look.Ink, style = Stroke(Look.Line.toPx() * 2)) }.touch { }) {
                        Heading(book.item.title)
                        if (book.item.kind == Kind.NOTEBOOK) {
                            Entry(stringResource(R.string.add_page), onClick = { open = Open.Sheet })
                            Rule()
                            Entry(stringResource(R.string.remove_page), enabled = book.doc.count > 1, onClick = {
                                close()
                                desk.pages({ b -> val p = desk.page.coerceIn(0, b.leaves.size - 1); b.remove(p); minOf(p, b.leaves.size - 1) }) { view.refresh(it) }
                            })
                        } else {
                            if (book.item.kind != Kind.COMIC) {
                                Entry(stringResource(R.string.search_text), onClick = { open = Open.Find })
                                Rule()
                                Entry(stringResource(R.string.marked), onClick = { open = Open.Marked })
                            }
                            if (book.doc is EpubDoc) {
                                Rule()
                                Heading(stringResource(R.string.text_size))
                                Ruler(SIZES.indexOfFirst { it >= desk.textSize }.coerceAtLeast(0), SIZES.size, stringResource(R.string.text_size), Modifier.fillMaxWidth().height(84.dp).padding(horizontal = 32.dp)) { desk.resize(SIZES[it]) }
                            }
                        }
                        if (book.item.kind == Kind.COMIC) {
                            Heading(stringResource(R.string.way))
                            Way.entries.forEach { w -> Entry(stringResource(wayName(w)), w == desk.way, onClick = { desk.take(w); close() }) { Glyph(wayIcon(w)) } }
                            Rule()
                        }
                        if (book.item.kind == Kind.PDF || book.item.kind == Kind.COMIC) {
                            if (book.item.kind == Kind.PDF) Rule()
                            Heading(stringResource(R.string.contrast))
                            Ruler(desk.contrast, Desk.CONTRASTS, stringResource(R.string.contrast), Modifier.fillMaxWidth().height(84.dp).padding(horizontal = 32.dp)) { desk.contrast(it) }
                        }
                        Rule()
                        fun share(notes: Boolean) {
                            close()
                            scope.launch { desk.export(notes)?.let { Share.send(context, it) } }
                        }
                        val annotated = remember(book, desk.edits) { desk.annotated() }
                        if (annotated) {
                            Entry(stringResource(R.string.share_notes), onClick = { share(true) })
                            Rule()
                        }
                        Entry(stringResource(if (book.item.kind == Kind.NOTEBOOK) R.string.share_pdf else if (annotated) R.string.share_plain else R.string.share), onClick = { share(false) })
                    }
                }
                Open.Sheet -> Panel(close, top = 8.dp) {
                    Heading(stringResource(R.string.add_page))
                    Papers((book.doc as? NotebookDoc)?.let { _ -> book.binder.leaves.getOrNull(desk.page)?.paper }) { p ->
                        close()
                        desk.pages({ b -> val at = (desk.page + 1).coerceIn(0, b.leaves.size); b.add(at, p); at }) { view.refresh(it) }
                    }
                }
                Open.Find -> Panel(close, top = 8.dp) {
                    var none by remember { mutableStateOf(false) }
                    var asked by remember { mutableStateOf("") }
                    var seen by remember { mutableIntStateOf(-1) }
                    var looking by remember { mutableStateOf<Job?>(null) }
                    val finder = rememberCoroutineScope()
                    val look = { from: Int ->
                        looking?.cancel()
                        asked = query.trim()
                        none = false
                        looking = finder.launch {
                            seen = from
                            val p = desk.find(query.trim(), from) { seen = it }
                            seen = -1
                            none = p == null
                            if (p != null) {
                                desk.leap(p)
                                view.refresh(p, query.trim())
                            }
                        }
                    }
                    Field(query, stringResource(R.string.search_text), Modifier.padding(32.dp, 16.dp, 32.dp, 16.dp), ImeAction.Search, { query = it; none = false }) { if (query.isNotBlank()) look(desk.page) }
                    Row(Modifier.padding(32.dp, 12.dp, 32.dp, 24.dp), Arrangement.spacedBy(24.dp), Alignment.CenterVertically) {
                        Command(stringResource(R.string.next_found)) { if (query.isNotBlank()) look(if (query.trim() == asked) desk.page + 1 else desk.page) }
                        if (none) Words(stringResource(R.string.found_none)) else if (seen >= 0) Words(stringResource(R.string.page_of, seen % book.doc.count + 1, book.doc.count), Look.Note)
                    }
                }
                Open.Marked -> MarkedPassages(desk, close) { close(); leap(it) }
            }
        }
        if (goal >= 0) Preview(desk, book, goal, Modifier.align(Alignment.CenterStart).padding(start = Look.Strip + 24.dp))
        if (held > 0) Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 40.dp).background(Look.Paper), Arrangement.spacedBy(20.dp)) {
            Command(stringResource(R.string.duplicate)) { view.copyHeld() }
            Command(stringResource(R.string.remove)) { view.deleteHeld() }
        }
        if (desk.preparing) Notice(stringResource(R.string.preparing), book.item.title)
        if (desk.unprepared) Notice(stringResource(R.string.unprepared), stringResource(R.string.unprepared_why)) { desk.unprepared = false }
        if (desk.failed != null) Notice(stringResource(R.string.cannot_open), stringResource(R.string.cannot_open_why)) { desk.failed = null }
        if (desk.unsaved) Words(stringResource(R.string.cannot_save), Look.Strong, Modifier.align(Alignment.TopCenter).padding(top = 32.dp).background(Look.Paper).drawBehind { drawRect(Look.Ink, style = Stroke(Look.Line.toPx() * 2)) }.padding(32.dp, 20.dp), 2)
    }
}

/** The page under the finger, before going there. It is drawn when the finger rests. */
@Composable
private fun Preview(desk: Desk, book: Book, page: Int, modifier: Modifier) {
    var picture by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(page) {
        delay(90)
        picture = desk.preview(page)?.asImageBitmap()
    }
    Column(modifier.background(Look.Paper).border(Look.Line * 2, Look.Ink).padding(20.dp), Arrangement.spacedBy(16.dp)) {
        val shape = picture?.let { it.width.toFloat() / it.height } ?: .75f
        Box(Modifier.width(Desk.PREVIEW_WIDTH.dp).aspectRatio(maxOf(shape, .75f)), Alignment.Center) {
            picture?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
        }
        Words(stringResource(R.string.page_of, page + 1, book.doc.count), Look.Strong)
    }
}

private val WIDTHS = listOf(.6f, .8f, 1f, 1.15f, 1.4f, 1.7f, 2f, 2.3f, 2.8f, 3.4f, 4.2f)
private val SIZES = listOf(17f, 19f, 21f, 23f, 25f, 27f, 30f, 33f, 37f)

private fun copy(context: Context, text: String) = context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(null, text))

private fun wayName(w: Way) = when (w) {
    Way.RIGHT -> R.string.way_right
    Way.LEFT -> R.string.way_left
    Way.DOWN -> R.string.way_down
}

private fun wayIcon(w: Way) = when (w) {
    Way.RIGHT -> Icons.Right
    Way.LEFT -> Icons.Left
    Way.DOWN -> Icons.Down
}

private fun styleName(s: Style) = when (s) {
    Style.UNDERLINE -> R.string.underline
    Style.DOUBLE -> R.string.double_line
    Style.DASHED -> R.string.dashed
    Style.WAVE -> R.string.wave
    Style.GREY -> R.string.grey
}

@Composable
private fun MarkedPassages(desk: Desk, close: () -> Unit, onGo: (Int) -> Unit) {
    var all by remember { mutableStateOf<List<Desk.Passage>?>(null) }
    var at by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { all = desk.marked() }
    val list = all ?: return
    val size = 9
    val pages = maxOf(1, (list.size + size - 1) / size)
    Panel(close, Modifier.flick { at = (at + if (it) 1 else -1).coerceIn(0, pages - 1) }, top = 8.dp, width = 760.dp) {
        Heading(stringResource(R.string.marked))
        if (list.isEmpty()) Words(stringResource(R.string.no_marks), Look.Body, Modifier.padding(32.dp, 8.dp, 32.dp, 32.dp), 3)
        list.drop(at * size).take(size).forEachIndexed { i, p ->
            if (i > 0) Rule()
            Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).touch { onGo(p.page) }.padding(32.dp, 16.dp), Arrangement.spacedBy(24.dp)) {
                Words(p.mark.text, Look.Body, Modifier.weight(1f), 3)
                Words("${p.page + 1}", Look.Number)
            }
        }
        if (pages > 1) Ruler(at, pages, stringResource(R.string.page), Modifier.fillMaxWidth().height(84.dp).padding(horizontal = 32.dp)) { at = it }
    }
}

// Drawings that show what a command does

private fun DrawScope.squiggle(width: Float) = drawPath(Path().apply {
    moveTo(0f, size.height * .7f)
    val w = size.width / 4
    for (i in 0..3) cubicTo(w * i + w * .2f, size.height * .05f, w * i + w * .45f, size.height * .05f, w * i + w * .5f, size.height * .5f).also {
        cubicTo(w * i + w * .55f, size.height * .95f, w * i + w * .8f, size.height * .95f, w * (i + 1), size.height * .5f)
    }
}, Look.Ink, style = Stroke(width, cap = StrokeCap.Round))

@Composable
private fun Nib(width: Float) = Canvas(Modifier.size(42.dp)) {
    val s = size.width / 60
    drawPath(Path().apply {
        moveTo(12 * s, 44 * s)
        cubicTo(18 * s, 10 * s, 28 * s, 10 * s, 28 * s, 30 * s)
        cubicTo(28 * s, 50 * s, 42 * s, 48 * s, 49 * s, 16 * s)
    }, Look.Ink, style = Stroke(maxOf(2f, width * 2.6f), cap = StrokeCap.Round))
}

@Composable
private fun Sample(style: Style) = MarkedWords("a", style, large = true)

@Composable
private fun MarkedWords(text: String, style: Style, large: Boolean = false) = Box(Modifier.drawBehind {
    val y = size.height - 3.dp.toPx()
    val w = 2.2f.dp.toPx()
    when (style) {
        Style.GREY -> drawRect(Look.Marker, size = Size(size.width, size.height - 2.dp.toPx()))
        Style.UNDERLINE -> drawLine(Look.Ink, Offset(0f, y), Offset(size.width, y), w)
        Style.DOUBLE -> for (d in listOf(0f, 4.dp.toPx())) drawLine(Look.Ink, Offset(0f, y - d), Offset(size.width, y - d), 1.5f.dp.toPx())
        Style.DASHED -> drawLine(Look.Ink, Offset(0f, y), Offset(size.width, y), w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 4.dp.toPx())))
        Style.WAVE -> clipRect(0f, y - 8.dp.toPx(), size.width, size.height + 3.dp.toPx()) {
            val step = 4.5f.dp.toPx()
            drawPath(Path().apply {
                moveTo(0f, y)
                var x = 0f
                var up = true
                while (x < size.width) {
                    quadraticTo(x + step / 2, y + if (up) -step * .8f else step * .8f, x + step, y)
                    x += step
                    up = !up
                }
            }, Look.Ink, style = Stroke(1.7f.dp.toPx()))
        }
    }
}.padding(horizontal = if (large) 7.dp else 0.dp).padding(bottom = 8.dp)) { Words(text, if (large) Look.Tab else Look.Body) }

/** A piece of the real paper, at its real size. */
@Composable
fun PaperSample(paper: Paper) = Canvas(Modifier.size(150.dp, 64.dp).drawBehind { drawRect(Look.Ink, style = Stroke(Look.Line.toPx())) }) {
    clipRect {
        drawIntoCanvas {
            val s = 2.6f
            it.nativeCanvas.save()
            it.nativeCanvas.scale(s, s)
            if (paper == Paper.STAFF || paper == Paper.TAB) it.nativeCanvas.translate(-60f, -44f) else it.nativeCanvas.translate(-20f, -46f)
            NotebookDoc.paper(it.nativeCanvas, paper)
            it.nativeCanvas.restore()
        }
    }
}
