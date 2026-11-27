package com.studyapp.engine

import org.junit.Assert.*
import org.junit.Test

class DocumentsTest {
    private val asset = StudyAttachment("d".repeat(64), "Chapter.pdf", "application/pdf", 100, AttachmentKind.PDF, pages = 3)
    private val doc = StudyDocument("doc", "s", "u", "Chapter", asset.id, 1, listOf(PdfAnnotation("annotation", 1, PdfAnnotationKind.HIGHLIGHT, PdfRegion(100, 200, 9000, 3000), "Important", createdAt = 100)), listOf(PdfBookmark("bookmark", 1, "Definition")))
    private fun pack() = StudyPack(subjects = listOf(Subject("s", "S")), chapters = listOf(Chapter("u", "s", "U")), workspace = StudyWorkspace(attachments = listOf(asset), documents = listOf(doc)))
    @Test fun validatesTypedAssetsPageBoundsAnnotationKindsAndDistinctBookmarks() {
        Portability.validate(pack())
        for(invalid in listOf(doc.copy(lastPage = 3), doc.copy(assetId = "a".repeat(64)), doc.copy(bookmarks = doc.bookmarks + doc.bookmarks.single().copy(id = "other")), doc.copy(annotations = listOf(PdfAnnotation(page = 0, kind = PdfAnnotationKind.NOTE, createdAt = 100))))) {
            assertThrows(IllegalArgumentException::class.java) { invalid.validate(mapOf(asset.id to asset)) }
        }
        assertThrows(IllegalArgumentException::class.java) { PdfRegion(100, 100, 100, 200).validate() }
        assertThrows(IllegalArgumentException::class.java) { PdfAnnotation(page = 3, kind = PdfAnnotationKind.HIGHLIGHT, region = PdfRegion(0, 0, 10, 10), createdAt = 100).validate(3) }
    }
    @Test fun documentLinksAcceptOnlyBoundedInternalIdentitiesAndCanonicalPages() {
        assertEquals(DocumentTarget("doc", 2), DocumentLinks.target(DocumentLinks.url("doc", 2)))
        for(url in listOf("javascript:alert(1)", "https://example.com/doc", "document:doc?page=0", "document:doc?page=10001", "document:../doc?page=1", "document:doc?page=1&remote=1", "document:doc?page=1?page=2")) assertNull(url, DocumentLinks.target(url))
        assertTrue(RichDocument.needsWebRenderer("[Source](${DocumentLinks.url("doc",1)})"))
        assertTrue(RichText.render("[Source](${DocumentLinks.url("doc", 1)})").html.contains("document:doc?page=2"))
        assertFalse(RichText.render("[Bad](document:doc?page=10001)").html.contains("href="))
    }
    @Test fun normalizedRegionSelectionPreservesReadableRunOrderAndSupportsManualFallback() {
        val a = PdfTextRun("First paragraph", listOf(PdfRegion(0, 0, 5000, 1000)))
        val b = PdfTextRun("Second paragraph", listOf(PdfRegion(0, 2000, 5000, 3000)))
        assertEquals("First paragraph\nSecond paragraph", DocumentStudy.selectedText(listOf(a, b), null))
        assertEquals("Second paragraph", DocumentStudy.selectedText(listOf(a, b), PdfRegion(100, 1500, 4900, 3500)))
        assertEquals("", DocumentStudy.selectedText(emptyList(), PdfRegion(0, 0, 100, 100)))
    }
    @Test fun excerptNotesAndCardsKeepStableSourcePagesTextAndOptionalImages() {
        val image = "e".repeat(64)
        val note = DocumentStudy.note(doc, 1, "Selected passage", image, "note", "Recall", 200)
        assertEquals(listOf("doc"), note.sourceIds); assertEquals("u", note.chapterId); assertTrue(note.markdown.contains("document:doc?page=2")); assertEquals(setOf(image), RichText.mediaIds(note.markdown))
        val card = DocumentStudy.card(doc, 0, "", image, "card", "What does the figure show?")
        assertTrue(card.back.contains("document:doc?page=1")); assertTrue(card.front.contains("figure"))
        assertThrows(IllegalArgumentException::class.java) { DocumentStudy.note(doc, 0, "", null, "empty", "Empty", 200) }
    }
    @Test fun documentsRoundTripMergeWithoutOverwritesAndDetachFromDeletedUnits() {
        val pack = pack(); assertEquals(pack, Portability.decode(Portability.encode(pack))); assertEquals(pack.workspace, pack.workspace.merge(pack.workspace))
        assertThrows(IllegalArgumentException::class.java) { pack.workspace.merge(pack.workspace.copy(documents = listOf(doc.copy(title = "Other")))) }
        assertNull(pack.workspace.detachUnit("u").documents.single().unitId)
        assertTrue(pack.workspace.withoutSubject("s").documents.isEmpty()); assertEquals(listOf(asset), pack.workspace.withoutSubject("s").attachments)
    }
    @Test fun selectedDocumentBundlesKeepAnnotationsAndOriginalFilesButResetReadingPosition() {
        val selected = SelectedBundle.select(pack(), BundleSelection(collectionIds = setOf(doc.id)))
        assertEquals(listOf(asset), selected.workspace.attachments); assertEquals(0, selected.workspace.documents.single().lastPage)
        assertEquals(doc.annotations, selected.workspace.documents.single().annotations); assertEquals(doc.bookmarks, selected.workspace.documents.single().bookmarks)
        assertEquals(1, selected.chapters.size); assertEquals(1, selected.subjects.size)
        assertEquals(doc, SelectedBundle.select(pack(), BundleSelection(subjectIds = setOf("s")), true).workspace.documents.single())
    }
}
