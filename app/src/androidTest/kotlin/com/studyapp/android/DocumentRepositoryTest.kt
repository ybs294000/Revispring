package com.studyapp.android

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.data.*
import com.studyapp.engine.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class DocumentRepositoryTest {
    private lateinit var db: StudyDatabase
    private lateinit var repo: StudyRepository
    private lateinit var content: ContentRepository
    private lateinit var documents: DocumentRepository
    private val asset=StudyAttachment("a".repeat(64),"Study.pdf","application/pdf",100,AttachmentKind.PDF,pages=3)
    private val doc=StudyDocument("doc","s","u","Study",asset.id)
    @Before fun setup(): Unit=runBlocking {
        db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),StudyDatabase::class.java).build();repo=StudyRepository(db);content=ContentRepository(db,repo)
        documents=DocumentRepository(db,repo,WorkspaceRepository(db,repo),content)
        repo.save(Subject("s","Science"));repo.save(Chapter("u","s","Cells"));documents.add(asset,doc)
    }
    @After fun close(){db.close()}
    @Test fun metadataAndPositionEditsPreserveAnnotationsAndBookmarksAndRejectStaleWrites(): Unit=runBlocking {
        val note=PdfAnnotation("ann",1,PdfAnnotationKind.NOTE,text="Recall this idea",createdAt=100)
        documents.annotation(doc.id,note,null);documents.bookmark(doc.id,1,"Definition");documents.page(doc.id,2)
        documents.metadata(doc,"Renamed study",null)
        val saved=repo.snapshot().workspace.documents.single();assertEquals(2,saved.lastPage);assertEquals(listOf(note),saved.annotations);assertEquals("Definition",saved.bookmarks.single().label);assertNull(saved.unitId)
        try{documents.metadata(doc,"Stale",null);fail()}catch(_:IllegalArgumentException){}
        assertEquals(saved,repo.snapshot().workspace.documents.single())
    }
    @Test fun annotationCompareAndSetPreventsLostEditsAndInvalidPagesRollBack(): Unit=runBlocking {
        val note=PdfAnnotation("ann",0,PdfAnnotationKind.NOTE,text="First",createdAt=100);documents.annotation(doc.id,note,null)
        val updated=note.copy(text="Edited");documents.annotation(doc.id,updated,note)
        val before=repo.snapshot()
        try{documents.annotation(doc.id,null,note);fail()}catch(_:IllegalArgumentException){}
        try{documents.page(doc.id,3);fail()}catch(_:IllegalArgumentException){}
        try{documents.annotation(doc.id,PdfAnnotation("bad",0,PdfAnnotationKind.HIGHLIGHT,createdAt=100),null);fail()}catch(_:IllegalArgumentException){}
        assertEquals(before,repo.snapshot());documents.annotation(doc.id,null,updated);assertTrue(repo.snapshot().workspace.documents.single().annotations.isEmpty())
    }
    @Test fun excerptCreationIsIdempotentSchedulesExistingContentAndRetainsHistoryAfterDeletion(): Unit=runBlocking {
        documents.excerpt(doc,1,"Selected text",null,"note","My passage",null,200)
        documents.excerpt(doc,1,"Selected text",null,"note","My passage",null,300)
        assertEquals(1,repo.snapshot().notes.size);assertEquals(1,repo.snapshot().learningStates.size)
        content.save(Deck("deck","s",title="Cards"),300)
        documents.excerpt(doc,0,"Model answer",null,"card","Recall?","deck",400)
        documents.excerpt(doc,0,"Model answer",null,"card","Recall?","deck",500)
        assertEquals(1,repo.snapshot().decks.single().cards.size)
        content.rate("note",Rating.GOOD,"",false,null,"review",Preferences(),600)
        repo.deleteChapter("u");assertNull(repo.snapshot().workspace.documents.single().unitId)
        val stale=repo.snapshot()
        try{documents.excerpt(doc,0,"New text",null,"stale","Stale",null,700);fail()}catch(_:IllegalArgumentException){}
        assertEquals(stale,repo.snapshot())
        repo.deleteSubject("s");val history=repo.snapshot();assertTrue(history.workspace.documents.isEmpty());assertEquals(listOf(asset),history.workspace.attachments);assertTrue(history.learningEvents.single().snapshot.answer.contains("document:doc?page=2"));Portability.validate(history)
    }
    @Test fun fullJsonRestoreAndRepeatedDocumentImportsKeepSidecarData(): Unit=runBlocking {
        documents.add(asset,doc);documents.page(doc.id,2);documents.bookmark(doc.id,2,"Later")
        val backup=Portability.decode(Portability.encode(repo.snapshot()));db.clearAllTables();repo.import(backup);repo.import(backup);assertEquals(backup,repo.snapshot())
    }
}
