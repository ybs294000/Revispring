package com.studyapp.engine

import org.jsoup.Jsoup
import org.junit.Test
import org.junit.Assert.*

class ImageMarkupTest {
    private val id = "a".repeat(64)
    @Test fun preservesExistingTextAndEscapesDescriptionsWithoutCreatingExtraImages() {
        val source = "Authored text  \n"
        val result = ImageMarkup.append(source, id, "Cell [diagram] \\ structure \$x\$", 1000)
        assertTrue(result.startsWith(source))
        val images = Jsoup.parseBodyFragment(RichText.render(result).html).select("img")
        assertEquals(1, images.size)
        assertEquals("Cell [diagram] \\ structure \$x\$", images.single().attr("alt"))
        assertEquals(setOf(id), RichText.mediaIds(result))
    }
    @Test fun limitsAndInvalidDescriptionsFailWithoutTruncation() {
        for (description in listOf("", "\n", "x".repeat(301))) {
            try { ImageMarkup.append("text", id, description, 1000); fail("Invalid description") } catch (_: IllegalArgumentException) {}
        }
        try { ImageMarkup.append("x".repeat(100), id, "Diagram", 100); fail("Silently truncated") } catch (_: IllegalArgumentException) {}
        try { ImageMarkup.document(id, "Diagram", 0, 240); fail("Zero viewport accepted") } catch (_: IllegalArgumentException) {}
    }
    @Test fun inspectionDocumentHasPinnedImageAndNoExecutableMarkup() {
        val html = Jsoup.parse(ImageMarkup.document(id, "\"><script>attack()</script>", 320, 240))
        assertTrue(html.select("script").isEmpty())
        assertEquals(1, html.select("img").size)
        assertEquals("\"><script>attack()</script>", html.selectFirst("img")!!.attr("alt"))
        assertTrue(html.selectFirst("meta[http-equiv]")!!.attr("content").contains("script-src 'none'"))
        assertTrue(html.selectFirst("meta[name=viewport]")!!.attr("content").contains("user-scalable=yes"))
    }
    @Test fun importedFormulaDescriptionsKeepSourceWithoutOpaqueTokensAndReachImageViewer() {
        val description = "Equation \\(x^2\\)"
        val formatted = RichDocument.format("![$description](media:$id)", token = "image-test")
        assertEquals(description, formatted.images[id])
        assertEquals(description, Jsoup.parse(formatted.html).selectFirst("img")!!.attr("alt"))
        assertFalse(formatted.html.contains("RVMATH"))
    }
}
