package org.booxaosp.carta.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.booxaosp.carta.Desk
import org.booxaosp.carta.R
import org.booxaosp.carta.data.Item
import org.booxaosp.carta.data.Paper
import org.booxaosp.carta.data.Piece
import org.booxaosp.carta.data.Series
import org.booxaosp.carta.data.Single
import org.booxaosp.carta.doc.Kind
import android.text.format.DateUtils
import java.text.DateFormat
import java.util.Date
import kotlin.math.abs

private enum class Shelf(val label: Int, val holds: (Kind) -> Boolean) {
    ALL(R.string.all, { true }), NOTEBOOKS(R.string.notebooks, { it == Kind.NOTEBOOK }),
    BOOKS(R.string.books, { it == Kind.PDF || it == Kind.EPUB }), COMICS(R.string.comics, { it == Kind.COMIC }),
}

private sealed interface Ask {
    data object New : Ask
    data object Find : Ask
    data class About(val item: Item) : Ask
}

@Composable
fun LibraryScreen(desk: Desk) {
    var shelf by rememberSaveable { mutableStateOf(Shelf.ALL) }
    var query by rememberSaveable { mutableStateOf("") }
    var at by rememberSaveable { mutableIntStateOf(0) }
    var ask by remember { mutableStateOf<Ask?>(null) }
    val all = desk.pieces
    val found = remember(all, shelf, query) { all.orEmpty().filter { shelf.holds(it.kind) && if (it is Series) it.has(query.trim()) else it.title.contains(query.trim(), true) } }

    val series = remember(all, desk.folder) { all?.firstNotNullOfOrNull { p -> (p as? Series)?.takeIf { it.folder == desk.folder } } }
    if (series != null) return SeriesScreen(desk, series)

    BackHandler(ask != null || query.isNotEmpty()) { if (ask != null) ask = null else query = "" }

    BoxWithConstraints(Modifier.fillMaxSize().background(Look.Paper).statusBarsPadding().navigationBarsPadding()) {
        val columns = if (maxWidth > maxHeight) 6 else 4
        val card = (maxWidth - Look.Strip - Look.Edge * 2 - 32.dp * (columns - 1)) / columns
        val rows = maxOf(1, ((maxHeight - 96.dp) / (card * 4 / 3 + 156.dp)).toInt())
        val size = columns * rows
        val pages = maxOf(1, (found.size + size - 1) / size)
        LaunchedEffect(pages, all != null) { if (all != null) at = at.coerceIn(0, pages - 1) }
        val page = at.coerceIn(0, pages - 1)

        Row(Modifier.fillMaxSize()) {
            Strip {
                Tool(stringResource(R.string.new_notebook), ask == Ask.New, onClick = { ask = Ask.New }) { Glyph(Icons.Plus) }
                Tool(stringResource(R.string.search), ask == Ask.Find, onClick = { ask = Ask.Find }) { Glyph(Icons.Search) }
                if (pages > 1) {
                    Ruler(page, pages, stringResource(R.string.page), Modifier.weight(1f).fillMaxWidth().padding(vertical = 20.dp), vertical = true) { at = it }
                    Words("${page + 1}", Look.Number, Modifier.padding(bottom = 24.dp))
                }
            }
            Column(Modifier.weight(1f).padding(horizontal = Look.Edge).flick { at = (page + if (it) 1 else -1).coerceIn(0, pages - 1) }) {
                Row(Modifier.height(96.dp), Arrangement.spacedBy(36.dp), Alignment.CenterVertically) {
                    Shelf.entries.forEach { s ->
                        Box(Modifier.height(84.dp).notch(s == shelf, Notch.BELOW).choice(s == shelf) { shelf = s; at = 0 }, Alignment.Center) {
                            Words(stringResource(s.label), if (s == shelf) Look.TabOn else Look.Tab)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    if (query.isNotBlank()) Box(Modifier.heightIn(min = 56.dp).border(Look.Line, Look.Ink).touch(stringResource(R.string.cancel)) { query = "" }.padding(20.dp, 12.dp), Alignment.Center) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Words(query, modifier = Modifier.widthIn(max = 220.dp))
                            Glyph(Icons.Close, Modifier.padding(start = 12.dp))
                        }
                    }
                }
                if (all != null && found.isEmpty()) Column(Modifier.padding(top = 60.dp).widthIn(max = 620.dp), Arrangement.spacedBy(16.dp)) {
                    Words(stringResource(if (query.isBlank()) R.string.empty else R.string.found_none), Look.Title)
                    if (query.isBlank()) Words(stringResource(R.string.empty_why), lines = 3)
                }
                found.drop(page * size).take(size).chunked(columns).forEach { row ->
                    Row(Modifier.height(card * 4 / 3 + 156.dp), Arrangement.spacedBy(32.dp)) {
                        row.forEach { piece ->
                            when (piece) {
                                is Single -> Card(desk, piece, Modifier.width(card), { desk.open(piece.item) }) { ask = Ask.About(piece.item) }
                                is Series -> Card(desk, piece, Modifier.width(card), { desk.folder = piece.folder })
                            }
                        }
                    }
                }
            }
        }

        val close = { ask = null }
        Box(Modifier.padding(start = Look.Strip - Look.Line).imePadding()) {
            when (val a = ask) {
                null -> Unit
                Ask.New -> NewNotebook(desk, close)
                Ask.Find -> Panel(close, top = 76.dp) {
                    Field(query, stringResource(R.string.search_title), Modifier.padding(32.dp, 16.dp, 32.dp, 32.dp), ImeAction.Search, { query = it; at = 0 }, close)
                }
                is Ask.About -> About(desk, a.item, close)
            }
        }
        Notices(desk)
    }
}

