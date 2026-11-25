package com.studyapp.engine

import org.jsoup.Jsoup
import org.junit.Test
import org.junit.Assert.*

class AnkiHtmlTest {
    private val image = MediaAsset("a".repeat(64), "diagram 100%+.png", "image/png", 10, 20, 20)
    @Test fun exactAndPercentEncodedOriginalImageNamesBecomeStablePrivateReferences() {
        val converted = AnkiHtml.convert("<img src=\"diagram 100%+.png\" alt=\"Cell\"><img src=\"diagram%20100%25%2B.png\">", mapOf(image.name to image))
        assertTrue(converted.warnings.isEmpty())
        assertEquals(setOf(image.id), RichText.mediaIds(converted.source))
        assertEquals(2, Jsoup.parseBodyFragment(converted.source).select("img[src=media:${image.id}]").size)
    }
    @Test fun htmlEncodedMathAnkiDelimitersAndEditorMathElementsSurviveFormatting() {
        val converted = AnkiHtml.convert("<div>\\(x&lt;y \\land a&amp;b\\)</div> [\$]\\frac12[/\$] <anki-mathjax block=\"true\">\\ce{H2O}</anki-mathjax>", emptyMap())
        val result = RichText.render(converted.source)
        assertEquals(3, result.mathCount)
        val maths = Jsoup.parseBodyFragment(result.html).select(".math-source")
        assertEquals("x<y \\land a&b", maths[0].attr("data-tex"))
        assertEquals("\\frac12", maths[1].attr("data-tex"))
        assertEquals("true", maths[2].attr("data-display"))
    }
    @Test fun unsafeHtmlRemoteAndUndeclaredPrivateImagesBecomeExplicitInertContent() {
        val converted = AnkiHtml.convert("<b>Visible</b><script>alert(1)</script><iframe src=\"file:///secret\"></iframe><img src=\"https://invalid.example/x\" onerror=\"alert(1)\"><img src=\"media:${image.id}\"><a href=\"javascript:alert(1)\">Link text</a>", emptyMap())
        val html = Jsoup.parseBodyFragment(converted.source)
        assertEquals("Visible", html.selectFirst("b")!!.text())
        assertTrue(html.select("script,iframe,a,img,[onerror]").isEmpty())
        assertTrue(html.text().contains("Image unavailable")); assertTrue(html.text().contains("Link text"))
        assertTrue(RichText.mediaIds(converted.source).isEmpty())
        assertTrue(converted.warnings.size >= 4)
    }
    @Test fun sourceAudioIsVisibleAsUnsupportedAndMathDescriptionsDoNotLeakTokens() {
        val converted = AnkiHtml.convert("[sound:commute.wav]<img src=\"${image.name}\" alt=\"\\(x&lt;y\\)\">", mapOf(image.name to image))
        assertTrue(converted.source.contains("Audio unavailable")); assertTrue(converted.warnings.any { it.contains("commute.wav") })
        assertFalse(converted.source.contains("RVANKIMATH"))
        assertEquals("\\(x<y\\)", Jsoup.parseBodyFragment(converted.source).selectFirst("img")!!.attr("alt"))
    }
    @Test fun originalMultiplicationMarkdownCharactersAndNestedTableMathKeepTheirMeaning() {
        val converted = AnkiHtml.convert("2*3*4 and **literal**<table><tr><td>\\(x^2\\)</td><td>\\(y^2\\)</td></tr></table>", emptyMap())
        val rendered = RichText.render(converted.source)
        val html = Jsoup.parseBodyFragment(rendered.html)
        assertTrue(html.text().contains("2*3*4 and **literal**")); assertTrue(html.select("em,strong").isEmpty())
        assertEquals(2, rendered.mathCount)
    }
    @Test fun blankHtmlLinesDoNotEnableMarkdownAndCodeAndFormulaNewlinesSurvive() {
        val source = "First\n\n**literal** 2*3*4<pre>line 1\n\nline 2 \\(code\\)</pre> \\[a\nb\\]"
        val converted = AnkiHtml.convert(source, emptyMap())
        val result = RichText.render(converted.source)
        val doc = Jsoup.parseBodyFragment(result.html)
        assertTrue(doc.select("em,strong").isEmpty())
        assertTrue(doc.text().contains("**literal** 2*3*4"))
        assertEquals("line 1\n\nline 2 \\(code\\)", doc.selectFirst("pre")!!.wholeText())
        assertEquals(1, result.mathCount)
        assertEquals("a\nb", doc.selectFirst(".math-source")!!.attr("data-tex"))
    }
}
