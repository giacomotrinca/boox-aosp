package org.booxaosp.carta.data

import android.content.Context
import android.os.Environment
import org.booxaosp.carta.doc.Kind
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest

/** Something in the library, with the place where it was left; [rest] is how much of the page was still to be read, if it went down. */
data class Item(val file: File, val kind: Kind, val title: String, val opened: Long, val page: Int, val count: Int, val place: String?, val rest: Float? = null) {
    val path: String get() = file.path
}

/** Files in ordinary folders. What is ours is only the place where each was left. */
class Library(context: Context) {
    private val prefs = context.getSharedPreferences("places", Context.MODE_PRIVATE)
    private val cache = context.cacheDir

    /** All that can be opened, the last used first. */
    fun items(): List<Item> = FOLDERS.asSequence().map { File(ROOT, it) }.flatMap { folder ->
        folder.walkTopDown().maxDepth(6).onEnter { !it.name.startsWith(".") && it != BIN && it != MARKS && it != CHAPTERS }.filter { it.isFile && !it.name.startsWith(".") }
    }.distinctBy { it.path }.mapNotNull(::item).sortedByDescending { it.opened }.toList()

    /** The same, with the chapters of each comic together. */
    fun pieces(): List<Piece> = pieces(items(), LOOSE)

    /** The chapter after or before this one, as the folder is now: Manga may have just put it there. */
    fun beside(comic: File, forward: Boolean): Item? {
        val story = story(comic).takeIf { it != comic } ?: return null
        val chapters = story.listFiles().orEmpty().filter { it.isFile && !it.name.startsWith(".") }.mapNotNull(::item)
        return pieces(chapters, LOOSE).firstNotNullOfOrNull { (it as? Series)?.beside(comic.path, forward) }
    }

    fun item(file: File): Item? {
        val kind = when (file.extension.lowercase()) {
            "pdf" -> Kind.PDF
            "epub" -> Kind.EPUB
            "cbz" -> Kind.COMIC
            Binder.EXTENSION -> if (file.parentFile == MARKS) return null else Kind.NOTEBOOK
            else -> return null
        }
        val p = prefs.getString(file.path, null)?.let { runCatching { JSONObject(it) }.getOrNull() }
        return Item(
            file, kind, file.nameWithoutExtension.replace('_', ' '), p?.optLong("time") ?: file.lastModified(),
            p?.optInt("page") ?: 0, p?.optInt("count") ?: 0, p?.optString("place")?.ifEmpty { null }, p?.optDouble("rest")?.toFloat()?.takeUnless { it.isNaN() },
        )
    }

    /** Those that were opened here, the last one first. */
    fun recent(limit: Int): List<Item> = prefs.all.keys.map(::File).filter { it.isFile }.mapNotNull(::item).sortedByDescending { it.opened }.take(limit)

    fun leave(file: File, page: Int, count: Int, place: String, rest: Float? = null) = prefs.edit().putString(
        file.path, JSONObject().put("time", System.currentTimeMillis()).put("page", page).put("count", count).put("place", place).put("rest", rest?.toDouble() as Any?).toString(),
    ).apply()

    /** The marks of a book are found by what the file contains, so that they follow it when it is moved or renamed. */
    fun marks(book: File): Binder {
        val id = fingerprint(book)
        val old = MARKS.listFiles()?.firstOrNull { it.name.endsWith("-$id.${Binder.EXTENSION}") }
        val file = old ?: File(MARKS, "${book.nameWithoutExtension.take(60)}-$id.${Binder.EXTENSION}")
        return Binder(file, book.nameWithoutExtension).apply { source = book.name }
    }

    fun create(title: String, paper: Paper): File {
        val file = free(NOTEBOOKS, clean(title), Binder.EXTENSION)
        Binder(file, file.nameWithoutExtension).apply {
            add(0, paper)
            save()
        }
        return file
    }

    fun rename(item: Item, name: String): File? {
        val wanted = clean(name)
        if (wanted == item.file.nameWithoutExtension) return item.file
        val to = free(item.file.parentFile ?: return null, wanted, item.file.extension)
        if (!item.file.renameTo(to)) return null
        prefs.getString(item.path, null)?.let { prefs.edit().remove(item.path).putString(to.path, it).apply() }
        return to
    }

    /** To the bin, from where the file manager can take it back. The marks of a book stay where they are. */
    fun delete(item: Item): Boolean {
        val to = free(BIN, item.file.nameWithoutExtension, item.file.extension)
        return item.file.renameTo(to).also { if (it) prefs.edit().remove(item.path).apply() }
    }

    fun cover(item: Item) = File(cache, "covers/" + hash((item.path + item.file.lastModified() + (if (item.kind == Kind.NOTEBOOK) item.page else 0)).toByteArray()) + ".png")

    companion object {
        val ROOT: File = Environment.getExternalStorageDirectory()
        private val HOME = File(ROOT, "Documents/Carta")
        val NOTEBOOKS = File(HOME, "Quaderni")
        val MARKS = File(HOME, "Segni")
        val BIN = File(HOME, "Cestino")

        /** What Manga has downloaded to read by itself: hundreds of chapters, that would bury everything else. */
        private val CHAPTERS = File(ROOT, "Manga/downloads")
        private val FOLDERS = listOf("Documents", "Books", "Download", "Manga")

        /** Here things only arrive: what is in the same folder has nothing else in common. */
        private val LOOSE = FOLDERS.flatMapTo(HashSet()) { listOf(File(ROOT, it), File(ROOT, "$it/Telegram")) }

        /** What the chapters of a story have in common: their folder. A comic by itself has only its own file. */
        fun story(comic: File): File = comic.parentFile?.takeIf { it !in LOOSE } ?: comic

        /** The title of the story a chapter belongs to, null for a comic by itself. */
        fun series(comic: File): String? {
            val folder = story(comic).takeIf { it != comic } ?: return null
            // As in the library, see pieces()
            if (!ofManga(folder) && folder.listFiles().orEmpty().count { it.extension.equals("cbz", true) } < 2) return null
            return folder.name.replace('_', ' ')
        }

        fun holds(file: File) = FOLDERS.any { file.startsWith(File(ROOT, it)) }

        fun clean(name: String) = name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").trim().trimStart('.').take(120).ifBlank { "Senza nome" }

        fun free(folder: File, name: String, extension: String): File {
            folder.mkdirs()
            var file = File(folder, "$name.$extension")
            var n = 2
            while (file.exists()) file = File(folder, "$name ${n++}.$extension")
            return file
        }

        fun fingerprint(file: File): String = RandomAccessFile(file, "r").use { f ->
            val part = ByteArray(minOf(65536L, f.length()).toInt())
            val d = MessageDigest.getInstance("SHA-1")
            d.update(f.length().toString().toByteArray())
            f.readFully(part)
            d.update(part)
            f.seek(f.length() - part.size)
            f.readFully(part)
            d.update(part)
            hex(d.digest())
        }

        private fun hash(b: ByteArray) = hex(MessageDigest.getInstance("SHA-1").digest(b))

        private fun hex(b: ByteArray) = b.take(8).joinToString("") { "%02x".format(it) }
    }
}
