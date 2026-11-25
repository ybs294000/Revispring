package com.studyapp.engine

import org.jsoup.Jsoup
import org.junit.Assert.*
import org.junit.Test

class RichDocumentTest {
    @Test fun onlyTrustedScriptsAndLocalAssetUrlsLeaveDocumentBoundary() {
        val document = Jsoup.parse(RichDocument.html("<script>danger()</script><img src=\"https://invalid.example/x\">\\(\\frac{a}{b}\\)", token = "document-1"))
        assertEquals(3, document.select("script").size)
        assertTrue(document.select("script").all { it.data().isEmpty() && it.attr("src").startsWith(RichDocument.ORIGIN + "/assets/") })
        assertTrue(document.select("img").isEmpty())
        assertEquals("document-1", document.body().attr("data-document-token"))
        assertEquals("\\frac{a}{b}", document.selectFirst(".math-source")!!.attr("data-tex"))
        val policy = document.selectFirst("meta[http-equiv=Content-Security-Policy]")!!.attr("content")
        assertTrue(policy.contains("default-src 'none'"))
        assertTrue(policy.contains("connect-src 'none'"))
        assertFalse(policy.contains("unsafe-eval"))
        assertFalse(policy.substringAfter("script-src").substringBefore(';').contains("unsafe-inline"))
    }
    @Test fun validatesStyleAndTokenBeforeInterpolation() {
        for (style in listOf(RichDocumentStyle(foreground = "red;}</style><script>bad()</script>"), RichDocumentStyle(fontSize = Float.NaN), RichDocumentStyle(fontSize = 1000f))) {
            try { RichDocument.html("text", style, "document"); fail("Invalid style") } catch (_: IllegalArgumentException) {}
        }
        try { RichDocument.html("text", token = "\"><script>"); fail("Invalid token") } catch (_: IllegalArgumentException) {}
    }
    @Test fun nativeFastPathRetainsPlainTextAndDetectsRichFields() {
        assertFalse(RichDocument.needsWebRenderer("A plain question"))
        assertFalse(RichDocument.needsWebRenderer("**Normal Markdown**"))
        listOf("\\(x\\)", "\\[x\\]", "[latex]x[/latex]", "![diagram](media:x)", "<b>html</b>", "|a|b|\n|-|-|").forEach { assertTrue(it, RichDocument.needsWebRenderer(it)) }
    }
    @Test fun internalNoteLinksHaveStrictTargetsWhileExternalAndExecutableLinksRemainInert() {
        val rendered = RichText.render("[Local](note:note-123) [External](https://example.com) <a href=\"note://outside/path\">Invalid</a><a href=\"javascript:alert(1)\">Script</a>")
        val links = org.jsoup.Jsoup.parseBodyFragment(rendered.html).select("a")
        assertEquals(1, links.size)
        assertEquals("note:note-123", links.single().attr("href"))
        assertEquals("note-123", NoteLinks.target("note:note-123"))
        listOf("https://example.com", "note:../bad", "note:abc#heading", "note:abc?query", "note:abc/def").forEach { assertNull(NoteLinks.target(it)) }
        assertTrue(RichDocument.needsWebRenderer("[Local](note:note-123)"))
    }
}
