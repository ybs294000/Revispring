package com.studyapp.engine

import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.parser.Parser
import org.commonmark.renderer.html.HtmlRenderer
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode
import org.jsoup.safety.Cleaner
import org.jsoup.safety.Safelist
import java.util.UUID

data class MathRange(val start: Int, val end: Int, val tex: String, val display: Boolean)
data class RenderedRichText(val html: String, val mediaIds: Set<String>, val mathCount: Int, val notices: List<String>, val images: Map<String, String> = emptyMap())

/** Delimiter scanning deliberately skips fenced/inline code and never evaluates TeX. */
object MathText {
    fun ranges(text: String): List<MathRange> {
        val result = mutableListOf<MathRange>()
        var i = 0
        val escapedAt = BooleanArray(text.length)
        var slashes = 0
        text.forEachIndexed { at, c -> escapedAt[at] = slashes % 2 == 1; slashes = if (c == '\\') slashes + 1 else 0 }
        fun escaped(at: Int): Boolean = escapedAt[at]
        val closing = mutableMapOf<String, List<Int>>()
        fun nextClosing(delimiter: String, from: Int): Int {
            val positions = closing.getOrPut(delimiter) {
                buildList {
                    var at = text.indexOf(delimiter)
                    while (at >= 0) { if (!escaped(at)) add(at); at = text.indexOf(delimiter, at + delimiter.length) }
                }
            }
            val found = positions.binarySearch(from)
            return positions.getOrNull(if (found >= 0) found else -found - 1) ?: -1
        }
        while (i < text.length) {
            if (i == 0 || text[i - 1] == '\n') {
                var marker = i
                while (marker < text.length && marker - i < 4 && text[marker] == ' ') marker++
                if (marker - i == 4) { i = text.indexOf('\n', marker).let { if (it < 0) text.length else it + 1 }; continue }
                val c = text.getOrNull(marker)
                var n = 0
                if (c == '`' || c == '~') while (marker + n < text.length && text[marker + n] == c) n++
                if (n >= 3) {
                    val fence = c.toString().repeat(n)
                    val close = Regex("(?m)^ {0,3}" + Regex.escape(fence) + c + "*[ \\t]*\\r?$").find(text, marker + n)
                    i = close?.range?.last?.plus(1) ?: text.length
                    continue
                }
            }
            if (text[i] == '`' && !escaped(i)) {
                var n = 1; while (i + n < text.length && text[i + n] == '`') n++
                val close = text.indexOf("`".repeat(n), i + n)
                if (close >= 0) { i = close + n; continue }
            }
            val delimiter = when {
                escaped(i) -> null
                text.startsWith("$$", i) -> "$$" to "$$"
                text.startsWith("\\[", i) -> "\\[" to "\\]"
                text.startsWith("\\(", i) -> "\\(" to "\\)"
                text.startsWith("[latex]", i) -> "[latex]" to "[/latex]"
                text[i] == '$' && i + 1 < text.length && !text[i + 1].isWhitespace() -> "$" to "$"
                else -> null
            }
            if (delimiter == null) { i++; continue }
            val (open, close) = delimiter
            val start = i + open.length
            val end = nextClosing(close, start)
            val display = open != "$" && open != "\\("
            if (end < 0 || (!display && '\n' in text.substring(start, end)) || (open == "$" && (end == start || text[end - 1].isWhitespace() || (end + 1 < text.length && text[end + 1].isDigit())))) { i++; continue }
            result += MathRange(i, end + close.length, text.substring(start, end), display)
            i = end + close.length
        }
        return result
    }
}

object RichText {
    private val extensions = listOf(TablesExtension.create(), StrikethroughExtension.create())
    private val parser = Parser.builder().extensions(extensions).build()
    private val renderer = HtmlRenderer.builder().extensions(extensions).build()
    private fun safelist() = Safelist().addTags("p", "br", "strong", "b", "em", "i", "del", "s", "code", "pre", "h1", "h2", "h3", "h4", "h5", "h6", "ul", "ol", "li", "blockquote", "hr", "table", "thead", "tbody", "tr", "th", "td", "sub", "sup", "div", "span", "img")
        .addAttributes("img", "src", "alt", "title").addProtocols("img", "src", "media")
        .addTags("a").addAttributes("a", "href").addProtocols("a", "href", "note")

