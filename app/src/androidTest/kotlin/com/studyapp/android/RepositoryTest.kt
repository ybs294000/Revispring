package com.studyapp.android

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.data.*
import com.studyapp.engine.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class RepositoryTest {
    private lateinit var db: StudyDatabase
    private lateinit var repo: StudyRepository
    private val s = Subject("subject-test", "Science")
    private val q = Quiz(id = "quiz-test", subjectId = s.id, title = "Science", questions = listOf(
        Question(id = "question-test", prompt = "Water freezes at 0°C at standard pressure.", type = QuestionType.TRUE_FALSE,
            options = listOf(Option("true", "True"), Option("false", "False")), correctIds = setOf("true"))))
    @Before fun setup() { db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), StudyDatabase::class.java).build(); repo = StudyRepository(db) }
    @After fun cleanup() { db.close() }
    private suspend fun seed() { repo.save(s); repo.save(q) }
    @Test fun historicalSnapshotsSurviveEditsAndDeletion() = runBlocking {
        seed()
        val a = repo.start(q, q.config, 1000)
        repo.changeAttempt(a.id, true, 2000) { QuizEngine.select(it, "true", 2000) }
        repo.changeAttempt(a.id, true, 3000) { QuizEngine.finish(it, 3000) }
        repo.save(q.copy(title = "Edited", questions = q.questions.map { it.copy(prompt = "Changed", correctIds = setOf("false")) }))
        repo.deleteSubject(s.id)
        val pack = repo.snapshot()
        assertTrue(pack.quizzes.isEmpty()); assertTrue(pack.reviews.isEmpty())
        val stored = pack.attempts.single()
        assertEquals("Science", stored.title); assertEquals(q.questions, stored.questions)
        assertTrue(Grading.result(stored).passed)
    }
    @Test fun completionIsIdempotentAndTransactional() = runBlocking {
        seed(); val a = repo.start(q, q.config, 1000)
        coroutineScope { repeat(5) { launch(Dispatchers.IO) { repo.changeAttempt(a.id, true, 2000) { QuizEngine.finish(it, 2000) } } } }
        val pack = repo.snapshot()
        assertEquals(1, pack.reviews.size); assertEquals(1, pack.reviewLogs.size)
        assertEquals(2000L, pack.attempts.single().finishedAt)
    }
    @Test fun invalidImportAndConflictsNeverPartiallyWrite() = runBlocking {
        seed()
        val bad = StudyPack(subjects = listOf(Subject("new", "New"), s.copy(name = "Conflicting")))
        try { repo.import(bad); fail("Expected conflict") } catch (_: IllegalArgumentException) {}
        assertEquals(listOf(s), repo.snapshot().subjects)
        val orphan = StudyPack(subjects = listOf(Subject("new", "New")), quizzes = listOf(q.copy(id = "orphan", subjectId = "missing")))
        try { repo.import(orphan); fail("Expected orphan rejection") } catch (_: IllegalArgumentException) {}
        assertEquals(listOf(s), repo.snapshot().subjects)
    }
    @Test fun fullBackupRestoresAndRepeatedImportIsIdempotent() = runBlocking {
        seed(); val a = repo.start(q, q.config, 1000)
        repo.changeAttempt(a.id, true, 2000) { QuizEngine.finish(it, 2000) }
        val backup = Portability.decode(Portability.encode(repo.snapshot()))
        db.clearAllTables()
        repo.import(backup); repo.import(backup)
        assertEquals(backup, repo.snapshot())
    }
    @Test fun chapterDeletionKeepsQuizAndQuestionDeletionRemovesSchedule() = runBlocking {
        repo.save(s); val c = Chapter("chapter-test", s.id, "Basics"); repo.save(c)
        repo.save(q.copy(chapterId = c.id)); repo.scheduleQuiz(q.id, 1000)
        repo.deleteChapter(c.id)
        assertNull(repo.snapshot().quizzes.single().chapterId)
        repo.save(q.copy(questions = emptyList()))
        assertTrue(repo.snapshot().reviews.isEmpty())
    }
    @Test fun disabledRevisionDoesNotCreateSchedules() = runBlocking {
        seed(); val a = repo.start(q, q.config, 1000)
        repo.changeAttempt(a.id, false, 2000) { QuizEngine.finish(it, 2000) }
        assertTrue(repo.snapshot().reviews.isEmpty()); assertTrue(repo.snapshot().reviewLogs.isEmpty())
    }
    @Test fun ratingPersistsNextDueAndReviewLog() = runBlocking {
        seed(); repo.scheduleQuiz(q.id, 1000)
        repo.rate(q.questions.single().id, Rating.GOOD, 2000)
        val pack = repo.snapshot()
        assertEquals(2000 + RevisionScheduler.DAY, pack.reviews.single().dueAt)
        assertEquals(Rating.GOOD, pack.reviewLogs.single().rating)
        try { repo.rate(q.questions.single().id, Rating.AGAIN, 3000); fail("Review not due") } catch (_: IllegalArgumentException) {}
    }
    @Test fun retryUsesSnapshotEvenAfterSourceQuizIsDeleted() = runBlocking {
        seed(); val first = repo.start(q, q.config, 1000)
        repo.changeAttempt(first.id, true, 2000) { QuizEngine.finish(it, 2000) }
        repo.deleteQuiz(q.id)
        val retry = repo.retry(first.id, 3000)
        assertEquals(q.questions, retry.questions)
        assertEquals(q.id, retry.quizId)
        assertNull(retry.finishedAt)
        assertTrue(retry.answers.isEmpty())
        assertEquals(2, repo.snapshot().attempts.size)
    }
    @Test fun manualReviewQuotaIsEnforcedInsideTransaction() = runBlocking {
        seed(); repo.scheduleQuiz(q.id, 1000)
        repo.rate(q.questions.single().id, Rating.AGAIN, 2000, dailyLimit = 1)
        try { repo.rate(q.questions.single().id, Rating.GOOD, 700000, dailyLimit = 1); fail("Quota should reject the second review") } catch (_: IllegalArgumentException) {}
        assertEquals(1, repo.snapshot().reviewLogs.size)
    }
    @Test fun fileDatabaseReopenPreservesAnswersAndDeadlines() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "persistence-${newId()}.db"
        val disk = Room.databaseBuilder(context, StudyDatabase::class.java, name).build()
        val diskRepo = StudyRepository(disk)
        diskRepo.save(s); diskRepo.save(q)
        val a = diskRepo.start(q, q.config.copy(totalSeconds = 60), 1000)
        diskRepo.changeAttempt(a.id, false, 2000) { QuizEngine.select(it, "true", 2000) }
        disk.close()
        val reopened = Room.databaseBuilder(context, StudyDatabase::class.java, name).build()
        try {
            val stored = StudyRepository(reopened).snapshot().attempts.single()
            assertEquals(setOf("true"), stored.answers[q.questions.single().id]!!.selected)
            assertEquals(61000L, QuizEngine.totalDeadline(stored))
        } finally { reopened.close(); context.deleteDatabase(name) }
    }
}
