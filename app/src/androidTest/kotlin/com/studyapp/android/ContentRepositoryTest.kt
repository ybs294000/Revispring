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
import java.time.ZoneId

@RunWith(AndroidJUnit4::class) class ContentRepositoryTest {
    private lateinit var db: StudyDatabase
    private lateinit var legacy: StudyRepository
    private lateinit var content: ContentRepository
    private val s = Subject("subject", "Biology")
    private val card = Flashcard("card", "Front", "Back")
    private val deck = Deck("deck", s.id, title = "Deck", cards = listOf(card))
    @Before fun setup() { db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), StudyDatabase::class.java).build(); legacy = StudyRepository(db); content = ContentRepository(db, legacy) }
    @After fun cleanup() { db.close() }
    private suspend fun seed() { legacy.save(s); content.save(deck, 1000) }
    @Test fun scheduledReviewIsAtomicAndDuplicateActionIsIdempotent() = runBlocking {
        seed()
        val event = content.rate("card", Rating.GOOD, "answer", true, 1000, "action", Preferences(), 2000)
        val repeated = content.rate("card", Rating.AGAIN, "other", true, 1000, "action", Preferences(), 3000)
        assertEquals(event, repeated)
        val p = legacy.snapshot(); assertEquals(1, p.learningEvents.size); assertEquals(2000 + RevisionScheduler.DAY, p.learningStates.single().dueAt)
    }
    @Test fun snapshotsSurviveEditsAndDeletion() = runBlocking {
        seed(); content.rate("card", Rating.GOOD, "response", true, 1000, "action", Preferences(), 2000)
        content.save(deck.copy(cards = listOf(card.copy(back = "Changed"))), 3000)
        assertEquals(3000L, legacy.snapshot().learningStates.single().dueAt)
        content.delete(LearningKind.FLASHCARD, deck.id)
        val p = legacy.snapshot(); assertTrue(p.decks.isEmpty()); assertTrue(p.learningStates.isEmpty())
        assertEquals("Back", p.learningEvents.single().snapshot.answer)
    }
    @Test fun practiceWorksWithSchedulingDisabledAndDoesNotChangeDueDate() = runBlocking {
        seed(); content.rate("card", Rating.EASY, "", false, null, "practice", Preferences(revisionEnabled = false), 2000)
        val p = legacy.snapshot(); assertEquals(1000L, p.learningStates.single().dueAt); assertFalse(p.learningEvents.single().scheduled)
        try { content.rate("card", Rating.GOOD, "", true, 1000, "bad", Preferences(flashcardRevision = false), 3000); fail("Disabled scheduling") } catch (_: IllegalArgumentException) {}
        assertEquals(1, legacy.snapshot().learningEvents.size)
    }
    @Test fun dailyQuotaIsSharedAcrossQuizAndLearningReviews() = runBlocking {
        seed()
        val q = Quiz(id = "quiz", subjectId = s.id, title = "Quiz", questions = listOf(Question(id = "q", prompt = "Q", options = listOf(Option("a","A"),Option("b","B")), correctIds = setOf("a"))))
        legacy.save(q); legacy.scheduleQuiz(q.id, 1000)
        content.rate("card", Rating.GOOD, "", true, 1000, "action", Preferences(dailyReviewLimit = 1), 2000, ZoneId.of("UTC"))
        try { legacy.rate("q", Rating.GOOD, 3000, 1, ZoneId.of("UTC")); fail("Shared quota") } catch (_: IllegalArgumentException) {}
        assertTrue(legacy.snapshot().reviewLogs.isEmpty())
    }
    @Test fun invalidEditsLeaveContentAndSchedulesUntouched() = runBlocking {
        seed(); val before = legacy.snapshot()
        try { content.save(deck.copy(cards = listOf(card, card)), 2000); fail("Duplicate cards") } catch (_: IllegalArgumentException) {}
        assertEquals(before, legacy.snapshot())
    }
    @Test fun subjectDeletionRemovesNewContentButPreservesSnapshotsAndPlans() = runBlocking {
        seed(); content.save(Note("note", s.id, title = "Note", markdown = "Body"), 1000)
        content.save(QaBank("bank", s.id, title = "QA", questions = listOf(RecallQuestion("recall","Prompt","Model"))), 1000)
        content.rate("card", Rating.GOOD, "", false, null, "practice", Preferences(), 2000)
        val timer = content.startSession(s.id, "Read", 0, SessionKind.FOCUS, 1000)
        content.changeSession(timer.id, 3000) { SessionEngine.finish(it, 3000) }
        content.save(DailyPlan("2026-11-23", listOf(PlanTask(title = "Continue", subjectId = s.id, subjectName = s.name))))
        legacy.deleteSubject(s.id)
        val p = legacy.snapshot(); assertTrue(p.decks.isEmpty() && p.notes.isEmpty() && p.qaBanks.isEmpty() && p.learningStates.isEmpty())
        assertEquals(1, p.learningEvents.size); assertEquals(s.name, p.sessions.single().subjectName); assertEquals(1, p.plans.size)
        Portability.validate(p)
    }
    @Test fun deletingChapterDetachesAllNewContent() = runBlocking {
        legacy.save(s); legacy.save(Chapter("chapter", s.id, "Chapter"))
        content.save(deck.copy(chapterId = "chapter"), 1000)
        content.save(Note("note", s.id, "chapter", "Note", "Body"), 1000)
        content.save(QaBank("bank", s.id, "chapter", "Bank"), 1000)
        legacy.deleteChapter("chapter")
        val p = legacy.snapshot(); assertNull(p.decks.single().chapterId); assertNull(p.notes.single().chapterId); assertNull(p.qaBanks.single().chapterId)
        Portability.validate(p)
    }
    @Test fun completeBackupRestoresNewContentHistoryReflectionsAndPlans() = runBlocking {
        seed(); content.rate("card", Rating.GOOD, "Answer", true, 1000, "action", Preferences(), 2000)
        content.save(Note("note", s.id, title = "Sheet", markdown = "# Summary", sheet = true), 1000)
        content.save(QaBank("bank", s.id, title = "Bank", questions = listOf(RecallQuestion("qa","Q","A"))), 1000)
        val session = content.startSession(s.id, "Read", 0, SessionKind.FOCUS, 3000)
        content.changeSession(session.id, 5000) { SessionEngine.finish(it, 5000) }
        content.reflect(session.id, Reflection(worked = "Recall", nextStep = "Review tomorrow"), 6000)
        content.save(DailyPlan("2026-11-23", listOf(PlanTask(title = "Next step"))))
        val backup = Portability.decode(Portability.encode(legacy.snapshot()))
        db.clearAllTables(); legacy.import(backup); legacy.import(backup)
        assertEquals(backup, legacy.snapshot())
    }
    @Test fun importConflictRollsBackNewNotesAsWellAsLegacyRecords() = runBlocking {
        seed()
        val pack = StudyPack(subjects = listOf(s), decks = listOf(deck.copy(title = "Conflict")), notes = listOf(Note("new", s.id, title = "New")))
        try { legacy.import(pack); fail("Conflict") } catch (_: IllegalArgumentException) {}
        assertTrue(legacy.snapshot().notes.isEmpty()); assertEquals(deck, legacy.snapshot().decks.single())
    }
    @Test fun sessionPauseResumeAndReflectionPersistAndOnlyOneTimerCanRun() = runBlocking {
        legacy.save(s)
        val session = content.startSession(s.id, "Study", 1, SessionKind.FOCUS, 1000)
        content.changeSession(session.id, 21000) { SessionEngine.pause(it, 21000) }
        try { content.startSession(null, "Other", 1, SessionKind.FOCUS, 22000); fail("Concurrent timer") } catch (_: IllegalArgumentException) {}
        content.changeSession(session.id, 101000) { SessionEngine.resume(it, 101000) }
        val done = content.changeSession(session.id, 200000) { it }
        assertEquals(141000L, done.finishedAt); assertEquals(60000L, SessionEngine.elapsed(done, 300000))
        content.reflect(session.id, Reflection(nextStep = "Continue"), 200001)
        assertEquals("Continue", legacy.snapshot().sessions.single().reflection!!.nextStep)
    }
    @Test fun emptyNotesDoNotCreateDueWorkAndRenamesPreserveProgress() = runBlocking {
        seed(); content.rate("card", Rating.GOOD, "", true, 1000, "action", Preferences(), 2000)
        val before = legacy.snapshot().learningStates.single()
        content.save(deck.copy(title = "Renamed"), 3000)
        assertEquals(before, legacy.snapshot().learningStates.single())
        content.save(Note("empty", s.id, title = "Draft"), 3000)
        assertEquals(1, legacy.snapshot().learningStates.size)
    }
    @Test fun reflectionAndNextDayTaskSaveAtomicallyAndWithoutDuplicates() = runBlocking {
        val session = content.startSession(null, "Study", 0, SessionKind.FOCUS, 1000)
        content.changeSession(session.id, 2000) { SessionEngine.finish(it, 2000) }
        val reflection = Reflection(nextStep = "Review ATP")
        content.reflectAndPlan(session.id, reflection, "2026-11-23", 25, 3000)
        content.reflectAndPlan(session.id, reflection, "2026-11-23", 25, 4000)
        val p = legacy.snapshot(); assertEquals(reflection, p.sessions.single().reflection); assertEquals(1, p.plans.single().tasks.size)
        assertEquals("Review ATP", p.plans.single().tasks.single().title)
    }
    @Test fun invalidPlanRollsBackReflectionUpdate() = runBlocking {
        val session = content.startSession(null, "Study", 0, SessionKind.FOCUS, 1000)
        content.changeSession(session.id, 2000) { SessionEngine.finish(it, 2000) }
        try { content.reflectAndPlan(session.id, Reflection(nextStep = "Next"), "invalid-date", 25, 3000); fail("Invalid date") } catch (_: IllegalArgumentException) {}
        assertNull(legacy.snapshot().sessions.single().reflection)
        assertTrue(legacy.snapshot().plans.isEmpty())
    }
    @Test fun concurrentPlanUpdatesDoNotLoseTasks() = runBlocking {
        coroutineScope { repeat(20) { index -> launch(Dispatchers.IO) { content.updatePlan("2026-11-23") { it.copy(tasks = it.tasks + PlanTask(title = "Task $index")) } } } }
        assertEquals(20, legacy.snapshot().plans.single().tasks.size)
    }
}
