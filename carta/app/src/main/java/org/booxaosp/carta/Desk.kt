package org.booxaosp.carta

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.booxaosp.carta.data.Binder
import org.booxaosp.carta.data.Item
import org.booxaosp.carta.data.Library
import org.booxaosp.carta.data.Mark
import org.booxaosp.carta.data.Paper
import org.booxaosp.carta.data.Piece
import org.booxaosp.carta.data.Series
import org.booxaosp.carta.data.Style
import org.booxaosp.carta.doc.ComicDoc
import org.booxaosp.carta.doc.Doc
import org.booxaosp.carta.doc.EpubDoc
import org.booxaosp.carta.doc.Kind
import org.booxaosp.carta.doc.NotebookDoc
import org.booxaosp.carta.doc.PdfDoc
import org.booxaosp.carta.doc.PdfNotes
import org.booxaosp.carta.doc.Setting
import org.booxaosp.carta.doc.StripDoc
import org.booxaosp.carta.page.Book
import org.booxaosp.carta.page.Tool
import org.booxaosp.carta.page.Way
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/** What is on the desk: the library, the open book, and the tool in the hand. */
@OptIn(ExperimentalCoroutinesApi::class)
class Desk(app: Application) : AndroidViewModel(app) {
    val library = Library(app)

    /** Documents are read, drawn and saved here, one thing at a time. */
    val worker = Dispatchers.IO.limitedParallelism(1)
    private val pictures = Covers(app, library)
    private val covers = Dispatchers.IO.limitedParallelism(2)
    private val prefs = app.getSharedPreferences("desk", Context.MODE_PRIVATE)

    var pieces by mutableStateOf<List<Piece>?>(null)
        private set

    /** The series that is open in the library. */
    var folder by mutableStateOf<File?>(null)
    var book by mutableStateOf<Book?>(null)
        private set
    var opening by mutableStateOf<Item?>(null)
        private set
    var failed by mutableStateOf<Item?>(null)
    var unsaved by mutableStateOf(false)
        private set
    var page by mutableIntStateOf(0)

    /** The last page in sight: with two side by side it is the one after [page]. */
    private var seen = 0

    /** How much of the page is still below the screen, in a comic that goes down. */
    var rest: Float? = null
        private set

    /** Grows at each edit, for what must be looked at again. */
    var edits by mutableIntStateOf(0)
        private set

    // The tool is chosen once and stays, from a book to the next

    var pen by mutableIntStateOf(prefs.getInt("pen", 0))
        private set
    var widths by mutableStateOf(listOf(prefs.getFloat("width0", 1.15f), prefs.getFloat("width1", 2.3f)))
        private set
    var kind by mutableStateOf(runCatching { ToolKind.valueOf(prefs.getString("tool", null)!!) }.getOrDefault(ToolKind.PEN))
        private set
    var style by mutableStateOf(runCatching { Style.valueOf(prefs.getString("style", null)!!) }.getOrDefault(Style.UNDERLINE))
        private set
    var textSize by mutableFloatStateOf(prefs.getFloat("text", 25f))
        private set

    /** Black and white pulled apart, for scans on gray paper. Kept for each book. */
    var contrast by mutableIntStateOf(0)
        private set

    fun contrast(value: Int) {
        contrast = value
        book?.let { prefs.edit().putInt("contrast ${shared(it.item).path}", value).apply() }
    }

    /** What is chosen for a comic is chosen for all its chapters. */
    private fun shared(item: Item) = if (item.kind == Kind.COMIC) Library.story(item.file) else item.file

    private fun contrastOf(item: Item) = prefs.getInt("contrast ${shared(item).path}", prefs.getInt("contrast ${item.path}", 0))

    /** Which way the open book goes on. Only comics have a choice, and it is one for all the chapters of a story. */
    var way by mutableStateOf(Way.RIGHT)
        private set

