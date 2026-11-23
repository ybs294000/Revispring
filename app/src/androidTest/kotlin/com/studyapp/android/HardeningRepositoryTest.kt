package com.studyapp.android

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.data.*
import com.studyapp.engine.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class HardeningRepositoryTest {
    private lateinit var db: StudyDatabase
    private lateinit var repo: StudyRepository
    private lateinit var content: ContentRepository
    private val subject = Subject("subject", "Biology")
    private val question = Question("q", "Where?", options = listOf(Option("a", "A"), Option("b", "B")), correctIds = setOf("a"))
    private val quiz = Quiz("quiz", subject.id, title = "Cells", questions = listOf(question))
    @Before fun setup() { db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), StudyDatabase::class.java).build(); repo = StudyRepository(db); content = ContentRepository(db, repo); runBlocking { repo.save(subject); repo.save(quiz, 1000) } }
    @After fun close() { db.close() }
    private suspend fun rejects(block: suspend () -> Unit) { try { block(); fail("Expected validation failure") } catch (_: IllegalArgumentException) {} }
    @Test fun quizCannotReuseLearningItemOrCollectionIdAndLeavesNoPartialWrite() = runBlocking {
        content.save(Deck("deck", subject.id, title = "Cards", cards = listOf(Flashcard("card", "F", "B"))), 1000)
        val before = repo.snapshot()
        rejects { repo.save(quiz.copy(questions = listOf(question.copy(id = "card"))), 2000) }
        rejects { repo.save(quiz.copy(id = "deck"), 2000) }
        assertEquals(before, repo.snapshot())
    }
    @Test fun emptyNoteIdsAreReservedInBothWriteDirections() = runBlocking {
        content.save(Note("draft", subject.id, title = "Draft"), 1000)
        val before = repo.snapshot()
        rejects { repo.save(quiz.copy(questions = listOf(question.copy(id = "draft"))), 2000) }
        rejects { content.save(Note("q", subject.id, title = "Another draft"), 2000) }
        assertEquals(before, repo.snapshot())
    }
    @Test fun editingResetsOnlyAffectedSchedulesWhileReorderAndRenamePreserveThem() = runBlocking {
        repo.scheduleQuiz(quiz.id, 1000); repo.rate("q", Rating.GOOD, 2000)
        val old = repo.snapshot().reviews.single()
        repo.save(quiz.copy(title = "Renamed", questions = listOf(question.copy(options = question.options.reversed()))), 3000)
        assertEquals(old, repo.snapshot().reviews.single())
        repo.save(quiz.copy(questions = listOf(question.copy(correctIds = setOf("b")))), 4000)
        assertEquals(ReviewState("q", "quiz", 4000), repo.snapshot().reviews.single())
    }
    @Test fun oldQuizAttemptCannotRateChangedContent() = runBlocking {
        val attempt = repo.start(quiz, quiz.config, 1000)
        repo.changeAttempt(attempt.id, false, 1100) { QuizEngine.select(it, "a", 1100) }
        repo.save(quiz.copy(questions = listOf(question.copy(correctIds = setOf("b")))), 2000)
        repo.changeAttempt(attempt.id, true, 3000) { QuizEngine.finish(it, 3000) }
        val pack = repo.snapshot()
        assertTrue(pack.reviews.isEmpty()); assertTrue(pack.reviewLogs.isEmpty())
        assertEquals(1000L, pack.attempts.single().resultSnapshot!!.earned)
    }
    @Test fun delayedTimeoutDoesNotOverwriteNewerRevisionProgress() = runBlocking {
        val timed = quiz.copy(config = QuizConfig(totalSeconds = 1))
        repo.save(timed, 1000); val attempt = repo.start(timed, timed.config, 1000)
        repo.scheduleQuiz(quiz.id, 1000); repo.rate("q", Rating.GOOD, 5000)
        val before = repo.snapshot().reviews.single()
        repo.changeAttempt(attempt.id, true, 10000) { it }
        assertEquals(before, repo.snapshot().reviews.single()); assertEquals(1, repo.snapshot().reviewLogs.size)
    }
    @Test fun repeatedConcurrentReviewActionIsIdempotent() = runBlocking {
        repo.scheduleQuiz(quiz.id, 1000); val expected = repo.snapshot().reviews.single()
        coroutineScope { repeat(10) { launch(Dispatchers.IO) { repo.rate("q", Rating.GOOD, 2000, expected = expected, expectedQuestion = question, actionId = "same-action") } } }
        assertEquals(1, repo.snapshot().reviewLogs.size); assertEquals(1, repo.snapshot().reviews.single().repetitions)
    }
    @Test fun staleQuestionAndScheduleAreRejectedEvenIfResetDueTimeMatches() = runBlocking {
        repo.scheduleQuiz(quiz.id, 1000); val expected = repo.snapshot().reviews.single()
        repo.save(quiz.copy(questions = listOf(question.copy(prompt = "Changed"))), 1000)
        rejects { repo.rate("q", Rating.GOOD, 2000, expected = expected, expectedQuestion = question, actionId = "stale") }
        assertTrue(repo.snapshot().reviewLogs.isEmpty())
    }
    @Test fun archivedSubjectsAndDisabledQuizRevisionCannotBeRated() = runBlocking {
        repo.scheduleQuiz(quiz.id, 1000)
        rejects { repo.rate("q", Rating.GOOD, 2000, preferences = Preferences(quizRevision = false)) }
        repo.save(subject.copy(archived = true))
        rejects { repo.rate("q", Rating.GOOD, 2000) }
        assertTrue(repo.snapshot().reviewLogs.isEmpty())
    }
    @Test fun staleLearningContentCannotSavePracticeOrScheduledRating() = runBlocking {
        val deck = Deck("deck", subject.id, title = "Cards", cards = listOf(Flashcard("card", "F", "B")))
        content.save(deck, 1000); val expected = LearningCatalog.items(listOf(deck), emptyList(), emptyList()).single()
        content.save(deck.copy(cards = listOf(deck.cards.single().copy(back = "Changed"))), 1000)
        rejects { content.rate("card", Rating.GOOD, "", true, 1000, "scheduled", Preferences(), 2000, expectedItem = expected) }
        rejects { content.rate("card", Rating.GOOD, "", false, null, "practice", Preferences(), 2000, expectedItem = expected) }
        assertTrue(repo.snapshot().learningEvents.isEmpty())
    }
    @Test fun completedAttemptCannotBeMutatedThroughRepository() = runBlocking {
        val attempt = repo.start(quiz, quiz.config, 1000)
        repo.changeAttempt(attempt.id, false, 2000) { QuizEngine.finish(it, 2000) }
        val before = repo.snapshot()
        rejects { repo.changeAttempt(attempt.id, false, 3000) { it.copy(title = "Changed") } }
        assertEquals(before, repo.snapshot())
    }
    @Test fun concurrentTimerClaimsProduceOneDeliveryAndPersistCompletion() = runBlocking {
        val session = content.startSession(null, "Focus", 1, SessionKind.FOCUS, 1000)
        val claimed = coroutineScope { (1..10).map { async(Dispatchers.IO) { content.consumeTimerCompletion(session.id, 61000, Preferences(timerNotifications = true, quietStart = 0, quietEnd = 0), true, 61000, java.time.ZoneId.of("UTC")) } }.awaitAll() }
        assertEquals(1, claimed.count { it != null })
        val saved = repo.snapshot().sessions.single()
        assertEquals(61000L, saved.finishedAt); assertTrue(saved.completionHandled)
        val exported = Portability.decode(Portability.encode(repo.snapshot()))
        assertTrue(exported.sessions.single().completionHandled)
    }
    @Test fun staleTimerWorkerCannotFinishPausedResumedOrManuallyFinishedSession() = runBlocking {
        val session = content.startSession(null, "Focus", 1, SessionKind.FOCUS, 1000)
        content.changeSession(session.id, 21000) { SessionEngine.pause(it, 21000) }
        val p = Preferences(timerNotifications = true, quietStart = 0, quietEnd = 0)
        assertNull(content.consumeTimerCompletion(session.id, 61000, p, true, 70000))
        content.changeSession(session.id, 101000) { SessionEngine.resume(it, 101000) }
        assertNull(content.consumeTimerCompletion(session.id, 61000, p, true, 110000))
        content.changeSession(session.id, 111000) { SessionEngine.finish(it, 111000) }
        assertNull(content.consumeTimerCompletion(session.id, 141000, p, true, 150000))
        assertNull(repo.snapshot().sessions.single().timerCompletedAt)
    }
    @Test fun suppressedTimerIsConsumedWithoutFutureReplay() = runBlocking {
        val session = content.startSession(null, "Focus", 1, SessionKind.FOCUS, 1000)
        assertNull(content.consumeTimerCompletion(session.id, 61000, Preferences(), false, 61000))
        assertTrue(repo.snapshot().sessions.single().completionHandled)
        assertNull(content.consumeTimerCompletion(session.id, 61000, Preferences(timerNotifications = true, quietStart = 0, quietEnd = 0), true, 62000))
    }

    @Test fun restoringPendingFinishedTimersDoesNotReplayHistoricalAlertsAndIsIdempotent() = runBlocking {
        val done = SessionEngine.tick(StudySession(id = "restored", startedAt = 1000, targetMinutes = 1), 61000)
        val pack = StudyPack(sessions = listOf(done))
        repo.import(pack); repo.import(pack)
        val restored = repo.snapshot().sessions.single()
        assertTrue(restored.completionHandled); assertEquals(61000L, restored.timerCompletedAt)
        assertNull(TimerAlerts.deadline(restored))
    }

}
