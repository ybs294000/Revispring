package com.studyapp.engine

data class RichDocumentStyle(val foreground: String = "#202124", val background: String = "#ffffff", val accent: String = "#245fa6", val fontSize: Float = 16f,val lineHeight:Float=1.55f,val serif:Boolean=false) {
    fun validate() {
        require(listOf(foreground, accent).all { it.matches(Regex("#[0-9a-fA-F]{6}")) })
        require(background == "transparent" || background.matches(Regex("#[0-9a-fA-F]{6}")))
        require(lineHeight.isFinite() && lineHeight in 1.2f..2.2f)
        require(fontSize.isFinite() && fontSize in 8f..64f)
    }
}

data class FormattedRichDocument(val html: String, val images: Map<String, String>)

/** The only document entry point accepts source, not caller-supplied HTML. */
object RichDocument {
    const val ORIGIN = "https://appassets.androidplatform.net"
    fun needsWebRenderer(source: String): Boolean = source.contains('$') || source.contains("\\(") || source.contains("\\[") || source.contains("[latex]") || source.contains("![") || source.contains("(note:") || source.contains("(document:") || source.contains("<") || (source.contains('|') && source.contains('\n'))

    fun html(source: String, style: RichDocumentStyle = RichDocumentStyle(), token: String): String = format(source, style, token).html
    fun format(source: String, style: RichDocumentStyle = RichDocumentStyle(), token: String): FormattedRichDocument {
        style.validate()
        require(token.matches(Regex("[a-zA-Z0-9-]{1,64}")))
        val content = RichText.render(source)
        val csp = "default-src 'none'; script-src $ORIGIN/assets/math/ $ORIGIN/assets/study-renderer.js; style-src $ORIGIN/assets/math/ 'unsafe-inline'; font-src $ORIGIN/assets/math/fonts/; img-src $ORIGIN/media/; connect-src 'none'; frame-src 'none'; object-src 'none'; media-src 'none'; form-action 'none'; base-uri 'none'"
        val html = """<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><meta http-equiv="Content-Security-Policy" content="$csp"><title>Study content</title>
<link rel="stylesheet" href="$ORIGIN/assets/math/katex.min.css">
<style>html{margin:0;padding:0;color:${style.foreground};background:${style.background};font-family:${if(style.serif)"Georgia,serif" else "system-ui,sans-serif"};font-size:${style.fontSize}px;line-height:${style.lineHeight};overflow-wrap:anywhere}body{margin:0;padding:0 1px}body>:first-child{margin-top:0}body>:last-child{margin-bottom:0}a{color:${style.accent};text-decoration:underline}p{margin:0 0 .8em}img{max-width:100%;height:auto;display:block;margin:.6em 0}pre,.katex-display{max-width:100%;overflow-x:auto;overflow-y:hidden}pre{white-space:pre-wrap}table{border-collapse:collapse;display:block;max-width:100%;overflow-x:auto}td,th{padding:.35em .6em;border:1px solid currentColor}blockquote{margin:.7em 0;padding-left:.8em;border-left:3px solid ${style.accent}}.math-source{white-space:pre-wrap}.math-error,.missing-media{font-family:monospace}.cloze{font-weight:bold;color:${style.accent}}.katex-display{padding:.2em 0}h1,h2,h3,h4,h5,h6{line-height:1.3}</style>
<script defer src="$ORIGIN/assets/math/katex.min.js"></script><script defer src="$ORIGIN/assets/math/contrib/mhchem.min.js"></script><script defer src="$ORIGIN/assets/study-renderer.js"></script></head><body data-document-token="$token">${content.html}</body></html>"""
        return FormattedRichDocument(html, content.images)
    }
}
