package org.booxaosp.carta.data

import org.booxaosp.carta.doc.Kind
import java.io.File

/** What stands on a shelf: a document by itself, or the chapters of one story together. */
sealed interface Piece {
    val title: String
    val kind: Kind
    val opened: Long
}

data class Single(val item: Item) : Piece {
    override val title get() = item.title
    override val kind get() = item.kind
    override val opened get() = item.opened
}

/** A folder of comics, in the order in which they are read. The files stay where they are: Manga looks for its own there. */
data class Series(val folder: File, val chapters: List<Item>) : Piece {
    override val title = folder.name.replace('_', ' ')
    override val kind get() = Kind.COMIC
    override val opened = chapters.maxOf { it.opened }

    /** The chapter after or before this one. */
    fun beside(path: String, forward: Boolean): Item? = chapters.indexOfFirst { it.path == path }.let { if (it < 0) null else chapters.getOrNull(if (forward) it + 1 else it - 1) }

    fun has(text: String) = title.contains(text, true) || chapters.any { it.title.contains(text, true) }

    /** Where one is: the chapter opened last, or the one after it when that was finished. Null if none was opened. */
    val at: Int? = chapters.indices.filter { chapters[it].count > 0 }.maxByOrNull { chapters[it].opened }
        ?.let { if (chapters[it].finished && it < chapters.lastIndex) it + 1 else it }
}

val Item.finished get() = count > 0 && page >= count - 1 && (rest ?: 0f) == 0f

/**
 * Comics of the same folder become one series, the last used first. In the [loose] folders each file is by itself. One
 * comic alone in a folder is a series only if Manga has put it there, since then its name is no more than a number.
 */
fun pieces(items: List<Item>, loose: Set<File>): List<Piece> {
    val series = items.filter { it.kind == Kind.COMIC }.groupBy { it.file.parentFile }.mapNotNull { (folder, chapters) ->
        if (folder == null || folder in loose || chapters.size == 1 && !ofManga(folder)) null
        else Series(folder, chapters.sortedWith(compareBy<Item, String>(NATURAL) { inOrder(it.file.nameWithoutExtension) }.thenBy { it.path }))
    }
    val taken = series.flatMapTo(HashSet()) { s -> s.chapters.map { it.path } }
    return (items.filter { it.path !in taken }.map(::Single) + series).sortedByDescending { it.opened }
}

/** downloads/source/title, or local/title. */
internal fun ofManga(folder: File) = folder.parentFile?.name == "local" || folder.parentFile?.parentFile?.name == "downloads"

/** Manga may write who translated a chapter before its name, and a code after it: Group_Chapter 12_a1b2c3. */
private fun inOrder(name: String) = name.replace(CODE, "").replace(GROUP, "")
private val CODE = Regex("_[0-9a-f]{6}$")
private val GROUP = Regex("^[^_\\d]*_(?=\\S.*\\d|\\d)")

private val PARTS = Regex("\\d+|\\D+")

/** Numbers by their value: 9, 09.5, 10, 100. */
val NATURAL: Comparator<String> = Comparator { a, b ->
    val x = PARTS.findAll(a).map { it.value }.toList()
    val y = PARTS.findAll(b).map { it.value }.toList()
    x.zip(y).firstNotNullOfOrNull { (p, q) -> part(p, q).takeIf { it != 0 } } ?: (x.size - y.size).takeIf { it != 0 } ?: a.compareTo(b)
}

private fun part(a: String, b: String): Int {
    if (!a[0].isDigit() || !b[0].isDigit()) return a.compareTo(b, ignoreCase = true)
    val x = a.trimStart('0')
    val y = b.trimStart('0')
    return if (x.length != y.length) x.length - y.length else x.compareTo(y)
}
