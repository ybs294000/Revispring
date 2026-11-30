package com.studyapp.android

import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.data.*
import com.studyapp.android.features.ai.*
import com.studyapp.engine.*
import kotlinx.coroutines.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class) class AiRepositoryTest {
    private val app=ApplicationProvider.getApplicationContext<Context>()
    private lateinit var root:File;private lateinit var ctx:Context;private lateinit var db:StudyDatabase
    private lateinit var repo:StudyRepository;private lateinit var content:ContentRepository
    private lateinit var vault:AiKeyVault;private lateinit var store:AiJobStore;private lateinit var ai:AiRepository
    private val key="test-only-provider-key-not-valid"
    private val source=Note("source","s",title="Cells",markdown="ATP carries energy.",updatedAt=100)
    private var calls=0;private var received:AiRequest?=null
    private var answer: suspend (AiRequest)->String = { response(AiOutput(1,"Generated",text="A useful explanation.")) }
    private val transport=object:AiTransport {override suspend fun complete(request:AiRequest,key:String):String {assertEquals(this@AiRepositoryTest.key,key);calls++;received=request;return answer(request)}}
    @Before fun setup():Unit=runBlocking {
        calls=0;received=null
        root=File(app.cacheDir,"ai-repository-${newId()}").apply {check(mkdir())}
        ctx=object:ContextWrapper(app){override fun getNoBackupFilesDir()=File(root,"private").apply {mkdirs()}}
        db=Room.inMemoryDatabaseBuilder(app,StudyDatabase::class.java).build();repo=StudyRepository(db);content=ContentRepository(db,repo)
        vault=AiKeyVault(ctx);store=AiJobStore(ctx);ai=newRepository()
        withContext(Dispatchers.IO){repo.save(Subject("s","Biology"));content.save(source);content.save(Note("hidden","s",title="Private",markdown="DO_NOT_SEND_THIS"))}
        ai.initialize()
    }
    @After fun close():Unit=runBlocking {ai.stopForTests();vault.forget();db.close();check(root.canonicalFile.parentFile==app.cacheDir.canonicalFile);root.deleteRecursively()}
    private fun newRepository()=AiRepository(db,repo,content,vault,store,transport,ctx)
    private suspend fun main(block:()->Unit)=withContext(Dispatchers.Main){block()}
    private suspend fun waitFor(condition:()->Boolean){withTimeout(20000){while(!condition())delay(20)}}
    private suspend fun snapshot()=withContext(Dispatchers.IO){repo.snapshot()}
    private suspend fun enabled(){main {ai.configure(true,true,true,"openai/gpt-oss-20b",key)};waitFor {ai.state.value.settings.enabled}}
    private suspend fun prepare(task:AiTask=AiTask.NOTE,profile:Boolean=false){
        main {ai.edit {it.copy(task=task,instruction="Explain clearly",subject="s",selected=listOf(ContentRef(ContentKind.NOTE,"source")),targetNote=if(task==AiTask.REVISE_NOTE)"source" else null,includeProfile=profile)};ai.prepare(profile=AiStudyProfile(course="Biology honours"))}
        waitFor {!ai.state.value.working};assertEquals(ai.state.value.error,AiPhase.REVIEW,ai.state.value.record!!.phase)
    }
    private suspend fun send(){main {ai.send()};waitFor {!ai.state.value.working};assertEquals(ai.state.value.error,AiPhase.RESULT,ai.state.value.record!!.phase)}
    private suspend fun save(){main {ai.save()};waitFor {!ai.state.value.working};assertEquals(ai.state.value.error,AiPhase.SAVED,ai.state.value.record!!.phase)}
    private fun response(value:AiOutput)=buildJsonObject {put("choices",buildJsonArray {add(buildJsonObject {put("finish_reason","stop");put("message",buildJsonObject {put("content",AiAuthoring.json.encodeToString(value))})})})}.toString()

    @Test fun disabledAndPreviewNeverSendAndOnlySelectedProfileTextLeavesOnExplicitSend():Unit=runBlocking {
        main {ai.edit {it.copy(subject="s",instruction="Explain")};ai.prepare()};waitFor {!ai.state.value.working};assertNotNull(ai.state.value.error);assertEquals(0,calls)
        enabled();prepare(profile=true);assertEquals(0,calls)
        val preview=AiAuthoring.outgoing(ai.state.value.record!!.request!!);assertTrue(preview.contains(source.markdown));assertTrue(preview.contains("Biology honours"));assertFalse(preview.contains("DO_NOT_SEND_THIS"));assertFalse(preview.contains(key))
        send();assertEquals(1,calls);assertEquals(preview,AiAuthoring.outgoing(received!!));assertEquals(2,snapshot().notes.size)
        save();assertEquals(3,snapshot().notes.size);assertEquals(1,snapshot().workspace.aiSaves.size)
        main {ai.save()};delay(100);assertEquals(3,snapshot().notes.size)
        ai.stopForTests();ai=newRepository();ai.initialize();assertEquals(AiPhase.SAVED,ai.state.value.record!!.phase);assertEquals(1,calls)
        assertFalse(Portability.encode(snapshot()).contains(key));assertFalse(File(ctx.noBackupFilesDir,"ai-workspace-v1.json").readText(Charsets.UTF_8).contains(key))
    }
    @Test fun profileIsExcludedByDefaultAndModelChangeRequiresAnotherReview():Unit=runBlocking {
        enabled();prepare();assertEquals("",ai.state.value.record!!.request!!.profileText)
        main {ai.configure(true,true,true,"openai/gpt-oss-120b")};waitFor {ai.state.value.settings.model.endsWith("120b")}
        main {ai.send()};waitFor {!ai.state.value.working};assertEquals(0,calls);assertEquals(AiPhase.INTERRUPTED,ai.state.value.record!!.phase)
    }
    @Test fun concurrentNoteEditRequiresExplicitCopyAndKeepsLatestCanonicalText():Unit=runBlocking {
        enabled();prepare(AiTask.REVISE_NOTE);send()
        withContext(Dispatchers.IO){content.save(source.copy(markdown="A later external edit",updatedAt=200))}
        main {ai.save()};waitFor {!ai.state.value.working};assertNotNull(ai.state.value.error);assertEquals(AiPhase.RESULT,ai.state.value.record!!.phase)
        assertEquals("A later external edit",snapshot().notes.single {it.id=="source"}.markdown)
        main {ai.save(copy=true)};waitFor {!ai.state.value.working};assertEquals(AiPhase.SAVED,ai.state.value.record!!.phase)
        assertEquals("A later external edit",snapshot().notes.single {it.id=="source"}.markdown);assertEquals(3,snapshot().notes.size)
    }
    @Test fun lateWorkspaceFailureRollsBackGeneratedContentAndReceiptBeforeExplicitRetry():Unit=runBlocking {
        enabled();prepare();send()
        withContext(Dispatchers.IO){WorkspaceRepository(db,repo).update {it.copy(knowledge=KnowledgeState(favourites=setOf(ContentRef(ContentKind.NOTE,"source"))))}}
        val before=snapshot()
        withContext(Dispatchers.IO){db.openHelper.writableDatabase.execSQL("CREATE TRIGGER reject_ai_receipt BEFORE UPDATE ON workspace_state BEGIN SELECT RAISE(ABORT,'injected AI receipt failure'); END")}
        main {ai.save()};waitFor {!ai.state.value.working};assertNotNull(ai.state.value.error);assertEquals(before,snapshot())
        withContext(Dispatchers.IO){db.openHelper.writableDatabase.execSQL("DROP TRIGGER reject_ai_receipt")};save();assertEquals(1,snapshot().workspace.aiSaves.size);assertEquals(1,calls)
    }
    @Test fun stoppingIgnoresLateNonCancellableProviderResultAndNeverRetriesOnReopen():Unit=runBlocking {
        val entered=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>()
        answer={withContext(NonCancellable){entered.complete(Unit);release.await();response(AiOutput(1,"Late",text="Must not be accepted"))}}
        enabled();prepare();main {ai.send()};withTimeout(10000){entered.await()};main {ai.stop()};release.complete(Unit)
        waitFor {!ai.state.value.working};delay(300);assertEquals(AiPhase.INTERRUPTED,ai.state.value.record!!.phase);assertNull(ai.state.value.preview);assertEquals(2,snapshot().notes.size)
        main {ai.flush()};waitFor {store.read()?.phase==AiPhase.INTERRUPTED};ai.stopForTests();ai=newRepository();ai.initialize();assertEquals(AiPhase.INTERRUPTED,ai.state.value.record!!.phase);assertEquals(1,calls)
    }
    @Test fun interruptedAcknowledgedSaveReopensWithoutOverwritingLaterLibraryEdits():Unit=runBlocking {
        enabled();prepare();send();save();val saved=ai.state.value.record!!;val ref=saved.saved.single()
        withContext(Dispatchers.IO){content.save(snapshot().notes.single {it.id==ref.id}.copy(markdown="Later canonical edit"));store.write(saved.copy(phase=AiPhase.SAVING))}
        ai.stopForTests();ai=newRepository();ai.initialize();assertEquals(AiPhase.SAVED,ai.state.value.record!!.phase);assertEquals("Later canonical edit",snapshot().notes.single {it.id==ref.id}.markdown);assertEquals(1,calls)
    }
    @Test fun evaluationIsAdvisoryAndCredentialEchoNeverEntersPrivateResult():Unit=runBlocking {
        withContext(Dispatchers.IO){
            val q=Question("descriptive","Explain energy",QuestionType.DESCRIPTIVE,descriptive=DescriptiveSpec("ATP transfers energy"))
            val quiz=Quiz(id="assessment-quiz",subjectId="s",title="Recall",questions=listOf(q));repo.save(quiz)
            val attempt=repo.start(quiz,quiz.config,1000)
            repo.changeAttempt(attempt.id,false,1200){QuizEngine.finish(QuizEngine.answer(it,Answer(text="ATP carries energy"),1100),1200)}
            WorkspaceRepository(db,repo).update {it.copy(assessments=listOf(AssessmentRevision(attemptId=attempt.id,questionId=q.id,sequence=1,scorePermille=700,at=1300)))}
        }
        enabled();prepare(AiTask.EVALUATE);val before=snapshot();assertEquals(1,before.attempts.size);assertEquals(1,before.workspace.assessments.size)
        answer={response(AiOutput(1,"Feedback",feedback="Mention energy transfer.",suggestedPercent=70))};send();save()
        val after=snapshot();assertEquals(before.attempts,after.attempts);assertEquals(before.workspace.assessments,after.workspace.assessments);assertTrue(after.notes.single {it.id==ai.state.value.record!!.saved.single().id}.markdown.contains("advisory"))
        main {ai.newWorkspace()};waitFor {ai.state.value.record!!.phase==AiPhase.DRAFT};prepare()
        answer={response(AiOutput(1,"Unsafe",text=key))};main {ai.send()};waitFor {!ai.state.value.working};assertEquals(AiPhase.INTERRUPTED,ai.state.value.record!!.phase);assertNull(ai.state.value.preview);assertFalse(ai.state.value.toString().contains(key));assertEquals(after,snapshot())
    }

    @Test fun preparedImagesRemainReachableAfterSourcePurgeAndRepositoryReopen():Unit=runBlocking {
        val images=ImageStorage(ctx)
        val svg="""<svg xmlns="http://www.w3.org/2000/svg" width="10" height="10"><rect width="10" height="10" fill="green"/></svg>"""
        val asset=withContext(Dispatchers.IO){images.importLeased(svg.byteInputStream(),"Source.svg","ai-source-fixture")}
        try {
            withContext(Dispatchers.IO){content.save(source.copy(markdown="![Source image](media:${asset.id})",updatedAt=200),200);images.releaseLease("ai-source-fixture")}
            enabled();prepare();assertEquals(0,calls);ai.stopForTests()
            withContext(Dispatchers.IO){
                repo.deleteSubject("s")
                RecoveryRepository(db,repo).purge(repo.snapshot().workspace.trash.single().id,newId(),System.currentTimeMillis())
                val reopened=AiJobStore(ctx,images);assertEquals(AiPhase.REVIEW,reopened.read()!!.phase)
                assertEquals(0,StorageMaintenance(db,repo,images,reopened).clean().media.removed)
                assertNotNull(images.readVerified(asset.id));assertTrue(repo.snapshot().subjects.isEmpty())
                reopened.discard();assertEquals(1,StorageMaintenance(db,repo,images,reopened).clean().media.removed)
            }
        }finally {withContext(Dispatchers.IO){images.releaseLease("ai-source-fixture");store.discard()}}
    }

    @Test fun readyPreviewResultAndSaveReopenImmediatelyWithoutAutomaticRequests():Unit=runBlocking {
        enabled();prepare();val reviewed=ai.state.value.record!!.request
        ai.stopForTests();ai=newRepository();ai.initialize()
        assertEquals(AiPhase.REVIEW,ai.state.value.record!!.phase);assertEquals(reviewed,ai.state.value.record!!.request);assertEquals(0,calls)
        send();val output=ai.state.value.record!!.outputText
        ai.stopForTests();ai=newRepository();ai.initialize()
        assertEquals(AiPhase.RESULT,ai.state.value.record!!.phase);assertEquals(output,ai.state.value.record!!.outputText);assertNotNull(ai.state.value.preview);assertEquals(1,calls)
        save();val saved=ai.state.value.record!!.saved
        ai.stopForTests();ai=newRepository();ai.initialize()
        assertEquals(AiPhase.SAVED,ai.state.value.record!!.phase);assertEquals(saved,ai.state.value.record!!.saved);assertEquals(1,calls);assertEquals(1,snapshot().workspace.aiSaves.size)
    }
}
