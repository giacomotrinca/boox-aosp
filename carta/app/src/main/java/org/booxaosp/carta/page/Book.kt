package org.booxaosp.carta.page

import android.graphics.RectF
import org.booxaosp.carta.data.Binder
import org.booxaosp.carta.data.Item
import org.booxaosp.carta.data.Mark
import org.booxaosp.carta.data.Sheet
import org.booxaosp.carta.data.Stroke
import org.booxaosp.carta.doc.Doc
import org.booxaosp.carta.doc.EpubDoc
import org.booxaosp.carta.doc.Kind
import org.booxaosp.carta.doc.StripDoc

/** What was added and what was taken away: done and undone in the same way. */
class Edit(val key: String, val gone: List<Stroke> = emptyList(), val added: List<Stroke> = emptyList(), val lost: List<Mark> = emptyList(), val marked: List<Mark> = emptyList()) {
    fun inverse() = Edit(key, added, gone, marked, lost)
}

/** An open document with what is written on it. */
class Book(val item: Item, val doc: Doc, val binder: Binder) {
    /** Two of its pages fit side by side. Not those of a comic scanned with the book open. */
    val upright = doc.count > 1 && doc.size(1).let { it.x < it.y }

    /** In a printed book the first page stands alone, on the right. */
    private val lead = if (doc.count > 2 && (item.kind == Kind.PDF || item.kind == Kind.COMIC)) 1 else 0

    /** The two pages that are seen together with this one; one of them may not exist. */
    fun pair(page: Int): Pair<Int, Int> = ((page + lead) / 2 * 2 - lead).let { it to it + 1 }

    /** A book that is set for this screen has other pages on another one: a line of the pen would lose its place. */
    val writable get() = item.kind != Kind.EPUB && doc !is StripDoc
    private val done = ArrayList<Edit>()
    private val undone = ArrayList<Edit>()

    val canUndo get() = done.isNotEmpty()
    val canRedo get() = undone.isNotEmpty()

    /** A book that is set again has no fixed pages: its marks go with the chapter. */
    fun key(page: Int) = if (doc is EpubDoc) "chapter-${doc.chapterOf(page)}" else doc.key(page)

    fun sheet(page: Int): Sheet = binder.sheet(key(page))

    /** The marks to draw on a page, with their lines. */
    fun marks(page: Int, sheet: Sheet): List<Pair<Mark, List<RectF>>> = sheet.marks.mapNotNull { m ->
        val lines = if (doc is EpubDoc) doc.boxes(page, m.start, m.end) else m.lines
        if (lines.isEmpty()) null else m to lines
    }

    fun apply(sheet: Sheet, edit: Edit) {
        change(sheet, edit)
        done += edit
        if (done.size > 200) done.removeAt(0)
        undone.clear()
    }

    /** What has changed now: the contrary of what was done, so that the page erases and does not draw again. */
    fun undo(sheetOf: (String) -> Sheet): Edit? = done.removeLastOrNull()?.let {
        undone += it
        it.inverse().also { back -> change(sheetOf(back.key), back) }
    }

    fun redo(sheetOf: (String) -> Sheet): Edit? = undone.removeLastOrNull()?.also {
        change(sheetOf(it.key), it)
        done += it
    }

    private fun change(sheet: Sheet, e: Edit) {
        if (e.gone.isNotEmpty() || e.added.isNotEmpty()) sheet.strokes = sheet.strokes.filter { it !in e.gone } + e.added
        if (e.lost.isNotEmpty() || e.marked.isNotEmpty()) sheet.marks = sheet.marks.filter { it !in e.lost } + e.marked
        binder.touch()
    }
}
