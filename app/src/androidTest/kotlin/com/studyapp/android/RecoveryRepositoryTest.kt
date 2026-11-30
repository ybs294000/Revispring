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

@RunWith(AndroidJUnit4::class) class RecoveryRepositoryTest {
    private lateinit var db:StudyDatabase;private lateinit var repo:StudyRepository;private lateinit var content:ContentRepository;private lateinit var recovery:RecoveryRepository
    @Before fun setup():Unit=runBlocking {
        db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),StudyDatabase::class.java).build();repo=StudyRepository(db);content=ContentRepository(db,repo);recovery=RecoveryRepository(db,repo)
        repo.save(Subject("s","Science"));repo.save(Chapter("u","s","Cells"));content.save(Note("n","s","u","Note","Cell membranes",tags=listOf("Biology")),100)
        content.save(Deck("d","s","u","Deck",listOf(Flashcard("c1","Front","Back"),Flashcard("c2","Second","Answer"))),100)
        repo.save(Quiz("q","s","u","Quiz",questions=listOf(Question("question","Prompt",options=listOf(Option("yes","Yes"),Option("no","No")),correctIds=setOf("yes")))))
    }
    @After fun close(){db.close()}
    private suspend fun trash(ref:ContentRef,id:String="delete"){recovery.delete(ref,recovery.preview(ref).definitionVersion(),id,200)}
    @Test fun subjectDeletionAndBackupRestoreRetainHistorySchedulesAndRecoveryPayload():Unit=runBlocking {
        content.rate("c1",Rating.GOOD,"Answer",false,null,"review",Preferences(),150)
        val before=repo.snapshot();repo.deleteSubject("s");val deleted=repo.snapshot()
        assertTrue(deleted.subjects.isEmpty());assertEquals(before.learningEvents,deleted.learningEvents);assertTrue(deleted.learningStates.isEmpty());assertEquals(1,deleted.workspace.trash.size)
        val target=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),StudyDatabase::class.java).build()
        try{val r=StudyRepository(target);r.import(Portability.decode(Portability.encode(deleted)));RecoveryRepository(target,r).restore(deleted.workspace.trash.single().id,"restore",now=300)
            val actual=r.snapshot();assertEquals(before.subjects,actual.subjects);assertEquals(before.decks,actual.decks);assertEquals(before.quizzes,actual.quizzes);assertEquals(before.learningStates,actual.learningStates);assertEquals(before.learningEvents,actual.learningEvents)
        }finally{target.close()}
    }
    @Test fun childDeletionAndUnitRestorationKeepNewAuthoringAndExactSchedules():Unit=runBlocking {
        val original=repo.snapshot();trash(ContentRef(ContentKind.CARD,"c1"));val deleted=repo.snapshot()
        assertEquals(listOf("c2"),deleted.decks.single().cards.map {it.id});assertFalse(deleted.learningStates.any {it.itemId=="c1"})
        recovery.restore("delete","restore",now=300);assertEquals(original.decks,repo.snapshot().decks);assertEquals(original.learningStates.associateBy {it.itemId},repo.snapshot().learningStates.associateBy {it.itemId})
        repo.deleteChapter("u");content.save(repo.snapshot().notes.single().copy(markdown="New work"),400)
        val snapshot=repo.snapshot().workspace.trash.single();val result=recovery.restore(snapshot.id,"restore-unit",now=500)
        assertEquals(1,result.event!!.skipped);assertNull(repo.snapshot().notes.single().chapterId);assertEquals("u",repo.snapshot().decks.single().chapterId)
    }
    @Test fun writeFailureRollsBackDefinitionsSchedulesAndTrashReceipt():Unit=runBlocking {
        WorkspaceRepository(db,repo).update {it.copy(knowledge=KnowledgeState(favourites=setOf(ContentRef(ContentKind.NOTE,"n"))))}
        val before=repo.snapshot();db.openHelper.writableDatabase.execSQL("CREATE TRIGGER reject_recovery BEFORE UPDATE ON workspace_state BEGIN SELECT RAISE(ABORT,'injected workspace failure'); END")
        // Ensure the row already exists, so Room's upsert takes its update branch.
        try{trash(ContentRef(ContentKind.NOTE,"n"));fail("The injected failure must abort deletion")}catch(_:android.database.sqlite.SQLiteException){}
        assertEquals(before,repo.snapshot())
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER reject_recovery")
    }
    @Test fun bulkDeletionIsAllOrNothingWhenTrashCapacityIsExceeded():Unit=runBlocking {
        trash(ContentRef(ContentKind.NOTE,"n"));val current=repo.snapshot();val entry=current.workspace.trash.single()
        WorkspaceRepository(db,repo).update {it.copy(trash=(1..99).map {index->entry.copy(id="old-$index")})}
        val before=repo.snapshot();val expected=BulkCollections.versions(before,setOf(CollectionKey(CollectionKind.QUIZ,"q"),CollectionKey(CollectionKind.DECK,"d")))
        try{FeatureSettingsRepository(db,repo).bulk(expected,null,true);fail()}catch(_:IllegalArgumentException){}
        assertEquals(before,repo.snapshot())
    }
    @Test fun fileDatabaseReopenReplaysRestoreAndPurgeWithoutDuplicatingData():Unit=runBlocking {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>();val name="recovery-reopen-${newId()}.db";var open:StudyDatabase?=null
        try{
            var disk=Room.databaseBuilder(context,StudyDatabase::class.java,name).build();open=disk;var r=StudyRepository(disk);r.import(repo.snapshot());var recovery=RecoveryRepository(disk,r)
            val ref=ContentRef(ContentKind.NOTE,"n");val version=recovery.preview(ref).definitionVersion();recovery.delete(ref,version,"disk-delete",200);disk.close();open=null
            disk=Room.databaseBuilder(context,StudyDatabase::class.java,name).build();open=disk;r=StudyRepository(disk);recovery=RecoveryRepository(disk,r)
            assertTrue(recovery.delete(ref,version,"disk-delete",201).reused);recovery.restore("disk-delete","disk-restore",now=300);disk.close();open=null
            disk=Room.databaseBuilder(context,StudyDatabase::class.java,name).build();open=disk;r=StudyRepository(disk);recovery=RecoveryRepository(disk,r)
            assertTrue(recovery.restore("disk-delete","disk-restore",now=301).reused);assertEquals(1,r.snapshot().notes.size)
            recovery.delete(ref,recovery.preview(ref).definitionVersion(),"delete-again",400);recovery.purge("delete-again","disk-purge",500);assertTrue(recovery.purge("delete-again","disk-purge",501).reused);assertTrue(r.snapshot().notes.isEmpty())
        }finally{open?.close();check(name.matches(Regex("recovery-reopen-[a-f0-9-]+\\.db")));context.deleteDatabase(name)}
    }
    @Test fun tenThousandCardDeckSurvivesChunkedTrashPayloadAndRestore():Unit=runBlocking {
        content.save(Deck("large","s","u","Large deck",(1..10000).map {Flashcard("large-$it","Front $it","Back $it")}),100)
        val before=repo.snapshot();trash(ContentRef(ContentKind.DECK,"large"));val deleted=repo.snapshot();assertFalse(deleted.decks.any {it.id=="large"})
        assertEquals(10000,Portability.decode(Portability.encode(deleted)).workspace.trash.single().content.decks.single().cards.size)
        recovery.restore("delete","restore-large",now=300);assertEquals(before.decks,repo.snapshot().decks);assertEquals(before.learningStates,repo.snapshot().learningStates)
    }

    @Test fun permanentRemovalHasTransactionalReceiptAndPreservesAllExistingTrash():Unit=runBlocking {
        trash(ContentRef(ContentKind.NOTE,"n"));val entry=repo.snapshot().workspace.trash.single()
        WorkspaceRepository(db,repo).update {it.copy(trash=(1..100).map {entry.copy(id="retained-$it")})}
        val ref=ContentRef(ContentKind.DECK,"d");val preview=recovery.options(ref);assertFalse(preview.trashAvailable)
        val before=repo.snapshot();recovery.deletePermanently(ref,preview.version,"explicit",300)
        val next=repo.snapshot();assertTrue(next.decks.isEmpty());assertEquals(before.workspace.trash,next.workspace.trash)
        assertEquals(before.learningEvents,next.learningEvents);assertEquals(RecoveryAction.DELETE,next.workspace.recoveryEvents.single().action)
        assertTrue(recovery.deletePermanently(ref,preview.version,"explicit",301).reused);assertEquals(next,repo.snapshot())
    }
    @Test fun latePermanentDeleteFailureRollsBackDefinitionsAndReceipt():Unit=runBlocking {
        WorkspaceRepository(db,repo).update {it.copy(knowledge=KnowledgeState(favourites=setOf(ContentRef(ContentKind.NOTE,"n"))))}
        val ref=ContentRef(ContentKind.NOTE,"n");val preview=recovery.options(ref);val before=repo.snapshot()
        db.openHelper.writableDatabase.execSQL("CREATE TRIGGER reject_permanent BEFORE UPDATE ON workspace_state BEGIN SELECT RAISE(ABORT,'injected failure'); END")
        try{recovery.deletePermanently(ref,preview.version,"explicit",300);fail("Must roll back")}catch(_:android.database.sqlite.SQLiteException){}
        assertEquals(before,repo.snapshot());db.openHelper.writableDatabase.execSQL("DROP TRIGGER reject_permanent")
    }
}
