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

@RunWith(AndroidJUnit4::class) class QaDraftSessionTest {
    private val app=ApplicationProvider.getApplicationContext<Context>()
    private lateinit var root:File;private lateinit var ctx:Context;private lateinit var db:StudyDatabase
    private lateinit var repo:StudyRepository;private lateinit var content:ContentRepository;private lateinit var images:ImageStorage
    private lateinit var store:DraftStore;private lateinit var controller:AuthoringDraftController
    private val question=RecallQuestion("q","What transfers energy?","ATP transfers energy.",KeywordPolicy(listOf("ATP"),listOf("energy"),60))
    private val sibling=RecallQuestion("other","Explain diffusion","Particles move down a gradient.")
    private val bank=QaBank("bank","s",title="Cells",questions=listOf(question,sibling))
    @Before fun setup():Unit=runBlocking {
        root=File(app.cacheDir,"qa-draft-${newId()}").apply {check(mkdir())}
        ctx=object:ContextWrapper(app){override fun getFilesDir()=File(root,"files").apply {mkdirs()};override fun getNoBackupFilesDir()=File(root,"private").apply {mkdirs()};override fun getCacheDir()=File(root,"cache").apply {mkdirs()}}
        db=Room.inMemoryDatabaseBuilder(app,StudyDatabase::class.java).build();repo=StudyRepository(db);content=ContentRepository(db,repo);images=ImageStorage(ctx);store=DraftStore(ctx);controller=AuthoringDraftController(db,repo,content,store,images,ctx)
        withContext(Dispatchers.IO){repo.save(Subject("s","Biology"));content.save(bank,100);content.save(QaBank("dest","s",title="Rescue bank"),100)}
    }
    @After fun close():Unit=runBlocking {controller.resetForTests();db.close();check(root.canonicalFile.parentFile==app.cacheDir.canonicalFile);root.deleteRecursively()}
    private suspend fun open(wanted:String?=null)=((controller.openQa("bank","q",false,wanted)) as DraftOpen.Ready).session
    private suspend fun waitFor(condition:()->Boolean){withTimeout(30000){while(!condition())delay(25)}}
    private suspend fun snapshot()=withContext(Dispatchers.IO){repo.snapshot()}
    @Test fun incompleteNumbersKeywordsAndUndoRedoReopenBeforeSafeCanonicalSave():Unit=runBlocking {
        val s=open();withContext(Dispatchers.Main){s.editQa("required"){it.copy(requiredText="ATP\n\n",requiredEdited=true)};s.editQa("threshold"){it.copy(thresholdText="-",thresholdEdited=true)}}
        waitFor {s.state.value.persistedRevision==s.state.value.record.text.revision};val id=s.state.value.record.id
        withContext(Dispatchers.Main){s.keep()};waitFor {s.state.value.completed}
        val resumed=open(id);assertEquals("-",resumed.qaForm().thresholdText);assertEquals("ATP\n\n",resumed.qaForm().requiredText)
        withContext(Dispatchers.Main){resumed.undo()};assertEquals("60",resumed.qaForm().thresholdText)
        withContext(Dispatchers.Main){resumed.redo();resumed.save()};waitFor {!resumed.state.value.working && resumed.state.value.error!=null}
        assertEquals(question,snapshot().qaBanks.single {it.id=="bank"}.questions.first());assertFalse(resumed.closed)
        withContext(Dispatchers.Main){resumed.editQa("threshold"){it.copy(thresholdText="75",thresholdEdited=true)};resumed.save()};waitFor {resumed.state.value.completed}
        val saved=snapshot();assertEquals(75,saved.qaBanks.single {it.id=="bank"}.questions.first().keywords.threshold);assertEquals(1,saved.workspace.editorSaves.size);assertNull(store.read(id))
    }
    @Test fun canonicalSaveRetainsSiblingEditsTheirSchedulesAndHistoricalEvidence():Unit=runBlocking {
        withContext(Dispatchers.IO){content.rate("other",Rating.GOOD,"A gradient",true,100,"rating",Preferences(),2000)}
        val s=open();withContext(Dispatchers.Main){s.editQa("answer"){it.copy(question=it.question.copy(answer="Edited explanation"))}}
        withContext(Dispatchers.IO){content.save(bank.copy(title="Renamed",questions=listOf(sibling.copy(prompt="New sibling title"),question)),3000)}
        val before=snapshot();withContext(Dispatchers.Main){s.save()};waitFor {s.state.value.completed}
        val after=snapshot();assertEquals(listOf("other","q"),after.qaBanks.single {it.id=="bank"}.questions.map {it.id});assertEquals("New sibling title",after.qaBanks.single {it.id=="bank"}.questions.first().prompt)
        assertEquals(before.learningStates.single {it.itemId=="other"},after.learningStates.single {it.itemId=="other"});assertEquals(before.learningEvents,after.learningEvents)
        assertEquals("Edited explanation",after.qaBanks.single {it.id=="bank"}.questions.last().answer)
    }
    @Test fun staleSourceRejectsAndCopyRescueHasFreshProgressAndReplayDoesNotResurrect():Unit=runBlocking {
        val s=open();withContext(Dispatchers.Main){s.editQa("answer"){it.copy(question=it.question.copy(answer="Private explanation"))}}
        withContext(Dispatchers.IO){content.save(bank.copy(questions=listOf(question.copy(answer="External update"),sibling)),200)}
        withContext(Dispatchers.Main){s.save()};waitFor {!s.state.value.working && s.state.value.error!=null};val record=s.state.value.record
        withContext(Dispatchers.Main){s.saveCopy(ContentRef(ContentKind.QA_BANK,"dest"))};waitFor {s.state.value.completed}
        val p=snapshot();val copy=p.qaBanks.single {it.id=="dest"}.questions.single();assertNotEquals("q",copy.id);assertEquals("Private explanation",copy.answer);assertEquals("External update",p.qaBanks.single {it.id=="bank"}.questions.first().answer)
        assertEquals(ContentRef(ContentKind.QA_BANK,"dest"),s.state.value.savedParent);assertEquals(0,p.learningStates.single {it.itemId==copy.id}.repetitions)
        val receipt=p.workspace.editorSaves.single()
        withContext(Dispatchers.IO){content.save(p.qaBanks.single {it.id=="dest"}.copy(questions=emptyList()),300);assertEquals(receipt,content.saveDraftQa(record,receipt.id,ContentRef(ContentKind.QA_BANK,"dest"),400))}
        assertTrue(snapshot().qaBanks.single {it.id=="dest"}.questions.isEmpty());assertEquals(1,snapshot().workspace.editorSaves.size)
    }
    @Test fun retainedDraftCanRecoverAfterItsParentBankWasDeleted():Unit=runBlocking {
        val s=open();withContext(Dispatchers.Main){s.editQa("answer"){it.copy(question=it.question.copy(answer="Rescued after deletion"))};s.keep()};waitFor {s.state.value.completed};val id=s.state.value.record.id
        withContext(Dispatchers.IO){content.delete(LearningKind.QA,"bank")}
        val resumed=open(id);assertEquals("Rescued after deletion",resumed.qaForm().question.answer)
        withContext(Dispatchers.Main){resumed.save()};waitFor {!resumed.state.value.working && resumed.state.value.error!=null}
        withContext(Dispatchers.Main){resumed.saveCopy(ContentRef(ContentKind.QA_BANK,"dest"))};waitFor {resumed.state.value.completed}
        val p=snapshot();assertEquals("Rescued after deletion",p.qaBanks.single().questions.single().answer);assertTrue(p.workspace.trash.any {ContentRef(ContentKind.QA_BANK,"bank") in it.removed});assertNull(store.read(id))
    }
    @Test fun lateReceiptFailureRollsBackTheLatestBankAndAllSchedules():Unit=runBlocking {
        val s=open();withContext(Dispatchers.Main){s.editQa("answer"){it.copy(question=it.question.copy(answer="Should roll back"))}};val record=s.state.value.record
        withContext(Dispatchers.IO){
            WorkspaceRepository(db,repo).update {it.copy(knowledge=KnowledgeState(favourites=setOf(ContentRef(ContentKind.QA_BANK,"bank"))))};val before=repo.snapshot()
            db.openHelper.writableDatabase.execSQL("CREATE TRIGGER reject_qa_receipt BEFORE UPDATE ON workspace_state BEGIN SELECT RAISE(ABORT,'injected receipt failure'); END")
            try{content.saveDraftQa(record,"qa-operation",now=200);fail()}catch(_:android.database.sqlite.SQLiteException){}
            assertEquals(before,repo.snapshot());db.openHelper.writableDatabase.execSQL("DROP TRIGGER reject_qa_receipt")
            val receipt=content.saveDraftQa(record,"qa-operation",now=200);content.save(repo.snapshot().qaBanks.single {it.id=="bank"}.copy(questions=listOf(question.copy(answer="Later canonical edit"),sibling)),300)
            assertEquals(receipt,content.saveDraftQa(record,"qa-operation",now=400));assertEquals("Later canonical edit",repo.snapshot().qaBanks.single {it.id=="bank"}.questions.first().answer)
        }
    }
    @Test fun imagePinsCoverCurrentUndoAndRedoEvenAfterTheCanonicalImageIsRemoved():Unit=runBlocking {
        val svg="<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"10\" height=\"10\"><rect width=\"10\" height=\"10\" fill=\"blue\"/></svg>"
        val image=withContext(Dispatchers.IO){images.importLeased(svg.byteInputStream(),"Figure.svg","seed")}
        withContext(Dispatchers.IO){content.save(bank.copy(questions=listOf(question.copy(answer="![Figure](media:${image.id})"),sibling)),100);images.releaseLease("seed")}
        val s=open();withContext(Dispatchers.Main){s.editQa("answer"){it.copy(question=it.question.copy(answer="Removed visible image"))}}
        waitFor {s.state.value.persistedRevision==s.state.value.record.text.revision}
        withContext(Dispatchers.IO){content.save(bank,200);assertEquals(0,StorageMaintenance(db,repo,images,com.studyapp.android.features.ai.AiJobStore(ctx)).clean().media.removed);assertNotNull(images.readVerified(image.id))}
        withContext(Dispatchers.Main){s.discard()};waitFor {s.state.value.completed}
        withContext(Dispatchers.IO){assertEquals(1,StorageMaintenance(db,repo,images,com.studyapp.android.features.ai.AiJobStore(ctx)).clean().media.removed)}
    }
    @Test fun maximumFormAndDelayedImageAppendUseTheLatestTypedState():Unit=runBlocking {
        val s=open();withContext(Dispatchers.Main){s.editQa("prompt"){it.copy(question=it.question.copy(prompt="p".repeat(20000)))};s.editQa("answer"){it.copy(question=it.question.copy(answer="a".repeat(39800)))};s.editQa("answer"){it.copy(question=it.question.copy(answer=it.question.answer+" Typed while importing"))};s.editQa("image"){it.copy(question=it.question.copy(answer=ImageMarkup.append(it.question.answer,"a".repeat(64),"Figure",40000)))}}
        waitFor {s.state.value.persistedRevision==s.state.value.record.text.revision};assertTrue(s.qaForm().question.answer.contains("Typed while importing"));assertEquals(20000,s.qaForm().question.prompt.length);assertEquals(s.state.value.record,store.read(s.state.value.record.id)!!.draft)
    }
    @Test fun reopeningAFileDatabaseRecognisesAnAcknowledgedSaveBeforeDraftCleanup():Unit=runBlocking {
        controller.resetForTests();db.close();val file=File(root,"persistent.db")
        db=Room.databaseBuilder(app,StudyDatabase::class.java,file.absolutePath).build();repo=StudyRepository(db);content=ContentRepository(db,repo);controller=AuthoringDraftController(db,repo,content,store,images,ctx)
        withContext(Dispatchers.IO){repo.save(Subject("s","Biology"));content.save(bank,100)}
        val s=open();withContext(Dispatchers.Main){s.editQa("answer"){it.copy(question=it.question.copy(answer="Committed before cleanup"))}};waitFor {s.state.value.persistedRevision==s.state.value.record.text.revision};val record=s.state.value.record
        withContext(Dispatchers.IO){content.saveDraftQa(record,"reopen-operation",now=200);content.save(bank.copy(questions=listOf(question.copy(answer="Later version"),sibling)),300)}
        withContext(Dispatchers.Main){s.keep()};waitFor {s.state.value.completed};db.close()
        db=Room.databaseBuilder(app,StudyDatabase::class.java,file.absolutePath).build();repo=StudyRepository(db);content=ContentRepository(db,repo);controller=AuthoringDraftController(db,repo,content,DraftStore(ctx),images,ctx)
        val opened=controller.openQa("bank","q",false,record.id);assertTrue(opened is DraftOpen.Finished);assertEquals("q",(opened as DraftOpen.Finished).target);assertEquals(ContentRef(ContentKind.QA_BANK,"bank"),opened.parent);assertNull(store.read(record.id));assertEquals("Later version",snapshot().qaBanks.single().questions.first().answer)
    }
    @Test fun collectionMetadataEditsRetainConcurrentChildrenAndRejectStaleMetadata():Unit=runBlocking {
        withContext(Dispatchers.IO){
            repo.save(Chapter("u","s","Cells"));content.save(bank.copy(questions=listOf(question.copy(answer="New child answer"),sibling)),200)
            content.renameCollection(LearningKind.QA,"bank","Renamed bank",bank.title,300)
            content.changeCollectionChapter(LearningKind.QA,"bank","u",null,400)
            val saved=repo.snapshot().qaBanks.single {it.id=="bank"};assertEquals("New child answer",saved.questions.first().answer);assertEquals("u",saved.chapterId)
            try{content.renameCollection(LearningKind.QA,"bank","Stale name",bank.title,500);fail()}catch(_:IllegalArgumentException){}
            try{content.changeCollectionChapter(LearningKind.QA,"bank",null,null,500);fail()}catch(_:IllegalArgumentException){}
            val deck=Deck("deck","s",title="Cards",cards=listOf(Flashcard("card","Front","Original")))
            content.save(deck,100);content.save(deck.copy(cards=listOf(deck.cards.single().copy(back="Concurrent card edit"))),200)
            content.renameCollection(LearningKind.FLASHCARD,"deck","Renamed deck",deck.title,300);content.changeCollectionChapter(LearningKind.FLASHCARD,"deck","u",null,400)
            val latest=repo.snapshot().decks.single();assertEquals("Concurrent card edit",latest.cards.single().back);assertEquals("u",latest.chapterId)
        }
    }
}