    fun take(way: Way) {
        val item = book?.item?.takeIf { it.kind == Kind.COMIC } ?: return
        this.way = way
        seen = page // the page beside is no longer in sight
        rest = null
        prefs.edit().putString("way ${Library.story(item.file).path}", way.name).apply()
        relay()
    }

    /** What the pages look like: a few are enough, and the first is often a cover. */
    private fun guess(doc: Doc) = Way.guess((1..5).map { doc.count * it / 6 }.distinct().filter { it < doc.count }.mapNotNull { p -> runCatching { doc.size(p).let { it.y / it.x } }.getOrNull() })

    /** The one chosen for the story, or else what it looks like. */
    private fun wayOf(item: Item, doc: Doc) = runCatching { Way.valueOf(prefs.getString("way ${Library.story(item.file).path}", null)!!) }.getOrElse { guess(doc) }

    /** Strips that go down are laid in columns; all the rest is as it was drawn, and also what one has written on, to see it. */
    private fun laid(comic: ComicDoc, way: Way, binder: Binder): Doc =
        if (way == Way.DOWN && guess(comic) == Way.DOWN && binder.written().isEmpty()) StripDoc(comic, screen.first, screen.second, getApplication<Application>().resources.displayMetrics.density) else comic

    /** Where one was before the comic was laid again, until a page is turned: turning the tablet does not take one back. */
    private var point: String? = null

    /** The way or the screen has changed: the open comic is laid again, at the same point. */
    private fun relay() {
        val b = book ?: return
        val comic = (b.doc as? StripDoc)?.comic ?: b.doc as? ComicDoc ?: return
        viewModelScope.launch {
            val way = way
            val here = point ?: b.doc.key(page.coerceIn(0, b.doc.count - 1))
            val (doc, at) = withContext(worker) {
                // It may have been closed meanwhile
                runCatching { laid(comic, way, b.binder).let { it to it.pageOf(here) } }.getOrNull()
            } ?: return@launch
            if (book !== b || way != this@Desk.way || doc === b.doc) return@launch
            page = at
            seen = at
            rest = null
            point = here
            book = Book(b.item, doc, b.binder)
            fitted()
        }
    }

    /** The tablet may have been turned while a strip was being laid. */
    private fun fitted() {
        (book?.doc as? StripDoc)?.let { if (it.width != screen.first || it.height != screen.second) relay() }
    }

    val tool: Tool get() = when (kind) {
        ToolKind.PEN -> Tool.Pen(widths[pen])
        ToolKind.MARKER -> Tool.Marker
        ToolKind.ERASER -> Tool.Eraser
        ToolKind.LASSO -> Tool.Lasso
    }

    fun take(kind: ToolKind, pen: Int = this.pen) {
        this.kind = kind
        this.pen = pen
        prefs.edit().putString("tool", kind.name).putInt("pen", pen).apply()
    }

    fun take(style: Style) {
        this.style = style
        prefs.edit().putString("style", style.name).apply()
    }

    fun widen(pen: Int, width: Float) {
        widths = widths.toMutableList().also { it[pen] = width }
        prefs.edit().putFloat("width$pen", width).apply()
    }

    // The library

    private var looking: Job? = null

    fun look() {
        looking?.cancel()
        looking = viewModelScope.launch {
            val now = withContext(covers) { library.pieces() }
            pieces = now
            if (now.none { it is Series && it.folder == folder }) folder = null
        }
    }

    fun create(title: String, paper: Paper) = viewModelScope.launch {
        prefs.edit().putString("paper", paper.name).apply()
        val file = withContext(worker) { library.create(title, paper) }
        library.item(file)?.let(::open)
    }

    val lastPaper get() = runCatching { Paper.valueOf(prefs.getString("paper", null)!!) }.getOrDefault(Paper.DOTS)

    fun rename(item: Item, name: String) = viewModelScope.launch {
        withContext(worker) { library.rename(item, name) }?.let { to -> keep(item.path, to.path) }
        look()
    }

