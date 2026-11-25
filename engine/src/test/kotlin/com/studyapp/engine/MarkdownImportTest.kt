package com.studyapp.engine

import org.junit.Test
import org.junit.Assert.*

class MarkdownImportTest {
    private val subject = Subject("biology", "Biology")
    private val image = MediaAsset("a".repeat(64), "cell diagram.png", "image/png", 123, 40, 20)
    @Test fun obsidianWikiEmbedsNotesFoldersAliasesAndMathRemainOfflineAndEditable() {
        val input = mapOf(
            "Vault/Home.md" to "# Biology\n![[assets/cell diagram.png|300]]\n[[Unit/Cells|Read cells]]\n\\(x^2\\)",
            "Vault/Unit/Cells.md" to "**Cell biology**\n![Diagram](../assets/cell%20diagram.png)",
        )
        val result = MarkdownImport.plan(subject, input, mapOf("Vault/assets/cell diagram.png" to image))
        val home = result.pack.notes.single { it.title == "Home" }
        val cells = result.pack.notes.single { it.title == "Cells" }
        assertTrue(home.markdown.contains("![cell diagram.png](media:${image.id})"))
        assertTrue(home.markdown.contains("[Read cells](note:${cells.id})"))
        assertTrue(home.markdown.contains("\\(x^2\\)"))
        assertTrue(cells.markdown.startsWith("**Cell biology**"))
        assertTrue(cells.markdown.contains("![Diagram](media:${image.id})"))
        assertNull(home.chapterId)
        assertEquals("Unit", result.pack.chapters.single().name)
        assertEquals(result.pack.chapters.single().id, cells.chapterId)
        assertEquals(listOf(image), result.media)
        assertTrue(result.warnings.single().contains("responsive sizing"))
        assertEquals(result, MarkdownImport.plan(subject, input, mapOf("Vault/assets/cell diagram.png" to image)))
    }
    @Test fun notionEncodedPathsUnicodePlusReferenceImagesAndPageIdsAreHandled() {
        val key = "Export/细胞 0123456789abcdef0123456789abcdef.md"
        val result = MarkdownImport.plan(subject, mapOf(
            "Export/Home.md" to "[**Cells**](%E7%BB%86%E8%83%9E%200123456789abcdef0123456789abcdef.md)\n\n![Energy][diagram]\n\n[diagram]: <assets/ATP+ADP.png> \"Energy\"",
            key to "# Cells",
        ), mapOf("Export/assets/ATP+ADP.png" to image))
        val cell = result.pack.notes.single { it.title == "细胞" }
        val home = result.pack.notes.single { it.title == "Home" }
        assertTrue(home.markdown.contains("[**Cells**](note:${cell.id})"))
        assertTrue(home.markdown.contains("![Energy](media:${image.id})"))
        assertEquals(listOf(image), result.media)
        assertTrue(result.warnings.isEmpty())
    }
    @Test fun codeEscapesMathAndImageLikeExamplesAreNotRewritten() {
        val source = "`![[diagram.png]]`\n\n```md\n![[diagram.png]]\n![code](diagram.png)\n```\n\n\\![[diagram.png]]\n\n\\([[not a link]]\\)\n\n\\(\\text{![literal](diagram.png)}\\)"
        val result = MarkdownImport.plan(subject, mapOf("Code.md" to source), mapOf("diagram.png" to image))
        assertEquals(source, result.pack.notes.single().markdown)
        assertTrue(result.media.isEmpty())
        assertTrue(result.warnings.isEmpty())
    }
    @Test fun missingAmbiguousAndUnsupportedContentIsPreservedAndReported() {
        val result = MarkdownImport.plan(subject, mapOf(
            "Index.md" to "![[absent.png]]\n[[Same]]\n![[A/Same#Section]]\n![Remote](https://example.com/a.png)",
            "A/Same.md" to "One", "B/Same.md" to "Two",
        ), emptyMap())
        val index = result.pack.notes.single { it.title == "Index" }
        assertTrue(index.markdown.contains("![[absent.png]]"))
        assertTrue(index.markdown.contains("[[Same]]"))
        assertTrue(index.markdown.contains("(note:"))
        assertTrue(result.warnings.any { it.contains("Ambiguous") })
        assertTrue(result.warnings.any { it.contains("Embedded note becomes a link") })
        assertTrue(result.warnings.any { it.contains("Heading/block") })
        assertTrue(result.warnings.any { it.contains("https://example.com") })
    }
    @Test fun selectedUnitsAndExistingFolderUnitsAreReusedWithoutChangingTheirIds() {
        val units = listOf(Chapter("existing", subject.id, "Week"), Chapter("selected", subject.id, "Selected"))
        val input = mapOf("Week/One.md" to "One", "Root.md" to "Root")
        val mapped = MarkdownImport.plan(subject, input, emptyMap(), units)
        assertEquals("existing", mapped.pack.notes.single { it.title == "One" }.chapterId)
        val selected = MarkdownImport.plan(subject, input, emptyMap(), units, "selected")
        assertTrue(selected.pack.notes.all { it.chapterId == "selected" })
        assertEquals(listOf(units[1]), selected.pack.chapters)
    }
    @Test fun traversalAndOversizedNotesFailWithoutTruncatingAndCancellationPropagates() {
        for (input in listOf(mapOf("../bad.md" to "Bad"), mapOf("Huge.md" to "x".repeat(80_001)))) {
            try { MarkdownImport.plan(subject, input, emptyMap()); fail("Invalid input accepted") } catch (_: IllegalArgumentException) {}
        }
        try { MarkdownImport.plan(subject, mapOf("One.md" to "One"), emptyMap()) { throw java.util.concurrent.CancellationException() }; fail("Cancellation swallowed") }
        catch (_: java.util.concurrent.CancellationException) {}
    }
    @Test fun normalizedUnicodeAndCaseDifferencesResolveWithoutAmbiguousBasenameGuessing() {
        val result = MarkdownImport.plan(subject, mapOf("Home.md" to "![Diagram](assets/caf%C3%A9.png)"), mapOf("Assets/Cafe\u0301.png" to image))
        assertTrue(result.pack.notes.single().markdown.contains("(media:${image.id})"))
        assertTrue(result.warnings.isEmpty())
    }
    @Test fun markdownExtensionLinksAndWikiExtensionFallbackResolve() {
        val result = MarkdownImport.plan(subject, mapOf("Home.md" to "[Other](Other.markdown)\n[[Other]]", "Other.markdown" to "Content"), emptyMap())
        val other = result.pack.notes.single { it.title == "Other" }
        val source = result.pack.notes.single { it.title == "Home" }.markdown
        assertEquals(2, Regex(Regex.escape("(note:${other.id})")).findAll(source).count())
        assertTrue(result.warnings.isEmpty())
    }
    @Test fun ambiguousExistingUnitNamesRequireExplicitSelectionInsteadOfAnotherDuplicate() {
        val units = listOf(Chapter("one", subject.id, "Week"), Chapter("two", subject.id, "Week"))
        val notes = mapOf("Root.md" to "Root", "Week/One.md" to "Content")
        try { MarkdownImport.plan(subject, notes, emptyMap(), units); fail("Ambiguous unit chosen") }
        catch (error: IllegalArgumentException) { assertTrue(error.message!!.contains("select a unit")) }
        assertTrue(MarkdownImport.plan(subject, notes, emptyMap(), units, "two").pack.notes.all { it.chapterId == "two" })
    }
}
