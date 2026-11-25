package com.studyapp.engine

import org.jsoup.nodes.Element

object ImageMarkup {
    /** Preserve the latest field exactly; escaping prevents alt text from injecting Markdown. */
    fun append(source: String, id: String, description: String, maxCharacters: Int): String {
        require(validMediaId(id)) { "Invalid image identifier" }
        require(description.isNotBlank() && description.length <= 300 && description.none { it.code < 32 }) { "Describe the image in 1–300 characters" }
        val punctuation = "!\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~"
        val alt = description.map { if (it in punctuation) "&#${it.code};" else it.toString() }.joinToString("")
        val separator = when { source.isEmpty() || source.endsWith("\n\n") -> ""; source.endsWith('\n') -> "\n"; else -> "\n\n" }
        val result = "$source$separator![$alt](media:$id)"
        require(result.length <= maxCharacters) { "The image reference would exceed this field's character limit" }
        return result
    }

    /** A zoomable image document contains no scripts or imported markup. */
    fun document(id: String, description: String, viewportWidth: Int, viewportHeight: Int): String {
        require(validMediaId(id) && description.length <= 300 && viewportWidth in 1..20000 && viewportHeight in 1..20000)
        val image = Element("img").attr("src", "${RichDocument.ORIGIN}/media/$id").attr("alt", description).outerHtml()
        return """<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=$viewportWidth,height=$viewportHeight,initial-scale=1,minimum-scale=1,maximum-scale=8,user-scalable=yes"><meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'none'; img-src ${RichDocument.ORIGIN}/media/; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'; frame-src 'none'"><style>html,body{margin:0;padding:0;width:${viewportWidth}px;height:${viewportHeight}px;background:white}body{display:flex;align-items:center;justify-content:center}img{display:block;max-width:${viewportWidth}px;max-height:${viewportHeight}px;width:auto;height:auto;object-fit:contain}</style><title>Image</title></head><body>$image</body></html>"""
    }
}
