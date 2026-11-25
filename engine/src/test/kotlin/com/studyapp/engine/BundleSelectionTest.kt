package com.studyapp.engine

import org.junit.Test
import org.junit.Assert.*

class BundleSelectionTest {
    private val imageA = "a".repeat(64)
    private val imageB = "b".repeat(64)
    private val note = Note("note", "s1", "c1", "Cells", "![Cell](media:$imageA)\n[Other](note:other)")
    private val card = Flashcard("card", "Front", "Back")
    private val question = Question("q", "Question", options = listOf(Option("yes", "Yes"), Option("no", "No")), correctIds = setOf("yes"))
    private val library = StudyPack(
        subjects = listOf(Subject("s1", "Biology"), Subject("s2", "Private", archived = true)),
        chapters = listOf(Chapter("c1", "s1", "Cells"), Chapter("c2", "s1", "Empty"), Chapter("c3", "s2", "Private unit")),
        notes = listOf(note, Note("other", "s2", "c3", "Private", "![Private](media:$imageB)")),
        decks = listOf(Deck("deck", "s1", title = "Unfiled", cards = listOf(card))),
        quizzes = listOf(Quiz("quiz", "s1", "c1", "Quiz", questions = listOf(question))),
        qaBanks = listOf(QaBank("bank", "s1", "c1", "Explain", listOf(RecallQuestion("prompt", "Why?", "Because")))),
        preferences = Preferences(reminders = true),
        sessions = listOf(StudySession("session", "s1", "Biology", goal = "Private goal", startedAt = 1000)),
        plans = listOf(DailyPlan("2026-11-25", note = "Private daily reflection")),
    )
    @Test fun subjectAndChapterScopesKeepAllContentTypesAndRequiredParentsOnly() {
        val subject = SelectedBundle.select(library, BundleSelection(subjectIds = setOf("s1")))
        assertEquals(listOf("s1"), subject.subjects.map { it.id })
        assertEquals(listOf("c1", "c2"), subject.chapters.map { it.id })
        assertEquals(listOf(note), subject.notes); assertEquals(library.decks, subject.decks)
        assertEquals(library.quizzes, subject.quizzes); assertEquals(library.qaBanks, subject.qaBanks)
        assertNull(subject.preferences); assertTrue(subject.sessions.isEmpty()); assertTrue(subject.plans.isEmpty())
        val chapter = SelectedBundle.select(library, BundleSelection(chapterIds = setOf("c1")))
        assertEquals(listOf("c1"), chapter.chapters.map { it.id }); assertTrue(chapter.decks.isEmpty())
        assertEquals(listOf(note), chapter.notes)
        val empty = SelectedBundle.select(library, BundleSelection(chapterIds = setOf("c2")))
        assertEquals(listOf("s1"), empty.subjects.map { it.id }); assertEquals(listOf("c2"), empty.chapters.map { it.id })
        assertTrue(empty.notes.isEmpty())
    }
    @Test fun explicitHistoryRetainsDeletedItemSnapshotsAndTheirMediaWithoutPersonalMetadata() {
        val event = LearningEvent("event", LearningSnapshot("deleted-card", "deck", "s1", LearningKind.FLASHCARD, "Old deck", "![Old](media:$imageB)", "Old answer"), rating = Rating.HARD, at = 1000, nextDueAt = null, scheduled = false)
        val state = LearningState("card", "deck", LearningKind.FLASHCARD, 2000)
        val p = library.copy(learningEvents = listOf(event), learningStates = listOf(state))
        val selection = BundleSelection(collectionIds = setOf("deck"))
        val shared = SelectedBundle.select(p, selection)
        assertTrue(shared.learningEvents.isEmpty()); assertTrue(shared.learningStates.isEmpty())
        assertTrue(StudyBundle.mediaIds(shared).isEmpty())
        val recovery = SelectedBundle.select(p, selection, true)
        assertEquals(listOf(event), recovery.learningEvents); assertEquals(listOf(state), recovery.learningStates)
        assertEquals(setOf(imageB), StudyBundle.mediaIds(recovery))
        assertTrue(recovery.sessions.isEmpty()); assertTrue(recovery.plans.isEmpty()); assertNull(recovery.preferences)
    }
    @Test fun quizHistoryKeepsOldQuestionSnapshotsAndRelatedLogsWhileDefaultSharingOmitsProgress() {
        val old = question.copy(id = "old-question", prompt = "![Old](media:$imageB)")
        val attempt = Attempt("attempt", "quiz", "Old quiz", listOf(old), QuizConfig(), 1000)
        val log = ReviewLog("log", old.id, 1000, Rating.GOOD, 2000)
        val state = ReviewState(question.id, "quiz", 2000)
        val p = library.copy(attempts = listOf(attempt), reviewLogs = listOf(log), reviews = listOf(state))
        val selected = BundleSelection(collectionIds = setOf("quiz"))
        val shared = SelectedBundle.select(p, selected)
        assertTrue(shared.attempts.isEmpty()); assertTrue(shared.reviewLogs.isEmpty()); assertTrue(shared.reviews.isEmpty())
        val backedUp = SelectedBundle.select(p, selected, true)
        assertEquals(listOf(attempt), backedUp.attempts); assertEquals(listOf(log), backedUp.reviewLogs); assertEquals(listOf(state), backedUp.reviews)
        assertEquals(setOf(imageB), StudyBundle.mediaIds(backedUp))
        assertEquals(backedUp, Portability.decode(Portability.encode(backedUp)))
    }
    @Test fun overlappingScopesAreAUnionWithoutDuplicatesAndDoNotPullLinkedPrivateNotes() {
        val before = Portability.encode(library)
        val result = SelectedBundle.select(library, BundleSelection(subjectIds = setOf("s1"), chapterIds = setOf("c1"), collectionIds = setOf("note")))
        assertEquals(listOf(note), result.notes); assertEquals(1, result.quizzes.size)
        assertEquals(setOf(imageA), StudyBundle.mediaIds(result))
        assertEquals(before, Portability.encode(library))
        val single = SelectedBundle.select(library, BundleSelection(collectionIds = setOf("note")))
        assertEquals(listOf("c1"), single.chapters.map { it.id }); assertTrue(single.decks.isEmpty()); assertTrue(single.quizzes.isEmpty())
        assertEquals(note.markdown, single.notes.single().markdown)
    }
    @Test fun missingMixedOrEmptySelectionFailsRatherThanFallingBackToWholeLibrary() {
        listOf(BundleSelection(), BundleSelection(subjectIds = setOf("missing")), BundleSelection(chapterIds = setOf("c1", "missing")), BundleSelection(collectionIds = setOf("note", "missing"))).forEach {
            try { SelectedBundle.select(library, it); fail("Invalid selection accepted: $it") } catch (_: IllegalArgumentException) {}
        }
        val archived = SelectedBundle.select(library, BundleSelection(subjectIds = setOf("s2")))
        assertTrue(archived.subjects.single().archived); assertEquals(listOf("other"), archived.notes.map { it.id })
    }
}