    fun delete(item: Item) = viewModelScope.launch {
        if (withContext(worker) { library.delete(item) }) keep(item.path, null)
        look()
    }

    /** What was chosen for a file goes with it when it changes its name, and ends with it. */
    private fun keep(from: String, to: String?) {
        if (from == to) return
        val edit = prefs.edit()
        prefs.getString("way $from", null)?.let { edit.remove("way $from"); if (to != null) edit.putString("way $to", it) }
        if (prefs.contains("contrast $from")) prefs.getInt("contrast $from", 0).let { edit.remove("contrast $from"); if (to != null) edit.putInt("contrast $to", it) }
        edit.apply()
    }

    // The open book

    private var screen = 1556 to 2200

    fun measure(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        screen = width to height
        fitted()
    }

    fun open(item: Item) = open(item, null)

    /** At the end of a chapter the same gesture opens the next one, and from its beginning goes back. */
    fun follow(forward: Boolean) {
        val from = book?.takeIf { it.item.kind == Kind.COMIC } ?: return
        viewModelScope.launch {
            val to = withContext(covers) { library.beside(from.item.file, forward) } ?: return@launch
            if (book?.binder === from.binder) open(to, forward)
        }
    }

    /** [entering] a chapter from the one before, or from the one after, it opens at that end. */
    private fun open(item: Item, entering: Boolean?) {
        if (opening != null) return
        opening = item
        failed = null
        viewModelScope.launch {
            // From chapter to chapter the old page stays until the new one is ready: the library must not flash in between
            val from = book.takeIf { entering != null }
            if (from == null) shut()
            val made = withContext(worker) {
                runCatching {
                    val binder = if (item.kind == Kind.NOTEBOOK) Binder(item.file, item.title) else library.marks(item.file)
                    val doc = when (item.kind) {
                        Kind.PDF -> PdfDoc(item.file)
                        Kind.COMIC -> ComicDoc(item.file)
                        Kind.EPUB -> EpubDoc(item.file, setting(), face())
                        Kind.NOTEBOOK -> NotebookDoc(binder)
                    }
                    val way = if (doc is ComicDoc) wayOf(item, doc) else Way.RIGHT
                    val laid = if (doc is ComicDoc) laid(doc, way, binder) else doc
                    val at = if (entering == true) 0 else if (entering == false) laid.count - 1 else item.place?.let(laid::pageOf) ?: 0
                    Triple(Book(item, laid, binder), at, way)
                }.onFailure { Log.w("Carta", "Cannot open ${item.kind}", it) }.getOrNull()
            }
            if (from != null) {
                saving?.cancel()
                save()
            }
            opening = null
            // Laid again meanwhile, it is another book with the same notes
            val old = book.takeIf { from != null }
            if (from != null && old?.binder !== from.binder) {
                // Closed while the next was being opened
                made?.let { withContext(NonCancellable + worker) { it.first.doc.close() } }
                return@launch
            }
            if (made == null || made.first.doc.count == 0) failed = item else {
                page = made.second
                seen = page
                rest = if (entering == null) item.rest else if (entering) null else 0f
                way = made.third
                contrast = contrastOf(item)
                jumps = emptyList()
                landed = -1
                point = null
                book = made.first
                keepPlace()
                fitted()
                old?.let {
                    withContext(NonCancellable + worker) {
                        // One may have written on the old page until now
                        runCatching { it.binder.save() }.onFailure { e -> Log.e("Carta", "Not saved", e) }
                        it.doc.close()
                    }
                }
            }
        }
    }

    // The way back

    /** Where one was before each jump, the last at the end. Places and not numbers: a book can be set again meanwhile. */
    var jumps by mutableStateOf<List<String>>(emptyList())
        private set
    private var landed = -1

    /** To call before a jump. Who is still looking for the place, with the finger or with a search, left from where they began. */
    fun leap(to: Int, link: Boolean = false) {
        val b = book ?: return
        if (to == page) return
        if (link || page != landed) jumps = (jumps + b.doc.key(page)).takeLast(20)
        landed = to
    }

