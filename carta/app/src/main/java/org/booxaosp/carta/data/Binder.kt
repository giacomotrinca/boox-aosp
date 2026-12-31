package org.booxaosp.carta.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

enum class Paper { BLANK, DOTS, GRID, LINES, STAFF, TAB }

/**
 * The file where what is written by hand is kept: a zip with a page of JSON for each sheet, readable without this app.
 * A notebook is one of these; a book has one beside it, with its marks. Used from one thread at a time.
 */
class Binder(val file: File, var title: String) {
    class Leaf(val id: String, val paper: Paper)

    /** The pages of a notebook, in order. Empty for the marks of a book, whose sheets are named by the book. */
    val leaves = ArrayList<Leaf>()

    /** The book these marks belong to, if any. */
    var source: String? = null

    private val open = ConcurrentHashMap<String, Sheet>()
    private val stored: MutableSet<String> = ConcurrentHashMap.newKeySet()
    @Volatile private var changed = false

    init {
        if (file.exists()) ZipFile(file).use { zip ->
            zip.getEntry(META)?.let { e -> read(JSONObject(zip.getInputStream(e).use { String(it.readBytes()) })) }
            zip.entries().asSequence().filter { it.name.startsWith(PAGES) }.forEach { stored += name(it.name) }
        }
    }

    private fun read(o: JSONObject) {
        title = o.optString("title", title)
        source = o.optString("source").ifEmpty { null }
        val a = o.optJSONArray("pages") ?: return
        for (i in 0 until a.length()) a.getJSONObject(i).let { p ->
            leaves += Leaf(p.getString("id"), Paper.entries.firstOrNull { it.name.equals(p.optString("paper"), true) } ?: Paper.BLANK)
        }
    }

    fun sheet(id: String): Sheet = open.getOrPut(id) {
        if (id in stored) ZipFile(file).use { zip ->
            zip.getEntry(entry(id))?.let { e -> Sheet.of(zip.getInputStream(e).use { String(it.readBytes()) }) }
        } ?: Sheet() else Sheet()
    }

    /** The names of the sheets with something on them. */
    fun written(): List<String> = (stored + open.keys).filter { id -> open[id]?.isEmpty?.not() ?: true }

    fun touch() {
        changed = true
    }

    fun add(at: Int, paper: Paper): Leaf = Leaf(UUID.randomUUID().toString().take(8), paper).also {
        leaves.add(at, it)
        changed = true
    }

    fun remove(at: Int): Leaf = leaves.removeAt(at).also { changed = true }

    fun restore(at: Int, leaf: Leaf) {
        leaves.add(at, leaf)
        changed = true
    }

    /** Writes all of it beside the old file, then takes its place: a dead battery leaves one or the other, never half. */
    fun save() {
        if (!changed) return
        changed = false
        try {
            write()
        } catch (e: Exception) {
            changed = true
            throw e
        }
    }

    private fun write() {
        val keep = if (leaves.isEmpty()) written() else leaves.map { it.id }
        val fresh = File(file.path + ".new")
        file.parentFile?.mkdirs()
        val before = if (file.exists()) ZipFile(file) else null
        before.use { old ->
            FileOutputStream(fresh).use { raw ->
                val out = ZipOutputStream(raw)
                out.putNextEntry(ZipEntry(META))
                out.write(meta().toString(1).toByteArray())
                out.closeEntry()
                for (id in keep) {
                    val sheet = open[id]
                    val bytes = when {
                        sheet != null -> if (sheet.isEmpty) null else sheet.toJson().toByteArray()
                        else -> old?.getEntry(entry(id))?.let { e -> old.getInputStream(e).use { it.readBytes() } }
                    } ?: continue
                    out.putNextEntry(ZipEntry(entry(id)))
                    out.write(bytes)
                    out.closeEntry()
                }
                out.finish()
                out.flush()
                raw.fd.sync()
            }
        }
        if (!fresh.renameTo(file)) throw java.io.IOException("Cannot write $file")
        stored.clear()
        keep.forEach { id -> if (open[id]?.isEmpty != true) stored += id }
    }

    private fun meta() = JSONObject().put("format", 1).put("title", title).apply {
        source?.let { put("source", it) }
        put("pages", JSONArray().apply { leaves.forEach { put(JSONObject().put("id", it.id).put("paper", it.paper.name.lowercase())) } })
    }

    companion object {
        const val EXTENSION = "carta"
        private const val META = "meta.json"
        private const val PAGES = "pages/"

        private fun entry(id: String) = PAGES + java.net.URLEncoder.encode(id, "UTF-8") + ".json"

        private fun name(entry: String) = java.net.URLDecoder.decode(entry.removePrefix(PAGES).removeSuffix(".json"), "UTF-8")
    }
}