/** What can be done with a document that is held. */
@Composable
fun About(desk: Desk, item: Item, close: () -> Unit) {
    var step by remember(item.path) { mutableStateOf(Step.CHOOSE) }
    when (step) {
        Step.CHOOSE -> Panel(close, top = 8.dp) {
            Heading(item.title)
            Entry(stringResource(R.string.rename), onClick = { step = Step.NAME })
            Rule()
            Entry(stringResource(R.string.delete), onClick = { step = Step.BIN })
        }
        Step.NAME -> {
            var name by remember { mutableStateOf(item.title) }
            val done = { if (name.isNotBlank()) desk.rename(item, name); close() }
            Panel(close, top = 8.dp) {
                Heading(stringResource(R.string.rename))
                Field(name, "", Modifier.padding(32.dp, 8.dp), onChange = { name = it }, onDone = done)
                Row(Modifier.padding(32.dp, 24.dp), Arrangement.spacedBy(20.dp)) { Command(stringResource(R.string.rename), onClick = done); Command(stringResource(R.string.cancel), onClick = close) }
            }
        }
        Step.BIN -> Panel(close, top = 8.dp) {
            Words(stringResource(R.string.delete_ask, item.title), Look.Strong, Modifier.padding(32.dp, 28.dp, 32.dp, 4.dp), 3)
            Row(Modifier.padding(32.dp, 24.dp), Arrangement.spacedBy(20.dp)) { Command(stringResource(R.string.delete)) { desk.delete(item); close() }; Command(stringResource(R.string.cancel), onClick = close) }
        }
    }
}

private enum class Step { CHOOSE, NAME, BIN }

@Composable
fun Notices(desk: Desk) {
    desk.opening?.let { Notice(stringResource(R.string.opening), it.title) }
    desk.failed?.let { Notice(stringResource(R.string.cannot_open), stringResource(R.string.cannot_open_why)) { desk.failed = null } }
}

/** A stroke of the finger turns the page of a list, once, when the finger is lifted. */
fun Modifier.flick(turn: (Boolean) -> Unit): Modifier = this.then(Modifier.flicked(turn))

@Suppress("ModifierFactoryUnreferencedReceiver")
private fun Modifier.flicked(turn: (Boolean) -> Unit): Modifier = pointerInput(turn) {
    awaitEachGesture {
        val down = awaitFirstDown(false, PointerEventPass.Initial)
        while (true) {
            val e = awaitPointerEvent(PointerEventPass.Initial)
            val c = e.changes.firstOrNull { it.id == down.id } ?: break
            val d = c.position - down.position
            val far = maxOf(abs(d.x), abs(d.y)) > 40.dp.toPx()
            if (far) c.consume()
            if (!c.pressed) {
                if (far) turn(if (abs(d.x) > abs(d.y)) d.x < 0 else d.y < 0)
                break
            }
        }
    }
}

