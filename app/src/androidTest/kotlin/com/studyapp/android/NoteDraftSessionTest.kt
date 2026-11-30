package com.studyapp.android

import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.data.*
import com.studyapp.engine.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class) class NoteDraftSessionTest {
    private val app=ApplicationProvider.getApplicationContext<Context>()
    private lateinit var root:File;private lateinit var ctx:Context;private lateinit var db:StudyDatabase;private lateinit var repo:StudyRepository;private lateinit var content:ContentRepository;private lateinit var images:ImageStorage;private lateinit var store:DraftStore;private lateinit var controller:AuthoringDraftController
    private val original=Note("n","s","u","Note","Original body",updatedAt=100)
    @Before fun setup():Unit=runBlocking {
        root=File(app.cacheDir,"note-session-${newId()}").apply {check(mkdir())}
        ctx=object:ContextWrapper(app){override fun getFilesDir()=File(root,"files").apply {mkdirs()};override fun getNoBackupFilesDir()=File(root,"private").apply {mkdirs()};override fun getCacheDir()=File(root,"cache").apply {mkdirs()}}
        db=Room.inMemoryDatabaseBuilder(app,StudyDatabase::class.java).build();repo=StudyRepository(db);content=ContentRepository(db,repo);images=ImageStorage(ctx);store=DraftStore(ctx);controller=AuthoringDraftController(db,repo,content,store,images,ctx)
        withContext(Dispatchers.IO){repo.save(Subject("s","Science"));repo.save(Chapter("u","s","Cells"));content.save(original,100)}
    }
    @After fun close():Unit=runBlocking {controller.resetForTests();db.close();check(root.canonicalFile.parentFile==app.cacheDir.canonicalFile);root.deleteRecursively()}
    private suspend fun open(wanted:String?=null)=((controller.open("s","n",false,false,"u",wanted)) as DraftOpen.Ready).session
    private suspend fun waitFor(condition:()->Boolean){withTimeout(30000){while(!condition())delay(25)}}
    @Test fun keepReopenUndoRedoAndCanonicalSaveRetainBodyAndRefreshChangedContent():Unit=runBlocking {
        val before=withContext(Dispatchers.IO){repo.snapshot()};val s=open()
        withContext(Dispatchers.Main){s.edit("body"){it.copy(markdown="First 😀")};s.edit("other"){it.copy(markdown="Second नमस्ते")};s.undo()}
        waitFor {s.state.value.persistedRevision==s.state.value.record.text.revision}
        val id=s.state.value.record.id;withContext(Dispatchers.Main){s.keep()};waitFor {s.state.value.completed}
        assertEquals(original,withContext(Dispatchers.IO){repo.snapshot().notes.single()})
        val resumed=open(id);assertEquals("First 😀",resumed.note().markdown);withContext(Dispatchers.Main){resumed.redo();resumed.save()};waitFor {resumed.state.value.completed}
        val after=withContext(Dispatchers.IO){repo.snapshot()};assertEquals("Second नमस्ते",after.notes.single().markdown);assertEquals(after.notes.single().updatedAt,after.learningStates.single().dueAt);assertEquals(0,after.learningStates.single().repetitions);assertEquals(before.learningEvents,after.learningEvents);assertEquals(1,after.workspace.editorSaves.size);assertNull(store.read(id))
    }
    @Test fun staleSavedSourceRejectsAndCopyPreservesBothVersions():Unit=runBlocking {
        val s=open();withContext(Dispatchers.Main){s.edit("body"){it.copy(markdown="My unfinished work")}}
        withContext(Dispatchers.IO){content.save(original.copy(markdown="New saved content"),200)}
        withContext(Dispatchers.Main){s.save()};waitFor {!s.state.value.working && s.state.value.error!=null}
        assertEquals("My unfinished work",s.note().markdown);assertEquals("New saved content",withContext(Dispatchers.IO){repo.snapshot().notes.single().markdown})
        withContext(Dispatchers.Main){s.save("Rescued copy","s")};waitFor {s.state.value.completed}
        val p=withContext(Dispatchers.IO){repo.snapshot()};assertEquals(2,p.notes.size);assertEquals("My unfinished work",p.notes.single {it.title=="Rescued copy"}.markdown);assertEquals("New saved content",p.notes.single {it.id=="n"}.markdown);assertNotEquals("n",s.state.value.savedTarget)
    }
    @Test fun privateUndoImagesStayPinnedAfterCanonicalRemovalUntilDiscard():Unit=runBlocking {
        val bytes="<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"10\" height=\"10\"><rect width=\"10\" height=\"10\" fill=\"blue\"/></svg>".toByteArray()
        val asset=withContext(Dispatchers.IO){images.importLeased(bytes.inputStream(),"Diagram.svg","seed")}
        withContext(Dispatchers.IO){content.save(original.copy(markdown="![Figure](media:${asset.id})"),100);images.releaseLease("seed")}
        val s=open();withContext(Dispatchers.Main){s.edit("body"){it.copy(markdown="Image removed from current draft")}}
        waitFor {s.state.value.persistedRevision==s.state.value.record.text.revision}
        withContext(Dispatchers.IO){content.save(original.copy(markdown="Saved without image"),200);assertEquals(0,StorageMaintenance(db,repo,images,com.studyapp.android.features.ai.AiJobStore(ctx)).clean().media.removed);assertNotNull(images.readVerified(asset.id))}
        withContext(Dispatchers.Main){s.discard()};waitFor {s.state.value.completed}
        withContext(Dispatchers.IO){assertEquals(1,StorageMaintenance(db,repo,images,com.studyapp.android.features.ai.AiJobStore(ctx)).clean().media.removed);assertNull(images.readVerified(asset.id))}
    }
    @Test fun committedReceiptClosesARetainedDraftWhenANewControllerOpensIt():Unit=runBlocking {
        val s=open();withContext(Dispatchers.Main){s.edit("body"){it.copy(markdown="Already committed")}};waitFor {s.state.value.persistedRevision==s.state.value.record.text.revision}
        val record=s.state.value.record;withContext(Dispatchers.IO){content.saveDraftNote(record,"committed-before-cleanup",200)}
        val fresh=AuthoringDraftController(db,repo,content,DraftStore(ctx),images,ctx)
        val opened=fresh.open("s","n",false,false,"u",record.id)
        assertTrue(opened is DraftOpen.Finished);assertEquals("n",(opened as DraftOpen.Finished).target);assertNull(store.read(record.id));assertEquals("Already committed",withContext(Dispatchers.IO){repo.snapshot().notes.single().markdown})
    }
    @Test fun sourceAcknowledgementFailureRollsBackContentAndReceiptAndReplayDoesNotOverwriteLaterWork():Unit=runBlocking {
        val s=open();withContext(Dispatchers.Main){s.edit("body"){it.copy(markdown="Saved request")}};val record=s.state.value.record
        withContext(Dispatchers.IO){
            WorkspaceRepository(db,repo).update {it.copy(knowledge=KnowledgeState(favourites=setOf(ContentRef(ContentKind.NOTE,"n"))))};val before=repo.snapshot()
            db.openHelper.writableDatabase.execSQL("CREATE TRIGGER reject_note_receipt BEFORE UPDATE ON workspace_state BEGIN SELECT RAISE(ABORT,'injected receipt failure'); END")
            try{content.saveDraftNote(record,"operation",200);fail()}catch(_:android.database.sqlite.SQLiteException){}
            assertEquals(before,repo.snapshot());db.openHelper.writableDatabase.execSQL("DROP TRIGGER reject_note_receipt")
            val receipt=content.saveDraftNote(record,"operation",200);content.save(repo.snapshot().notes.single().copy(markdown="Later edit"),300)
            assertEquals(receipt,content.saveDraftNote(record,"operation",400));assertEquals("Later edit",repo.snapshot().notes.single().markdown)
        }
    }
    @Test fun delayedAttachmentReadsTheLatestTypedBodyAndMaximumNoteDraftIsDurable():Unit=runBlocking {
        val s=open();val text="x".repeat(79800)
        withContext(Dispatchers.Main){s.edit("body"){it.copy(markdown=text)};s.edit("body"){it.copy(markdown=it.markdown+" Typed while importing")};s.edit("image"){it.copy(markdown=ImageMarkup.append(it.markdown,"a".repeat(64),"Diagram",80000))}}
        waitFor {s.state.value.persistedRevision==s.state.value.record.text.revision}
        assertTrue(s.note().markdown.startsWith(text+" Typed while importing"));assertTrue(s.note().markdown.contains("media:"));assertEquals(s.state.value.record,store.read(s.state.value.record.id)!!.draft)
    }
    @Test fun staleDraftListCannotDiscardNewerActiveWork():Unit=runBlocking {
        val s=open();val old=store.read(s.state.value.record.id)!!;withContext(Dispatchers.Main){s.edit("body"){it.copy(markdown="Newer work")}}
        try {controller.discard(old);fail()}catch(_:IllegalArgumentException){}
        assertFalse(s.closed);assertEquals("Newer work",s.note().markdown)
    }
    @Test fun noteToSheetConversionPreservesStudyProgress():Unit=runBlocking {
        withContext(Dispatchers.IO){content.rate("n",Rating.GOOD,"",true,100,"rating",Preferences(),2000)}
        val before=withContext(Dispatchers.IO){repo.snapshot().learningStates.single()};val s=open()
        withContext(Dispatchers.Main){s.edit("sheet"){it.copy(sheet=true)};s.save()};waitFor {s.state.value.completed}
        val after=withContext(Dispatchers.IO){repo.snapshot().learningStates.single()};assertEquals(before.copy(kind=LearningKind.SHEET),after)
    }
    @Test fun titleAndChapterEditsPreserveScheduleAndPastEvidence():Unit=runBlocking {
        withContext(Dispatchers.IO){content.rate("n",Rating.GOOD,"Recall",true,100,"rating",Preferences(),2000)}
        val before=withContext(Dispatchers.IO){repo.snapshot()};val s=open()
        withContext(Dispatchers.Main){s.edit("title"){it.copy(title="Renamed note")};s.edit("chapter"){it.copy(chapterId=null)};s.save()};waitFor {s.state.value.completed}
        val after=withContext(Dispatchers.IO){repo.snapshot()};assertEquals(before.learningStates,after.learningStates);assertEquals(before.learningEvents,after.learningEvents);assertEquals("Renamed note",after.notes.single().title);assertNull(after.notes.single().chapterId)
    }

    @Test fun rawTagSeparatorsReopenAndUndoBeforeCanonicalSave():Unit=runBlocking {
        val s=open();withContext(Dispatchers.Main){s.editTags("Biology, ")};waitFor {s.state.value.persistedRevision==s.state.value.record.text.revision}
        val id=s.state.value.record.id;withContext(Dispatchers.Main){s.keep()};waitFor {s.state.value.completed}
        val resumed=open(id);assertEquals("Biology, ",resumed.form().tagsText)
        withContext(Dispatchers.Main){resumed.undo()};assertEquals("",resumed.form().tagsText)
        withContext(Dispatchers.Main){resumed.redo();resumed.editTags("Biology, Chemistry, ");resumed.save()};waitFor {resumed.state.value.completed}
        assertEquals(listOf("Biology","Chemistry"),withContext(Dispatchers.IO){repo.snapshot().notes.single().tags})
    }
    @Test fun explicitDiscardCanRemoveAnUnreadableOwnedFileWithoutTouchingCanonicalContent():Unit=runBlocking {
        val s=open();val id=s.state.value.record.id
        withContext(Dispatchers.IO){File(ctx.noBackupFilesDir,"authoring-drafts-v1/$id.json").writeText("unreadable",Charsets.UTF_8)}
        withContext(Dispatchers.Main){s.discard()};waitFor {!s.state.value.working}
        assertTrue(s.state.value.error.orEmpty(),s.state.value.completed);assertNull(store.read(id));assertEquals(original,withContext(Dispatchers.IO){repo.snapshot().notes.single()})
    }
    @Test fun privateByteQuotaFailureStillAllowsCanonicalSaveOfAcceptedWork():Unit=runBlocking {
        val s=open()
        withContext(Dispatchers.IO){repeat(19){i->store.write(EditorDraft("fill-$i",EditorKind.QA,ContentRef(ContentKind.QA_PROMPT,"prompt-$i"),ContentRef(ContentKind.QA_BANK,"bank-$i"),null,"Quota fixture",100,TextEdits.fresh("x".repeat(1700000),100)),null)}}
        withContext(Dispatchers.Main){repeat(12){i->s.edit("body-$i"){it.copy(markdown=(if(i%2==0)"a" else "b").repeat(80000))}}}
        waitFor {s.state.value.diskError!=null};assertEquals(80000,s.note().markdown.length)
        withContext(Dispatchers.Main){s.save()};waitFor {!s.state.value.working}
        assertTrue(s.state.value.error.orEmpty(),s.state.value.completed);assertEquals("b".repeat(80000),withContext(Dispatchers.IO){repo.snapshot().notes.single().markdown});assertEquals(19,store.list().drafts.size)
    }
    @Test fun changingOnlyTheBodyDoesNotSplitAnImportedCommaTag():Unit=runBlocking {
        withContext(Dispatchers.IO){content.save(original.copy(tags=listOf("Biology, Chemistry")),100)}
        val s=open();withContext(Dispatchers.Main){s.edit("body"){it.copy(markdown="Edited body")};s.save()};waitFor {s.state.value.completed}
        assertEquals(listOf("Biology, Chemistry"),withContext(Dispatchers.IO){repo.snapshot().notes.single().tags})
    }
    @Test fun rendererOversizedMathDoesNotBlockPrivateImageRetentionAndRepair():Unit=runBlocking {
        val s=open();val text=("\$x\$ ").repeat(501)+"![Figure](media:${"a".repeat(64)})"
        withContext(Dispatchers.Main){s.edit("body"){it.copy(markdown=text)}}
        waitFor {s.state.value.persistedRevision==s.state.value.record.text.revision}
        assertNull(s.state.value.diskError);val id=s.state.value.record.id
        withContext(Dispatchers.Main){s.keep()};waitFor {s.state.value.completed}
        val resumed=open(id);assertEquals(text,resumed.note().markdown)
        withContext(Dispatchers.Main){resumed.edit("repair"){it.copy(markdown="Repaired body")};resumed.save()};waitFor {resumed.state.value.completed}
        assertEquals("Repaired body",withContext(Dispatchers.IO){repo.snapshot().notes.single().markdown})
    }
}