    fun jumpedFrom(): Int? = jumps.lastOrNull()?.let { book?.doc?.pageOf(it) }

    /** The page to go back to. */
    fun leapBack(): Int? = jumpedFrom()?.also {
        jumps = jumps.dropLast(1)
        landed = -1
    }

    private fun setting() = Setting(screen.first, screen.second, (screen.first * .1f).toInt(), textSize * getApplication<Application>().resources.displayMetrics.scaledDensity)

    private fun face(): Typeface = getApplication<Application>().resources.getFont(R.font.literata)

    /** Sets the open book again, at the same words. */
    fun resize(size: Float) {
        val b = book ?: return
        val old = b.doc as? EpubDoc ?: return
        textSize = size
        prefs.edit().putFloat("text", size).apply()
        viewModelScope.launch {
            val place = withContext(worker) { old.key(page) }
            val doc = withContext(worker) { runCatching { EpubDoc(b.item.file, setting(), face()) }.getOrNull() } ?: return@launch
            page = withContext(worker) { doc.pageOf(place) }
            book = Book(b.item, doc, b.binder)
            withContext(worker) { old.close() }
        }
    }

    fun onPage(at: Int, last: Int, rest: Float?) {
        // The same page again, now alone, because the tablet was turned or the page enlarged: the other was seen all the same
        seen = if (at == page) maxOf(seen, last) else last
        if (at != page) point = null
        page = at
        this.rest = rest
        keepPlace()
    }

    private fun keepPlace() {
        val b = book ?: return
        // A comic is finished when its last page was seen, also on the right of another
        val at = if (b.item.kind == Kind.COMIC && seen == b.doc.count - 1) seen else page
        val rest = rest
        val place = point?.takeIf { at == page } ?: b.doc.key(at.coerceIn(0, b.doc.count - 1))
        viewModelScope.launch(worker) { runCatching { library.leave(b.item.file, at, b.doc.count, place, rest) } }
    }

    private var saving: Job? = null

    fun onEdited() {
        edits++
        saving?.cancel()
        saving = viewModelScope.launch {
            delay(2000)
            save()
        }
    }

    suspend fun save() {
        val b = book ?: return
        unsaved = withContext(NonCancellable + worker) { runCatching { b.binder.save() }.onFailure { Log.e("Carta", "Not saved", it) }.isFailure }
    }

    /** When the app is left: there may be no later. */
    fun saveNow() {
        saving?.cancel()
        viewModelScope.launch { save() }
    }

    private suspend fun shut() {
        val b = book ?: return
        saving?.cancel()
        save()
        book = null
        withContext(NonCancellable + worker) { b.doc.close() }
    }

    fun close() {
        viewModelScope.launch {
            shut()
            look()
        }
    }

    override fun onCleared() {
        val b = book ?: return
        Thread {
            runCatching { b.binder.save() }
            b.doc.close()
        }.start()
    }

    /** Runs on the thread of the documents, then gives the page to draw again. */
    fun pages(work: (Binder) -> Int, then: (Int) -> Unit) {
        val b = book ?: return
        viewModelScope.launch {
            val at = withContext(worker) { work(b.binder) }
            // One cannot go back to a page that is no longer there
            if (book === b && b.doc is NotebookDoc) jumps = jumps.filter { id -> b.binder.leaves.any { it.id == id } }
            onEdited()
            then(at)
        }
    }

    class Passage(val page: Int, val mark: Mark)

    /** All that has been marked in the open book, in order. */
    suspend fun marked(): List<Passage> {
        val b = book ?: return emptyList()
        return withContext(worker) {
            b.binder.written().flatMap { key ->
                val sheet = b.binder.sheet(key)
                sheet.marks.map { m -> Passage(b.doc.pageOf(if (b.doc is EpubDoc) key.removePrefix("chapter-") + ":" + m.start else key), m) }
            }.sortedWith(compareBy({ it.page }, { it.mark.start }))
        }
    }

