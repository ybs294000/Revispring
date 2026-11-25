package com.studyapp.engine

import org.junit.Assert.*
import org.junit.Test
import org.jsoup.Jsoup

class RichTextTest {
    @Test fun htmlCodeAndQuotedTagAttributesKeepLiteralDelimitersWhileRealMathStillRenders() {
        val source = "<div><pre><code>\\(literal\\)</code></pre><img alt=\"a > b <code> \\(label\\)\" src=\"missing.png\"><span title=\"\\(title\\)\">\\(actual\\)</span></div>"
        val rendered = RichText.render(source)
        assertEquals(1, rendered.mathCount)
        assertTrue(rendered.html.contains("literal")); assertFalse(rendered.html.contains("RVMATH"))
        assertEquals("actual", org.jsoup.Jsoup.parseBodyFragment(rendered.html).selectFirst(".math-source")!!.attr("data-tex"))
        assertEquals(1, MathText.ranges("`<code>` then \\(real\\)").size)
    }
    private val media = "a".repeat(64)
    private fun rejects(block: () -> Unit) { try { block(); fail("Expected validation failure") } catch (_: IllegalArgumentException) {} }

    @Test fun inlineDisplayAnkiAndAmsMathKeepExactSource() {
        val source = "Speed \\(v=\\frac{d}{t}\\).\n\n\\[\\begin{bmatrix}a&b\\\\c&d\\end{bmatrix}\\]\n\n[latex]\\sum_{n=1}^{\\infty}n^{-2}[/latex]"
        val result = RichText.render(source)
        val nodes = Jsoup.parseBodyFragment(result.html).select(".math-source")
        assertEquals(3, result.mathCount)
        assertEquals("v=\\frac{d}{t}", nodes[0].attr("data-tex"))
        assertEquals("false", nodes[0].attr("data-display"))
        assertTrue(nodes[1].attr("data-tex").contains("\\begin{bmatrix}"))
        assertEquals("true", nodes[1].attr("data-display"))
        assertTrue(nodes.all { it.tagName() == "span" })
        assertEquals("\\sum_{n=1}^{\\infty}n^{-2}", nodes[2].attr("data-tex"))
    }
    @Test fun dollarMathHandlesEscapesCurrencyAndUnclosedSource() {
        val dollar = '$'
        assertEquals(2, MathText.ranges("$dollar${dollar}a+b$dollar$dollar and ${dollar}x^2$dollar").size)
        assertTrue(MathText.ranges("Costs ${dollar}5 and ${dollar}10").isEmpty())
        assertTrue(MathText.ranges("Escaped \\${dollar}x\\${dollar}").isEmpty())
        assertTrue(MathText.ranges("Unclosed \\(x+y").isEmpty())
        assertTrue(MathText.ranges("${dollar}x\n+y$dollar").isEmpty())
    }
    @Test fun codeExamplesAreNotInterpretedAsMathOrImages() {
        val source = "`\\(x\\)`\n\n   ~~~text\n\\[y\\]\n![code](media:$media)\n   ~~~\n\n    \\(z\\)"
        assertTrue(MathText.ranges(source).isEmpty())
        assertTrue(RichText.mediaIds(source).isEmpty())
        assertEquals(0, RichText.render(source).mathCount)
    }
    @Test fun executableHtmlAndRemoteImagesCannotLeaveTheSanitizer() {
        val source = "<script>window.attacked=true</script><iframe src='https://evil.invalid'></iframe><img src='https://evil.invalid/a.png' onerror='alert(1)'><b onclick='alert(2)'>Bold</b>"
        val rendered = RichText.render(source)
        val doc = Jsoup.parseBodyFragment(rendered.html)
        assertTrue(doc.select("script,iframe").isEmpty())
        assertTrue(doc.allElements.none { element -> element.attributes().any { it.key.startsWith("on", true) } })
        assertTrue(doc.select("img").isEmpty())
        assertTrue(doc.text().contains("Bold"))
        assertTrue(rendered.notices.isNotEmpty())
    }
    @Test fun localMediaAndAltTextRemainDataAndUnknownIdsAreRejected() {
        val result = RichText.render("![Diagram](media:$media)")
        assertEquals(setOf(media), result.mediaIds)
        val image = Jsoup.parseBodyFragment(result.html).selectFirst("img")!!
        assertEquals("https://appassets.androidplatform.net/media/$media", image.attr("src"))
        assertEquals("Diagram", image.attr("alt"))
        rejects { RichText.mediaIds("![Bad](media:../../secret)") }
    }
    @Test fun mathematicalQuotesAndMarkupAreEncodedIntoAttributes() {
        val tex = "x < y \\\" onclick=\\\"alert(1)"
        val result = RichText.render("\\($tex\\)")
        val doc = Jsoup.parseBodyFragment(result.html)
        assertEquals(tex, doc.selectFirst(".math-source")!!.attr("data-tex"))
        assertTrue(doc.select("script,img").isEmpty())
        assertTrue(doc.allElements.none { it.hasAttr("onclick") })
    }
    @Test fun markdownTablesAndFormattingSurviveWithoutRawStyles() {
        val result = RichText.render("| A | B |\n|---|---|\n| **Bold** | \\(x^2\\) |\n\n<span style='position:fixed' class='external'>Plain</span>")
        val doc = Jsoup.parseBodyFragment(result.html)
        assertEquals(1, doc.select("table").size)
        assertEquals("Bold", doc.selectFirst("strong")!!.text())
        assertEquals(1, result.mathCount)
        assertTrue(doc.select("[style],.external").isEmpty())
    }
    @Test(timeout = 3000) fun hostileUnclosedDelimitersAndSlashRunsRemainBounded() {
        assertTrue(MathText.ranges("\\".repeat(100000)).isEmpty())
        assertTrue(MathText.ranges("\\(".repeat(50000)).isEmpty())
        rejects { RichText.render("\\(x\\)".repeat(501)) }
    }
    @Test fun assetBoundsAndContentAddressedIdsAreValidated() {
        MediaAsset(media, "Diagram.png", "image/png", 1000, 800, 600).validate()
        rejects { MediaAsset("../file", "Diagram.png", "image/png", 1000, 800, 600).validate() }
        rejects { MediaAsset(media, "Huge.png", "image/png", 1000, 12000, 12000).validate() }
        rejects { MediaAsset(media, "Not an image", "text/html", 1000).validate() }
        rejects { MediaAsset(media, "Diagram.svg", "image/svg+xml", 3 * 1024 * 1024, 100, 100).validate() }
    }
}
