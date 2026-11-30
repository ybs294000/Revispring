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

@RunWith(AndroidJUnit4::class) class QuestionDraftSessionTest {
    private val app=ApplicationProvider.getApplicationContext<Context>()
    private lateinit var root:File;private lateinit var ctx:Context;private lateinit var db:StudyDatabase
    private lateinit var repo:StudyRepository;private lateinit var content:ContentRepository;private lateinit var images:ImageStorage
    private lateinit var store:DraftStore;private lateinit var controller:AuthoringDraftController
    private val question=Question("q","Energy?",options=listOf(Option("a","ATP"),Option("b","DNA")),correctIds=setOf("a"))
    private val quiz=Quiz("quiz","s",title="Cells",questions=listOf(question),config=QuizConfig(marking=Marking(2500,-500,250)))
    @Before fun setup():Unit=runBlocking {
        root=File(app.cacheDir,"question-draft-${newId()}").apply {check(mkdir())}
        ctx=object:ContextWrapper(app){override fun getFilesDir()=File(root,"files").apply {mkdirs()};override fun getNoBackupFilesDir()=File(root,"private").apply {mkdirs()};override fun getCacheDir()=File(root,"cache").apply {mkdirs()}}
        db=Room.inMemoryDatabaseBuilder(app,StudyDatabase::class.java).build();repo=StudyRepository(db);content=ContentRepository(db,repo);images=ImageStorage(ctx);store=DraftStore(ctx);controller=AuthoringDraftController(db,repo,content,store,images,ctx)
        withContext(Dispatchers.IO){repo.save(Subject("s","Biology"));repo.save(quiz,100);repo.save(quiz.copy(id="dest",title="Rescue quiz",questions=emptyList()),100)}
    }
    @After fun close():Unit=runBlocking {controller.resetForTests();db.close();check(root.canonicalFile.parentFile==app.cacheDir.canonicalFile);root.deleteRecursively()}
    private suspend fun open(wanted:String?=null)=((controller.openQuestion("quiz","q",false,wanted)) as DraftOpen.Ready).session
    private suspend fun waitFor(condition:()->Boolean){withTimeout(30000){while(!condition())delay(20)}}
    private suspend fun main(block:()->Unit)=withContext(Dispatchers.Main){block()}
    private suspend fun snapshot()=withContext(Dispatchers.IO){repo.snapshot()}
    @Test fun rawMarkingReopensWithUndoAndCannotChangeCanonicalDataUntilValid():Unit=runBlocking {
        val session=open();assertEquals("2.5",session.questionForm().correctText)
        main {session.editQuestion("correct"){it.copy(overrideEnabled=true,correctText="-",wrongText="-0.")};session.keep()};waitFor {session.state.value.completed}
        val resumed=open(session.state.value.record.id);assertEquals("-",resumed.questionForm().correctText);assertEquals("-0.",resumed.questionForm().wrongText)
        main {resumed.save()};waitFor {!resumed.state.value.working && resumed.state.value.error!=null};assertEquals(question,snapshot().quizzes.single {it.id=="quiz"}.questions.single())
        main {resumed.undo()};assertFalse(resumed.questionForm().overrideEnabled);main {resumed.redo();resumed.editQuestion("correct"){it.copy(correctText="3.125",wrongText="-0.5")};resumed.save()};waitFor {resumed.state.value.completed}
        assertEquals(Marking(3125,-500,250),snapshot().quizzes.single {it.id=="quiz"}.questions.single().marking);assertEquals(1,snapshot().workspace.editorSaves.size);assertNull(store.read(session.state.value.record.id))
    }
    @Test fun lateQuestionReceiptFailureRollsBackContentAndProgressAndRetryIsIdempotent():Unit=runBlocking {
        withContext(Dispatchers.IO){WorkspaceRepository(db,repo).update {it.copy(knowledge=KnowledgeState(favourites=setOf(ContentRef(ContentKind.QUIZ,"quiz"))))}}
        val session=open();main {session.editQuestion("explanation"){it.copy(question=it.question.copy(explanation="Private explanation"))}};val record=session.state.value.record;val before=snapshot()
        withContext(Dispatchers.IO){
            db.openHelper.writableDatabase.execSQL("CREATE TRIGGER reject_question_receipt BEFORE UPDATE ON workspace_state BEGIN SELECT RAISE(ABORT,'injected question receipt failure'); END")
            try{content.saveDraftQuestion(record,"operation",now=200);fail()}catch(_:android.database.sqlite.SQLiteException){}
            assertEquals(before,repo.snapshot());db.openHelper.writableDatabase.execSQL("DROP TRIGGER reject_question_receipt")
            val receipt=content.saveDraftQuestion(record,"operation",now=200)
            repo.save(repo.snapshot().quizzes.single {it.id=="quiz"}.copy(questions=listOf(question.copy(explanation="Later canonical edit"))),300)
            assertEquals(receipt,content.saveDraftQuestion(record,"operation",now=400));assertEquals("Later canonical edit",repo.snapshot().quizzes.single {it.id=="quiz"}.questions.single().explanation)
        }
    }
    @Test fun staleQuestionCopyRemapsAnswersKeepsTheSourceAndReplayNeverResurrects():Unit=runBlocking {
        val session=open();main {session.editQuestion("explanation"){it.copy(question=it.question.copy(explanation="Private explanation"))}}
        withContext(Dispatchers.IO){repo.save(quiz.copy(questions=listOf(question.copy(explanation="External edit"))),200)}
        main {session.save()};waitFor {!session.state.value.working && session.state.value.error!=null};val record=session.state.value.record
        main {session.saveCopy(ContentRef(ContentKind.QUIZ,"dest"))};waitFor {session.state.value.completed}
        val pack=snapshot();val copied=pack.quizzes.single {it.id=="dest"}.questions.single();val receipt=pack.workspace.editorSaves.single()
        assertNotEquals(question.id,copied.id);assertTrue(copied.options.none {it.id in question.options.map {it.id}});assertEquals("ATP",copied.options.single {it.id in copied.correctIds}.text);assertEquals("External edit",pack.quizzes.single {it.id=="quiz"}.questions.single().explanation)
        withContext(Dispatchers.IO){repo.save(pack.quizzes.single {it.id=="dest"}.copy(questions=emptyList()),300);assertEquals(receipt,content.saveDraftQuestion(record,receipt.id,ContentRef(ContentKind.QUIZ,"dest"),400))}
        assertTrue(snapshot().quizzes.single {it.id=="dest"}.questions.isEmpty())
    }
    @Test fun rawDescriptiveTargetsPreserveFinishedAttemptsAndAssessmentHistory():Unit=runBlocking {
        val q=Question("q","Explain ATP",QuestionType.DESCRIPTIVE,descriptive=DescriptiveSpec("Energy transfer",listOf("Explain\nthe mechanism")))
        withContext(Dispatchers.IO){repo.save(quiz.copy(questions=listOf(q)),100);val attempt=repo.start(quiz.copy(questions=listOf(q)),quiz.config,1000);repo.changeAttempt(attempt.id,false,1200){QuizEngine.finish(QuizEngine.answer(it,Answer(text="ATP transfers energy"),1100),1200)};WorkspaceRepository(db,repo).update {it.copy(assessments=listOf(AssessmentRevision(attemptId=attempt.id,questionId="q",sequence=1,scorePermille=700,at=1300)))}}
        val before=snapshot();val session=open();main {session.editQuestion("minimum"){it.copy(minimumText="-",wordTargetsEdited=true)};session.keep()};waitFor {session.state.value.completed}
        val resumed=open(session.state.value.record.id);assertEquals("-",resumed.questionForm().minimumText)
        main {resumed.editQuestion("minimum"){it.copy(minimumText="10")};resumed.editQuestion("model"){it.copy(question=it.question.copy(descriptive=it.question.descriptive!!.copy(modelAnswer="A fuller model answer")))};resumed.save()};waitFor {resumed.state.value.completed}
        val after=snapshot();assertEquals(before.attempts,after.attempts);assertEquals(before.workspace.assessments,after.workspace.assessments);val saved=after.quizzes.single {it.id=="quiz"}.questions.single();assertEquals(listOf("Explain\nthe mechanism"),saved.descriptive!!.rubric);assertEquals(10,saved.descriptive!!.minimumWords)
    }
    @Test fun deletingTheParentStillAllowsExplicitDraftRescueIntoAnAvailableQuiz():Unit=runBlocking {
        val session=open();main {session.editQuestion("prompt"){it.copy(question=it.question.copy(prompt="Rescued question"))};session.keep()};waitFor {session.state.value.completed}
        withContext(Dispatchers.IO){repo.deleteQuiz("quiz")};val resumed=open(session.state.value.record.id)
        main {resumed.save()};waitFor {!resumed.state.value.working && resumed.state.value.error!=null};main {resumed.saveCopy(ContentRef(ContentKind.QUIZ,"dest"))};waitFor {resumed.state.value.completed}
        assertEquals("Rescued question",snapshot().quizzes.single().questions.single().prompt);assertTrue(snapshot().workspace.trash.any {ContentRef(ContentKind.QUIZ,"quiz") in it.removed})
    }
    @Test fun questionUndoPinsImagesAfterTheSavedSourceLosesItsReference():Unit=runBlocking {
        val svg="<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"10\" height=\"10\"><rect width=\"10\" height=\"10\" fill=\"blue\"/></svg>"
        val image=withContext(Dispatchers.IO){images.importLeased(svg.byteInputStream(),"Figure.svg","seed")}
        withContext(Dispatchers.IO){repo.save(quiz.copy(questions=listOf(question.copy(explanation="![Figure](media:${image.id})"))),100);images.releaseLease("seed")}
        val session=open();main {session.editQuestion("explanation"){it.copy(question=it.question.copy(explanation="Removed visible diagram"))}}
        waitFor {session.state.value.persistedRevision==session.state.value.record.text.revision}
        withContext(Dispatchers.IO){repo.save(quiz,200);assertEquals(0,StorageMaintenance(db,repo,images,com.studyapp.android.features.ai.AiJobStore(ctx)).clean().media.removed);assertNotNull(images.readVerified(image.id))}
        main {session.discard()};waitFor {session.state.value.completed}
        withContext(Dispatchers.IO){assertEquals(1,StorageMaintenance(db,repo,images,com.studyapp.android.features.ai.AiJobStore(ctx)).clean().media.removed)}
    }
    @Test fun quizMetadataWritesRetainLatestQuestionsAndRejectStaleSettings():Unit=runBlocking {
        withContext(Dispatchers.IO){
            val sibling=question.copy(id="sibling",prompt="A later added question")
            repo.save(quiz.copy(questions=listOf(question.copy(explanation="Latest explanation"),sibling)),200)
            repo.saveQuizMetadata(quiz.copy(title="Renamed"),quiz)
            val current=repo.snapshot().quizzes.single {it.id==quiz.id};assertEquals("Renamed",current.title);assertEquals(2,current.questions.size);assertEquals("Latest explanation",current.questions.first().explanation)
            try{repo.saveQuizMetadata(quiz.copy(config=quiz.config.copy(passPercent=90)),quiz);fail()}catch(_:IllegalArgumentException){}
            assertEquals(current,repo.snapshot().quizzes.single {it.id==quiz.id})
        }
    }
}
