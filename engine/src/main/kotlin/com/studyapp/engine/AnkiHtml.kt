package com.studyapp.engine

import java.net.URLDecoder
import java.util.UUID
import org.jsoup.Jsoup
import org.jsoup.nodes.Entities
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser

data class AnkiHtmlResult(val source: String, val warnings: List<String>)

/** Converts Anki HTML into editable local source, preserving TeX before HTML parsing. */
object AnkiHtml {
    fun convert(source: String, images: Map<String, MediaAsset>): AnkiHtmlResult {
        require(source.length <= 200_000) { "Anki field exceeds the rendering limit" }
        val warnings = linkedSetOf<String>()
        var normalized = source.replace("[\$\$]", "\\[").replace("[/\$\$]", "\\]").replace("[\$]", "\\(").replace("[/\$]", "\\)")
        normalized = Regex("<anki-mathjax\\b([^>]*)>([\\s\\S]*?)</anki-mathjax>", RegexOption.IGNORE_CASE).replace(normalized) {
            val display = Regex("block\\s*=\\s*['\"]?true", RegexOption.IGNORE_CASE).containsMatchIn(it.groupValues[1])
            if (display) "\\[${it.groupValues[2]}\\]" else "\\(${it.groupValues[2]}\\)"
        }
        normalized = Regex("\\[sound:([^]\\r\\n]+)]").replace(normalized) {
            warnings += "Audio is not playable in this release: ${it.groupValues[1]}"
            Entities.escape("[Audio unavailable: ${it.groupValues[1]}]")
        }
        val maths = MathText.ranges(normalized)
        require(maths.size <= 500) { "Anki field has more than 500 formulas" }
        val prefix = "RVANKIMATH" + UUID.randomUUID().toString().replace("-", "") + "X"
        val tokens = maths.mapIndexed { index, range ->
            val tex = Parser.unescapeEntities(range.tex, false)
            prefix + index + "END" to if (range.display) "\\[$tex\\]" else "\\($tex\\)"
        }.toMap()
        val protected = buildString {
            var at = 0
            maths.forEachIndexed { index, range -> append(normalized, at, range.start); append(prefix + index + "END"); at = range.end }
            append(normalized, at, normalized.length)
        }
        val document = Jsoup.parseBodyFragment(protected)
        document.outputSettings().prettyPrint(false)
        val pattern = Regex(Regex.escape(prefix) + "[0-9]+END")
        document.allElements.forEach { element -> element.attributes().toList().forEach { attr ->
            if (attr.value.contains(prefix)) element.attr(attr.key, pattern.replace(attr.value) { tokens[it.value] ?: it.value })
            if (attr.key.startsWith("on", true)) warnings += "Executable HTML event handlers were disabled."
        } }
        if (document.select("script,iframe,object,embed,style,form,input,button,audio,video").isNotEmpty()) warnings += "Active HTML, custom styles or embedded players were removed."
        document.select("script,iframe,object,embed,style,form,input,button,audio,video,source").remove()
        document.select("a").forEach { it.unwrap(); warnings += "Interactive links are retained as text only." }
        document.select("img").forEach { image ->
            val name = image.attr("src")
            val decoded = runCatching { URLDecoder.decode(name.replace("+", "%2B"), Charsets.UTF_8.name()) }.getOrNull()
            val asset = images[name] ?: decoded?.let { images[it] }
            if (asset != null) image.attr("src", "media:${asset.id}")
            else {
                warnings += "Missing or unsupported image: $name"
                image.replaceWith(TextNode("[Image unavailable: ${image.attr("alt").ifBlank { name }}]"))
            }
        }
        // Literal HTML newlines must not terminate CommonMark's raw HTML block.
        // Encode them before restoring protected TeX; HTML/code whitespace is recovered
        // by the DOM parser, and formula newlines remain real TeX characters.
        var clean = RichText.cleanHtmlSource(document.body().html()).replace("\r", "&#13;").replace("\n", "&#10;")
        clean = pattern.replace(clean) { tokens[it.value] ?: it.value }
        require(clean.length <= 200_000) { "Converted Anki field is too long" }
        // Original Anki fields are HTML, not Markdown. A block prevents literal asterisks,
        // headings and multiplication signs from gaining unintended Markdown semantics.
        return AnkiHtmlResult("<div>$clean</div>", warnings.toList())
    }
}
