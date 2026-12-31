package org.booxaosp.carta.doc

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.text.LineBreaker
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.AlignmentSpan
import android.text.style.ImageSpan
import android.text.style.LeadingMarginSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.style.SubscriptSpan
import android.text.style.SuperscriptSpan
import android.text.style.TypefaceSpan
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.StringReader
import java.util.Locale
import java.util.zip.ZipFile

/** How a book without pages of its own is set. Sizes are pixels of the screen. */
data class Setting(val width: Int, val height: Int, val margin: Int, val size: Float, val leading: Float = 1.5f)

/**
 * A book set by us: the text of each chapter in one layout, cut in pages between two lines. The style sheet of the book
 * is not read. What counts is kept: titles, emphasis, quotes, lists, pictures.
 */
class EpubDoc(file: File, private val setting: Setting, face: Typeface) : Doc {
    private class Chapter(val path: String, val layout: StaticLayout, val anchors: Map<String, Int>)
    private class Leaf(val chapter: Int, val top: Int, val bottom: Int, val start: Int)

    private val zip = ZipFile(file)
    private val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
        typeface = face
        textSize = setting.size
        color = Color.BLACK
    }
    private val inner = setting.width - 2 * setting.margin
    private val tall = setting.height - 2 * setting.margin
    private val chapters: List<Chapter>
    private val leaves = ArrayList<Leaf>()
    var title: String? = null
        private set
    private var locale: Locale = Locale.getDefault()

    init {
        try {
            chapters = spine().mapNotNull(::chapter)
            chapters.forEachIndexed { i, c -> cut(i, c.layout) }
            if (leaves.isEmpty()) throw java.io.IOException("Empty book")
        } catch (e: Exception) {
            zip.close()
            throw e
        }
    }

    override val count get() = leaves.size

    override fun size(page: Int) = PointF(setting.width.toFloat(), setting.height.toFloat())

    // The book

    private fun read(path: String) = zip.getEntry(path)?.let { e -> zip.getInputStream(e).use { it.readBytes() } }

    private fun parser(xml: String): XmlPullParser = XmlPullParserFactory.newInstance().newPullParser().apply {
        setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        runCatching { setFeature("http://xmlpull.org/v1/doc/features.html#relaxed", true) }
        setInput(StringReader(xml))
    }

    private fun spine(): List<String> {
        val container = String(read("META-INF/container.xml") ?: throw java.io.IOException("Not an EPUB"))
        val opf = Regex("full-path\\s*=\\s*[\"']([^\"']+)").find(container)?.groupValues?.get(1) ?: throw java.io.IOException("Not an EPUB")
        val p = parser(String(read(opf) ?: throw java.io.IOException("Not an EPUB")))
        val items = HashMap<String, String>()
        val order = ArrayList<String>()
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            if (p.eventType != XmlPullParser.START_TAG) continue
            when (p.name.substringAfter(':')) {
                "title" -> if (title == null) title = p.nextText().trim().ifEmpty { null }
                "language" -> p.nextText().trim().let { if (it.isNotEmpty()) locale = Locale.forLanguageTag(it) }
                "item" -> items[p.getAttributeValue(null, "id") ?: ""] = p.getAttributeValue(null, "href") ?: ""
                "itemref" -> order += p.getAttributeValue(null, "idref") ?: ""
            }
        }
        paint.textLocale = locale
        return order.mapNotNull { items[it] }.map { resolve(opf, it) }
    }

    private fun chapter(path: String): Chapter? {
        val text = SpannableStringBuilder()
        val anchors = HashMap<String, Int>()
        runCatching { fill(text, anchors, path, String(read(path) ?: return null)) }
        while (text.isNotEmpty() && text.last().isWhitespace()) text.delete(text.length - 1, text.length)
        if (text.isEmpty()) return null
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, inner)
            .setLineSpacing(0f, setting.leading)
            .setIncludePad(false)
            .setBreakStrategy(LineBreaker.BREAK_STRATEGY_HIGH_QUALITY)
            .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_FULL)
            .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_FULL)
            .setJustificationMode(LineBreaker.JUSTIFICATION_MODE_INTER_WORD)
            .build()
        return Chapter(path, layout, anchors)
    }

    private fun fill(out: SpannableStringBuilder, anchors: MutableMap<String, Int>, path: String, xml: String) {
        val p = parser(xml.replace("&nbsp;", "\u00a0"))
        val open = ArrayList<Pair<String, Int>>()
        var hidden = 0
        var fresh = true // at the beginning of a block, where spaces do not count

        fun block() {
            while (out.isNotEmpty() && out.last() == ' ') out.delete(out.length - 1, out.length)
            if (out.isNotEmpty() && out.last() != '\n') out.append('\n')
            fresh = true
        }

        fun span(from: Int, vararg what: Any) {
            if (out.length > from) what.forEach { out.setSpan(it, from, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
        }

        while (true) {
            when (runCatching { p.nextToken() }.getOrElse { return }) {
                XmlPullParser.END_DOCUMENT -> return
                XmlPullParser.START_TAG -> {
                    val tag = p.name.lowercase().substringAfter(':')
                    if (tag in HIDDEN) hidden++
                    if (tag in BLOCKS) block()
                    p.getAttributeValue(null, "id")?.let { anchors[it] = out.length }
                    if (tag == "li") {
                        out.append("\u2022\u2002")
                        fresh = true
                    }
                    if (tag == "br" && out.isNotEmpty()) {
                        out.append('\n')
                        fresh = true
                    }
                    if (tag == "img" || tag == "image") {
                        val src = p.getAttributeValue(null, "src") ?: p.getAttributeValue(null, "xlink:href") ?: p.getAttributeValue(null, "href")
                        src?.let { picture(resolve(path, it)) }?.let {
                            val from = out.length
                            out.append('\ufffc')
                            span(from, it)
                            fresh = false
                        }
                    }
                    open += tag to out.length
                }
                XmlPullParser.END_TAG -> {
                    val tag = p.name.lowercase().substringAfter(':')
                    val at = open.indexOfLast { it.first == tag }
                    if (at < 0) continue
                    val from = open[at].second
                    while (open.size > at) open.removeAt(open.size - 1)
                    if (tag in HIDDEN) hidden--
                    when (tag) {
                        "b", "strong" -> span(from, StyleSpan(Typeface.BOLD))
                        "i", "em", "cite", "dfn" -> span(from, StyleSpan(Typeface.ITALIC))
                        "sup" -> span(from, SuperscriptSpan(), RelativeSizeSpan(.7f))
                        "sub" -> span(from, SubscriptSpan(), RelativeSizeSpan(.7f))
                        "code", "pre", "tt" -> span(from, TypefaceSpan("monospace"), RelativeSizeSpan(.9f))
                        "h1", "h2", "h3", "h4", "h5", "h6" -> {
                            val size = when (tag) { "h1" -> 1.6f; "h2" -> 1.35f; "h3" -> 1.15f; else -> 1f }
                            out.append("\n")
                            span(from, StyleSpan(Typeface.BOLD), RelativeSizeSpan(size), AlignmentSpan.Standard(Layout.Alignment.ALIGN_NORMAL))
                        }
                        "p" -> span(from, LeadingMarginSpan.Standard(if (from == 0 || out[from - 1] != '\n') 0 else (setting.size * 1.2f).toInt(), 0))
                        "li" -> span(from, LeadingMarginSpan.Standard(0, setting.size.toInt()))
                        "blockquote" -> span(from, LeadingMarginSpan.Standard((setting.size * 2).toInt()))
                    }
                    if (tag in BLOCKS) block()
                }
                XmlPullParser.TEXT, XmlPullParser.CDSECT -> if (hidden == 0) {
                    val pre = open.any { it.first == "pre" }
                    for (c in p.text.orEmpty()) {
                        val space = c.isWhitespace() && c != '\u00a0'
                        if (space && !pre) {
                            if (!fresh && out.isNotEmpty() && out.last() != ' ') out.append(' ')
                        } else {
                            out.append(c)
                            fresh = false
                        }
                    }
                }
                XmlPullParser.ENTITY_REF -> if (hidden == 0) {
                    val c = p.text ?: ENTITIES[p.name]
                    if (c != null) {
                        out.append(c)
                        fresh = false
                    }
                }
            }
        }
    }

    private fun picture(path: String): ImageSpan? {
        val bytes = read(path) ?: return null
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        if (o.outWidth <= 0) return null
        val scale = minOf(inner / o.outWidth.toFloat(), (tall - 2 * setting.size) / o.outHeight, 3f)
        val image = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
            inSampleSize = ComicDoc.sample(scale)
            inPreferredConfig = Bitmap.Config.RGB_565
        }) ?: return null
        @Suppress("DEPRECATION")
        val drawable = BitmapDrawable(image)
        drawable.setBounds(0, 0, (o.outWidth * scale).toInt(), (o.outHeight * scale).toInt())
        return ImageSpan(drawable)
    }

    private fun cut(chapter: Int, layout: StaticLayout) {
        var line = 0
        while (line < layout.lineCount) {
            val top = layout.getLineTop(line)
            var last = line
            while (last + 1 < layout.lineCount && layout.getLineBottom(last + 1) - top <= tall) last++
            leaves += Leaf(chapter, top, layout.getLineBottom(last), layout.getLineStart(line))
            line = last + 1
        }
    }

    // The page

    override fun draw(page: Int, into: Bitmap, matrix: Matrix) {
        val leaf = leaves[page]
        Canvas(into).apply {
            concat(matrix)
            translate(setting.margin.toFloat(), (setting.margin - leaf.top).toFloat())
            clipRect(-setting.margin, leaf.top, inner + setting.margin, leaf.bottom)
            chapters[leaf.chapter].layout.draw(this)
        }
    }

    override fun passage(page: Int, from: PointF, to: PointF): Passage? {
        val leaf = leaves[page]
        val layout = chapters[leaf.chapter].layout
        var a = offset(leaf, layout, from) ?: return null
        var b = offset(leaf, layout, to) ?: return null
        if (a > b) a = b.also { b = a }
        val text = layout.text
        while (a > 0 && !text[a - 1].isWhitespace()) a--
        while (b < text.length && !text[b].isWhitespace()) b++
        while (a < b && text[a].isWhitespace()) a++
        while (b > a && text[b - 1].isWhitespace()) b--
        return if (a < b) Passage(a, b, text.subSequence(a, b).toString(), boxes(leaf, layout, a, b)) else null
    }

    private fun offset(leaf: Leaf, layout: Layout, p: PointF): Int? {
        val y = p.y - setting.margin + leaf.top
        if (y < leaf.top || y >= leaf.bottom) return null
        return layout.getOffsetForHorizontal(layout.getLineForVertical(y.toInt()), p.x - setting.margin)
    }

    private fun boxes(leaf: Leaf, layout: Layout, start: Int, end: Int): List<RectF> {
        val out = ArrayList<RectF>()
        for (line in layout.getLineForOffset(start)..layout.getLineForOffset(maxOf(start, end - 1))) {
            if (layout.getLineTop(line) < leaf.top || layout.getLineBottom(line) > leaf.bottom) continue
            val a = maxOf(start, layout.getLineStart(line))
            val b = minOf(end, layout.getLineVisibleEnd(line))
            if (a >= b) continue
            val right = if (b >= layout.getLineVisibleEnd(line)) layout.getLineRight(line) else layout.getPrimaryHorizontal(b)
            val base = layout.getLineBaseline(line).toFloat()
            out += RectF(layout.getPrimaryHorizontal(a), base - setting.size * .8f, right, base + setting.size * .22f).apply {
                offset(setting.margin.toFloat(), (setting.margin - leaf.top).toFloat())
            }
        }
        return out
    }

    /** The lines of a mark, found again after the book has been set in another size. */
    fun boxes(page: Int, start: Int, end: Int) = leaves[page].let { boxes(it, chapters[it.chapter].layout, start, end) }

    override fun search(page: Int, text: String): List<RectF> {
        val leaf = leaves[page]
        val layout = chapters[leaf.chapter].layout
        val end = leaves.getOrNull(page + 1)?.takeIf { it.chapter == leaf.chapter }?.start ?: layout.text.length
        val out = ArrayList<RectF>()
        var at = layout.text.indexOf(text, leaf.start, true)
        while (at in 0 until end) {
            out += boxes(leaf, layout, at, at + text.length)
            at = layout.text.indexOf(text, at + 1, true)
        }
        return out
    }

    /** Chapter and character: the same place whatever the size of the text. */
    override fun key(page: Int) = leaves[page].let { "${it.chapter}:${it.start}" }

    override fun pageOf(key: String): Int {
        val chapter = key.substringBefore(':').toIntOrNull() ?: return 0
        val at = key.substringAfter(':', "0").toIntOrNull() ?: 0
        return leaves.indexOfLast { it.chapter < chapter || it.chapter == chapter && it.start <= at }.coerceAtLeast(0)
    }

    fun chapterOf(page: Int) = leaves[page].chapter

    override fun close() = zip.close()

    private companion object {
        val HIDDEN = setOf("head", "script", "style", "title")
        val BLOCKS = setOf("p", "div", "section", "article", "h1", "h2", "h3", "h4", "h5", "h6", "ul", "ol", "li", "blockquote", "pre", "tr", "table", "figure", "figcaption", "hr", "header", "footer", "aside", "dl", "dt", "dd", "body")
        val ENTITIES = mapOf("mdash" to "\u2014", "ndash" to "\u2013", "hellip" to "\u2026", "laquo" to "\u00ab", "raquo" to "\u00bb", "ldquo" to "\u201c", "rdquo" to "\u201d", "lsquo" to "\u2018", "rsquo" to "\u2019", "egrave" to "\u00e8", "eacute" to "\u00e9", "agrave" to "\u00e0", "ograve" to "\u00f2", "ugrave" to "\u00f9", "igrave" to "\u00ec", "Egrave" to "\u00c8", "copy" to "\u00a9", "deg" to "\u00b0", "shy" to "\u00ad")

        fun resolve(base: String, href: String): String {
            val parts = ArrayList<String>()
            val clean = java.net.URLDecoder.decode(href.substringBefore('#').replace("+", "%2B"), "UTF-8")
            for (s in (base.substringBeforeLast('/', "") + "/" + clean).split('/')) when (s) {
                "", "." -> Unit
                ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.size - 1)
                else -> parts += s
            }
            return parts.joinToString("/")
        }
    }
}