@Composable
private fun Notice(title: String, text: String, onClick: () -> Unit = {}) = Box(Modifier.fillMaxSize().touch(onClick = onClick), Alignment.Center) {
    Column(Modifier.width(560.dp).background(Look.Paper).border(Look.Line, Look.Ink).padding(40.dp, 32.dp), Arrangement.spacedBy(12.dp)) {
        Words(title, Look.Title, lines = 2)
        Words(text, lines = 3)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Card(desk: Desk, piece: Piece, modifier: Modifier, onOpen: () -> Unit, onHold: (() -> Unit)? = null) {
    val item = when (piece) {
        is Single -> piece.item
        is Series -> piece.chapters.first()
    }
    val cover by produceState<ImageBitmap?>(null, item.path, item.page, item.opened) { value = desk.cover(item)?.asImageBitmap() }
    Column(modifier.combinedClickable(remember { MutableInteractionSource() }, null, onLongClick = onHold, onClick = onOpen)) {
        val pile = if (piece is Series) PILE else 0.dp
        Box(Modifier.fillMaxWidth().aspectRatio(3 / 4f).pile(pile).padding(top = pile, end = pile).border(Look.Line, Look.Ink).padding(Look.Line)) {
            cover?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        }
        val done = when (piece) {
            is Single -> if (item.kind != Kind.NOTEBOOK && item.count > 1) item.page / (item.count - 1f) else null
            is Series -> piece.at?.takeIf { piece.chapters.size > 1 }?.let { it / (piece.chapters.size - 1f) }
        }
        Box(Modifier.fillMaxWidth().height(24.dp).drawBehind {
            if (done == null) return@drawBehind
            val y = 11.dp.toPx()
            val line = Look.Line.toPx()
            drawLine(Look.Ink, Offset(0f, y), Offset(size.width, y), line)
            for (x in listOf(line / 2, size.width - line / 2)) drawLine(Look.Ink, Offset(x, y), Offset(x, y - 7.dp.toPx()), line)
            val x = size.width * done
            drawPath(Path().apply { moveTo(x, y); lineTo(x - 7.dp.toPx(), y + 11.dp.toPx()); lineTo(x + 7.dp.toPx(), y + 11.dp.toPx()); close() }, Look.Ink)
        })
        Words(piece.title, Look.Strong, Modifier.padding(top = 8.dp), 2)
        Words(
            when {
                piece is Series -> piece.at?.let { piece.chapters[it].title } ?: pluralStringResource(R.plurals.chapters, piece.chapters.size, piece.chapters.size)
                item.count == 0 && item.kind != Kind.NOTEBOOK -> stringResource(R.string.unread)
                item.kind == Kind.NOTEBOOK -> (if (item.count > 0) pluralStringResource(R.plurals.pages, item.count, item.count) + ", " else "") + DateUtils.getRelativeTimeSpanString(item.opened, System.currentTimeMillis(), DateUtils.DAY_IN_MILLIS).toString().lowercase()
                else -> stringResource(R.string.page_of, item.page + 1, item.count)
            }, Look.Note, Modifier.padding(top = 4.dp),
        )
    }
}

private val PILE = 12.dp

/** The edges of two more covers that come out behind the first: there is more than one in here. */
private fun Modifier.pile(depth: Dp) = if (depth == 0.dp) this else drawBehind {
    val line = Look.Line.toPx()
    val step = depth.toPx() / 2
    for (i in 1..2) {
        val left = step * i
        val top = step * (2 - i) + line / 2
        val right = size.width - step * (2 - i) - line / 2
        val bottom = size.height - step * i
        drawPath(Path().apply { moveTo(left, top + step); lineTo(left, top); lineTo(right, top); lineTo(right, bottom); lineTo(right - step, bottom) }, Look.Ink, style = Stroke(line))
    }
}

@Composable
fun paperName(p: Paper) = stringResource(when (p) {
    Paper.BLANK -> R.string.paper_blank
    Paper.DOTS -> R.string.paper_dots
    Paper.GRID -> R.string.paper_grid
    Paper.LINES -> R.string.paper_lines
    Paper.STAFF -> R.string.paper_staff
    Paper.TAB -> R.string.paper_tab
})

/** One touch on a paper and one writes: the name is the date, and can be changed later. */
@Composable
private fun NewNotebook(desk: Desk, close: () -> Unit) {
    val name = stringResource(R.string.notebook_name, DateFormat.getDateInstance(DateFormat.LONG).format(Date()))
    Panel(close, top = 8.dp) {
        Heading(stringResource(R.string.new_notebook))
        Papers(desk.lastPaper) { desk.create(name, it); close() }
    }
}

@Composable
fun Papers(chosen: Paper?, onPick: (Paper) -> Unit) = Column {
    Paper.entries.forEach { p -> Entry(paperName(p), p == chosen, onClick = { onPick(p) }) { PaperSample(p) } }
}

@Composable
fun NoFiles(onAsk: () -> Unit) = Box(Modifier.fillMaxSize().background(Look.Paper), Alignment.Center) {
    Column(Modifier.widthIn(max = 640.dp), Arrangement.spacedBy(20.dp)) {
        Words(stringResource(R.string.files_title), Look.Title, lines = 2)
        Words(stringResource(R.string.files_why), lines = 5)
        Command(stringResource(R.string.files_allow), Modifier.padding(top = 16.dp), onAsk)
    }
}
