package com.studyapp.android.data

import androidx.room.withTransaction
import com.studyapp.engine.*
import javax.inject.Inject
import javax.inject.Singleton

@Singleton class DocumentRepository @Inject constructor(private val db: StudyDatabase, private val repository: StudyRepository, private val workspace: WorkspaceRepository, private val content: ContentRepository) {
    suspend fun add(asset: StudyAttachment, document: StudyDocument) = workspace.update { old ->
        require(asset.kind == AttachmentKind.PDF && document.assetId == asset.id)
        require(old.attachments.find { it.id == asset.id }?.hasSameContent(asset) != false) { "PDF attachment metadata conflict" }
        val existing = old.documents.find { it.id == document.id }
        require(existing == null || existing == document) { "Document identity conflict" }
        old.copy(attachments = if(old.attachments.any { it.id == asset.id }) old.attachments else old.attachments + asset, documents = if(existing == null) old.documents + document else old.documents)
    }
    private suspend fun change(id: String, transform: (StudyDocument) -> StudyDocument) = workspace.update { old ->
        val current = old.documents.find { it.id == id } ?: error("This document is unavailable")
        val next = transform(current); require(next.id == current.id && next.assetId == current.assetId && next.subjectId == current.subjectId)
        old.copy(documents = old.documents.map { if(it.id == id) next else it })
    }
    suspend fun page(id: String, page: Int) = change(id) { it.copy(lastPage = page) }
    suspend fun metadata(expected: StudyDocument, title: String, unit: String?) = change(expected.id) { current ->
        require(current.title == expected.title && current.unitId == expected.unitId && current.assetId == expected.assetId) { "Document details changed. Reopen the editor." }
        current.copy(title = title, unitId = unit)
    }
    suspend fun annotation(id: String, next: PdfAnnotation?, expected: PdfAnnotation?) = change(id) { current ->
        val key = next?.id ?: requireNotNull(expected).id
        require(current.annotations.find { it.id == key } == expected) { "This annotation changed. Reopen it before saving." }
        current.copy(annotations = current.annotations.filterNot { it.id == key } + listOfNotNull(next))
    }
    suspend fun bookmark(id: String, page: Int, label: String) = change(id) { current ->
        val existing = current.bookmarks.find { it.page == page }
        current.copy(bookmarks = if(existing == null) current.bookmarks + PdfBookmark(page = page, label = label) else current.bookmarks.filterNot { it.id == existing.id })
    }
    suspend fun excerpt(expected: StudyDocument, page: Int, quote: String, imageId: String?, actionId: String, title: String, deckId: String?, now: Long) = db.withTransaction {
        val pack = repository.snapshot()
        val current = pack.workspace.documents.find { it.id == expected.id } ?: error("Source document is unavailable")
        require(current.assetId == expected.assetId && current.subjectId == expected.subjectId && current.unitId == expected.unitId) { "Source document moved or changed. Select the passage again." }
        val asset = pack.workspace.attachments.find { it.id == current.assetId } ?: error("PDF file is missing")
        require(page in 0 until requireNotNull(asset.pages))
        if(deckId == null) {
            val next = DocumentStudy.note(current, page, quote, imageId, actionId, title, now)
            val old = pack.notes.find { it.id == actionId }
            require(old == null || old.copy(updatedAt = 0) == next.copy(updatedAt = 0)) { "This excerpt was already saved with different content" }
            if(old == null) content.save(next, now)
        } else {
            val deck = pack.decks.find { it.id == deckId && it.subjectId == current.subjectId } ?: error("Choose a deck in this subject")
            val next = DocumentStudy.card(current, page, quote, imageId, actionId, title)
            val old = deck.cards.find { it.id == actionId }
            require(old == null || old == next) { "This excerpt was already saved with different content" }
            if(old == null) content.saveCard(deck.id, next, null, now)
        }
    }
}
