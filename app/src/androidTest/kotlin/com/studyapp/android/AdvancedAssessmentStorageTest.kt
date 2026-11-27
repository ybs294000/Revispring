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

@RunWith(AndroidJUnit4::class) class AdvancedAssessmentStorageTest {
    private lateinit var db: StudyDatabase;private lateinit var repo: StudyRepository;private lateinit var workspace: WorkspaceRepository
    private val subject=Subject("subject","Science")
    private val q=Question("d","Explain transport",QuestionType.DESCRIPTIVE,descriptive=DescriptiveSpec("Membranes regulate transport."))
    @Before fun setup(): Unit = runBlocking {db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),StudyDatabase::class.java).build();repo=StudyRepository(db);workspace=WorkspaceRepository(db,repo);repo.save(subject)}
    @After fun cleanup(){db.close()}
    private suspend fun pending(): Attempt {
        val quiz=Quiz("quiz",subject.id,title="Written exam",questions=listOf(q),config=QuizConfig(totalSeconds=1))
        repo.save(quiz);val a=repo.start(quiz,quiz.config,1000)
        repo.changeAttempt(a.id,true,1500){QuizEngine.answer(it,Answer(text="My explanation"),1500)}
        return repo.changeAttempt(a.id,true,2000){it}
    }
    @Test fun timedPendingIsNotScheduledAsWrongAndAssessmentsAppendToImmutableHistory(): Unit = runBlocking {
        val original=pending();assertTrue(repo.snapshot().reviews.isEmpty());assertEquals(1,original.resultSnapshot!!.pending)
        workspace.assess(original,q.id,1000,0,"Checked rubric",Preferences(),3000)
        val pack=repo.snapshot();assertEquals(original,pack.attempts.single());assertTrue(AssessmentHistory.result(original,pack.workspace.assessments).passed)
        assertEquals(1,pack.reviews.size);assertTrue(pack.reviews.single().dueAt>3000)
        try {workspace.assess(original,q.id,0,0,"Stale",Preferences(),4000);fail()}catch(_:IllegalArgumentException){}
        assertEquals(pack,repo.snapshot());assertTrue(QuizEngine.retryQuiz(original,assessments=pack.workspace.assessments).questions.isEmpty())
    }
    @Test fun typedSnapshotsAndUnrelatedQuestionEditsArePreservedAndStaleEditsReject(): Unit = runBlocking {
        val number=Question("n","Calculate",QuestionType.NUMERICAL,numerical=NumericalSpec("0.3"))
        val fill=Question("f","Name",QuestionType.FILL_BLANKS,blanks=listOf(TextBlank("blank",accepted=listOf("cell"))))
        val quiz=Quiz("quiz",subject.id,title="Typed test",questions=listOf(number,fill));repo.save(quiz)
        val start=repo.start(quiz,quiz.config,1000)
        repo.changeAttempt(start.id,false,1100){QuizEngine.answer(it,Answer(text="0.3"),1100)}
        repo.changeAttempt(start.id,false,1200){QuizEngine.navigate(it,1,1200)}
        repo.changeAttempt(start.id,false,1300){QuizEngine.answer(it,Answer(blanks=mapOf("blank" to " CELL ")),1300)}
        val finished=repo.changeAttempt(start.id,false,1400){QuizEngine.finish(it,1400)};assertEquals(2,finished.resultSnapshot!!.correct)
        val changed=number.copy(numerical=NumericalSpec("0.5"));repo.saveQuestion(quiz.id,changed,number)
        repo.saveQuestion(quiz.id,fill.copy(prompt="Updated name"),fill)
        assertEquals(changed,repo.snapshot().quizzes.single().questions.first());assertEquals(finished,repo.snapshot().attempts.single())
        try {repo.saveQuestion(quiz.id,number.copy(prompt="Stale"),number);fail()}catch(_:IllegalArgumentException){}
        val pack=repo.snapshot();assertEquals(pack,Portability.decode(Portability.encode(pack)))
    }
    @Test fun historyRestoresAfterSourceDeletionWithoutRewritingTheOriginalPendingResult(): Unit = runBlocking {
        val original=pending();workspace.assess(original,q.id,500,0,"Partial",Preferences(revisionEnabled=false),3000)
        repo.deleteSubject(subject.id);val pack=repo.snapshot();Portability.validate(pack)
        val other=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),StudyDatabase::class.java).build()
        try {val restored=StudyRepository(other);restored.import(Portability.decode(Portability.encode(pack)));val result=restored.snapshot();assertEquals(pack,result);assertEquals(1,result.attempts.single().resultSnapshot!!.pending);assertEquals(500L,AssessmentHistory.result(original,result.workspace.assessments).earned)}finally{other.close()}
    }
}
