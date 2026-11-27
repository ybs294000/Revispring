package com.studyapp.engine

import kotlinx.serialization.Serializable

@Serializable data class PdfRegion(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    fun validate() { require(left in 0..9999 && top in 0..9999 && right in (left+1)..10000 && bottom in (top+1)..10000) { "Select a nonempty area inside the page" } }
    fun intersects(other: PdfRegion): Boolean = left < other.right && right > other.left && top < other.bottom && bottom > other.top
}
@Serializable enum class PdfAnnotationKind { HIGHLIGHT, NOTE }
@Serializable enum class HighlightColor { YELLOW, BLUE, GREEN, PINK }
@Serializable data class PdfAnnotation(
    val id: String = newId(), val page: Int, val kind: PdfAnnotationKind,
    val region: PdfRegion? = null, val text: String = "", val color: HighlightColor = HighlightColor.YELLOW,
    val createdAt: Long,
) {
    fun validate(pages: Int) {
        require(validId(id) && page in 0 until pages && text.length <= 5000 && validTime(createdAt))
        region?.validate()
        require(if(kind == PdfAnnotationKind.HIGHLIGHT) region != null else text.isNotBlank()) { "Highlights need a selected area; notes need text" }
    }
}
@Serializable data class PdfBookmark(val id: String = newId(), val page: Int, val label: String = "") {
    fun validate(pages: Int) { require(validId(id) && page in 0 until pages && label.length <= 300) }
}
@Serializable data class StudyDocument(
    val id: String = newId(), val subjectId: String, val unitId: String? = null,
    val title: String, val assetId: String, val lastPage: Int = 0,
    val annotations: List<PdfAnnotation> = emptyList(), val bookmarks: List<PdfBookmark> = emptyList(),
) {
    fun validate(assets: Map<String, StudyAttachment>) {
        validateLocation(id, subjectId, unitId, title)
        val asset = requireNotNull(assets[assetId]) { "PDF file is missing. Restore its bundle." }
        require(asset.kind == AttachmentKind.PDF && lastPage in 0 until requireNotNull(asset.pages)) { "Invalid PDF document/page" }
        require(annotations.size <= 5000 && annotations.map { it.id }.distinct().size == annotations.size && bookmarks.size <= 1000 && bookmarks.map { it.id }.distinct().size == bookmarks.size && bookmarks.map { it.page }.distinct().size == bookmarks.size)
        annotations.forEach { it.validate(asset.pages) }; bookmarks.forEach { it.validate(asset.pages) }
    }
}
data class DocumentTarget(val id: String, val page: Int)
object DocumentLinks {
    fun url(id: String, page: Int): String { require(validId(id) && page in 0..9999); return "document:$id?page=${page+1}" }
    fun target(url: String): DocumentTarget? {
        if(!url.startsWith("document:")) return null
        val parts = url.removePrefix("document:").split("?page=")
        if(parts.size != 2 || !validId(parts[0]) || !Regex("[1-9][0-9]{0,4}").matches(parts[1])) return null
        val page = parts[1].toIntOrNull()?.takeIf { it in 1..10000 } ?: return null
        return DocumentTarget(parts[0], page-1)
    }
}
data class PdfTextRun(val text: String, val regions: List<PdfRegion>)
object DocumentStudy {
    fun selectedText(runs: List<PdfTextRun>, region: PdfRegion?): String = runs.filter { run -> region == null || run.regions.any { it.intersects(region) } }.joinToString("\n") { it.text }.take(20000)
    private fun body(doc: StudyDocument, page: Int, quote: String, imageId: String?): String {
        require(page in 0..9999 && quote.length <= 20000 && (quote.isNotBlank() || imageId != null)) { "Enter an excerpt or select a page region" }
        val content = if(imageId == null) quote else ImageMarkup.append(quote, imageId, "Selected PDF region, page ${page+1}", 40000)
        return "$content\n\nSource: ${doc.title} · page ${page+1}\n\n[Open source page](${DocumentLinks.url(doc.id,page)})"
    }
    fun note(doc: StudyDocument, page: Int, quote: String, imageId: String?, id: String, title: String, now: Long): Note =
        Note(id, doc.subjectId, doc.unitId, title, body(doc,page,quote,imageId), updatedAt = now, sourceIds = listOf(doc.id)).also { it.validate() }
    fun card(doc: StudyDocument, page: Int, quote: String, imageId: String?, id: String, prompt: String): Flashcard =
        Flashcard(id, prompt, body(doc,page,quote,imageId)).also { it.validate() }
}