    /** The first page from here on where the text is found, going around once. */
    suspend fun find(text: String, from: Int, onPage: (Int) -> Unit): Int? {
        val b = book ?: return null
        val n = b.doc.count
        for (i in 0 until n) {
            val p = (from + i) % n
            if (i % 10 == 9) onPage(p)
            if (withContext(worker) { runCatching { b.doc.search(p, text).isNotEmpty() }.getOrDefault(false) }) return p
        }
        return null
    }

    /** What is being made ready to be shared, and whether that failed. */
    var preparing by mutableStateOf(false)
        private set
    var unprepared by mutableStateOf(false)

    /** Whether there is something to share beside the file: only a PDF can take it with it. */
    fun annotated() = book?.let { it.item.kind == Kind.PDF && it.binder.written().isNotEmpty() } == true

    /** The file to share: a notebook as a PDF, a PDF with its notes if they are wanted, the rest as it is. */
    suspend fun export(notes: Boolean): File? {
        val b = book ?: return null
        if (b.item.kind != Kind.NOTEBOOK && !(notes && b.item.kind == Kind.PDF)) return b.item.file
        preparing = true
        return try {
            made(b).also { if (it == null) unprepared = true }
        } finally {
            preparing = false
        }
    }

    private suspend fun made(b: Book): File? {
        return withContext(worker) {
            runCatching {
                // Each by itself: who has got the one before may still be reading it
                val shared = File(getApplication<Application>().cacheDir, "share")
                shared.listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > DAY) it.deleteRecursively() }
                val out = File(shared, "${UUID.randomUUID()}/${Library.clean(b.item.title)}.pdf")
                out.parentFile!!.mkdirs()
                if (b.item.kind == Kind.PDF) {
                    PdfNotes.write(b.item.file, out, b.binder.written().associate { b.doc.pageOf(it) to b.binder.sheet(it) })
                    return@runCatching out
                }
                val pdf = PdfDocument()
                val paint = Covers.ink()
                b.binder.leaves.forEachIndexed { i, leaf ->
                    val p = pdf.startPage(PdfDocument.PageInfo.Builder(NotebookDoc.WIDTH.toInt(), NotebookDoc.HEIGHT.toInt(), i + 1).create())
                    NotebookDoc.paper(p.canvas, leaf.paper)
                    b.binder.sheet(leaf.id).strokes.forEach { it.draw(p.canvas, paint) }
                    pdf.finishPage(p)
                }
                FileOutputStream(out).use(pdf::writeTo)
                pdf.close()
                out
            }.onFailure { Log.w("Carta", "Not exported", it) }.getOrNull()
        }
    }

    /** A small picture of a page of the open book, with what is written on it. */
    suspend fun preview(page: Int): Bitmap? {
        val b = book ?: return null
        val width = (PREVIEW_WIDTH * getApplication<Application>().resources.displayMetrics.density).toInt()
        return withContext(worker) {
            runCatching {
                val size = b.doc.size(page)
                val s = minOf(width / size.x, width * 4 / 3 / size.y)
                val m = Matrix().apply { setScale(s, s) }
                Bitmap.createBitmap(maxOf(1, (size.x * s).toInt()), maxOf(1, (size.y * s).toInt()), Bitmap.Config.ARGB_8888).also { out ->
                    out.eraseColor(Color.WHITE)
                    b.doc.draw(page, out, m)
                    val paint = Covers.ink()
                    Canvas(out).run {
                        concat(m)
                        b.sheet(page).strokes.forEach { it.draw(this, paint) }
                    }
                }
            }.getOrNull()
        }
    }

    suspend fun cover(item: Item): Bitmap? = withContext(covers) { pictures.of(item) }

    enum class ToolKind { PEN, MARKER, ERASER, LASSO }

    companion object {
        const val PREVIEW_WIDTH = 420
        const val DAY = 24 * 3600 * 1000L
        const val CONTRASTS = 5
    }
}