    /** Only whitelisted structure leaves this boundary; event handlers/styles/remote resources do not. */
    fun render(source: String): RenderedRichText {
        require(source.length <= 200000) { "Content is too long to render" }
        val ranges = MathText.ranges(source)
        require(ranges.size <= 500) { "Use at most 500 formulas per field" }
        val prefix = "RVMATH" + UUID.randomUUID().toString().replace("-", "") + "X"
        val maths = ranges.mapIndexed { index, range -> (prefix + index + "END") to range }.toMap()
        val protected = buildString {
            var at = 0
            ranges.forEachIndexed { index, range -> append(source.substring(at, range.start)); append(prefix + index + "END"); at = range.end }
            append(source.substring(at))
        }
        val raw = Jsoup.parseBodyFragment(renderer.render(parser.parse(protected)))
        // Formula placeholders inside image descriptions/titles are attributes, not rendered
        // text nodes. Preserve their original source instead of leaking opaque scanner tokens.
        val attributeToken = Regex(Regex.escape(prefix) + "[0-9]+END")
        raw.allElements.forEach { element -> element.attributes().toList().forEach { attr ->
            if (attr.value.contains(prefix)) element.attr(attr.key, attributeToken.replace(attr.value) { match ->
                maths[match.value]?.let { source.substring(it.start, it.end) } ?: match.value
            })
        } }
        val notices = linkedSetOf<String>()
        if (raw.select("script,iframe,object,embed,form,input,button,link,style,base,meta").isNotEmpty() || raw.allElements.any { e -> e.attributes().any { it.key.startsWith("on", true) } }) notices += "Executable or unsupported HTML was removed."
        raw.select("script,iframe,object,embed,form,input,button,link,style,base,meta").remove()
        // Record all image sources before cleaning, because protocols other than local media are removed.
        val imageSources = raw.select("img").map { it.attr("src") to it.attr("alt") }
        if (imageSources.any { !it.first.startsWith("media:") }) notices += "External or missing images are not loaded. Import image files locally."
        val clean = Cleaner(safelist()).clean(raw)
        clean.outputSettings().prettyPrint(false)
        clean.select("a").forEach { link ->
            val target = NoteLinks.target(link.attr("href"))
            if (target == null) link.unwrap() else link.attr("href", "note:$target")
        }
        val ids = linkedSetOf<String>()
        val images = linkedMapOf<String, String>()
        clean.select("img").forEach { image ->
            val src = image.attr("src")
            val id = src.removePrefix("media:")
            if (src.startsWith("media:") && validMediaId(id)) {
                ids += id
                image.attr("src", "https://appassets.androidplatform.net/media/$id").attr("data-media-id", id)
                if (image.attr("alt").isBlank()) image.attr("alt", "Study image")
                images.putIfAbsent(id, image.attr("alt"))
            } else {
                val label = image.attr("alt").ifBlank { "Image" }
                image.replaceWith(Element("span").addClass("missing-media").text("[$label — image unavailable]"))
                if (src.startsWith("media:")) notices += "An image reference has an invalid identifier."
            }
        }
        fun replaceMath(element: Element) {
            element.childNodes().toList().forEach { node ->
                if (node is Element) replaceMath(node)
                else if (node is TextNode && node.wholeText.contains(prefix)) {
                    val text = node.wholeText
                    val pattern = Regex(Regex.escape(prefix) + "[0-9]+END")
                    var at = 0
                    pattern.findAll(text).forEach { match ->
                        node.before(TextNode(text.substring(at, match.range.first)))
                        val range = maths[match.value]
                        // Keep phrasing markup valid inside Markdown paragraphs; KaTeX applies
                        // display layout itself. A div here makes browsers reparent the paragraph.
                        if (range == null) node.before(TextNode(match.value)) else node.before(Element("span").addClass("math-source").attr("data-tex", range.tex).attr("data-display", range.display.toString()))
                        at = match.range.last + 1
                    }
                    node.before(TextNode(text.substring(at))); node.remove()
                }
            }
        }
        replaceMath(clean.body())
        return RenderedRichText(clean.body().html(), ids, clean.select(".math-source").size, notices.toList(), images)
    }

    /** Validates structural media references without treating code examples as embedded images. */
    fun mediaIds(source: String): Set<String> = if (!source.contains("media:", ignoreCase = true)) emptySet() else render(source).let { result ->
        require(result.notices.none { it == "An image reference has an invalid identifier." }) { "Invalid image reference" }
        result.mediaIds
    }
}
