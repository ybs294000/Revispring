package com.studyapp.engine

import org.junit.Test
import org.junit.Assert.*

class HardeningEngineTest {
    private val subject = Subject("subject", "Biology")
    private val question = Question("q", "Where?", options = listOf(Option("a", "A"), Option("b", "B")), correctIds = setOf("a"))
    private val quiz = Quiz("quiz", subject.id, title = "Cells", questions = listOf(question))
    private fun rejects(block: () -> Unit) { try { block(); fail("Expected validation failure") } catch (_: IllegalArgumentException) {} }
    @Test fun utf8BomJsonIsAcceptedWithoutChangingIds() {
        val pack = StudyPack(subjects = listOf(subject), quizzes = listOf(quiz))
        assertEquals(pack, Portability.decode("\uFEFF" + Portability.encode(pack)))
    }
    @Test fun blankNoteIdsCannotCollideWithQuizOrCardIds() {
        rejects { Portability.validate(StudyPack(subjects = listOf(subject), quizzes = listOf(quiz), notes = listOf(Note("q", subject.id, title = "Draft")))) }
        rejects { Portability.validate(StudyPack(subjects = listOf(subject), decks = listOf(Deck("deck", subject.id, title = "Cards", cards = listOf(Flashcard("note", "F", "B")))), notes = listOf(Note("note", subject.id, title = "Draft")))) }
    }
    @Test fun invalidReviewTimesAreRejectedBeforeRendering() {
        listOf(-1L, MAX_EPOCH_MILLIS + 1).forEach { time ->
            rejects { Portability.validate(StudyPack(subjects = listOf(subject), quizzes = listOf(quiz), reviews = listOf(ReviewState("q", "quiz", time)))) }
            rejects { LearningState("q", "quiz", LearningKind.FLASHCARD, 1000, lastReviewedAt = time).validate() }
        }
    }
    @Test fun unsupportedAttemptTimesAndVisitsAfterFinishAreRejected() {
        val attempt = QuizEngine.start(quiz, now = 1000)
        rejects { Portability.validateAttempt(attempt.copy(startedAt = MAX_EPOCH_MILLIS + 1)) }
        val finished = QuizEngine.finish(attempt, 2000)
        rejects { Portability.validateAttempt(finished.copy(visitedAt = mapOf("q" to 3000))) }
        rejects { QuizEngine.start(quiz, now = -1) }
    }
    @Test fun historicalLearningSnapshotBoundsAreValidated() {
        val item = LearningSnapshot("card", "deck", subject.id, LearningKind.FLASHCARD, "Cards", "Front", "Back")
        val event = LearningEvent(snapshot = item, rating = Rating.GOOD, at = 1000, nextDueAt = null, scheduled = false)
        rejects { event.copy(snapshot = item.copy(title = "x".repeat(301))).validate() }
        rejects { event.copy(snapshot = item.copy(answer = "")).validate() }
        rejects { event.copy(snapshot = item.copy(hint = "x".repeat(10001))).validate() }
        rejects { event.copy(at = MAX_EPOCH_MILLIS + 1).validate() }
    }
    @Test fun schedulerSaturatesSupportedDateAndCounters() {
        val state = ReviewState("q", "quiz", MAX_EPOCH_MILLIS, repetitions = Int.MAX_VALUE, lapses = Int.MAX_VALUE)
        val good = RevisionScheduler.review(state, Rating.GOOD, MAX_EPOCH_MILLIS)
        val again = RevisionScheduler.review(state, Rating.AGAIN, MAX_EPOCH_MILLIS)
        assertEquals(MAX_EPOCH_MILLIS, good.dueAt); assertEquals(Int.MAX_VALUE, good.repetitions); assertEquals(Int.MAX_VALUE, good.lapses)
        assertEquals(Int.MAX_VALUE, again.lapses); assertEquals(MAX_EPOCH_MILLIS, again.dueAt)
    }
    @Test fun revisionIdentityIgnoresOptionOrderAndDetectsContentChanges() {
        assertTrue(ReviewContent.same(question, question.copy(options = question.options.reversed())))
        assertFalse(ReviewContent.same(question, question.copy(correctIds = setOf("b"))))
        assertFalse(ReviewContent.same(question, question.copy(prompt = "Changed")))
    }
    @Test fun learningIdentityIgnoresCollectionRenameButDetectsChangedAnswer() {
        val item = LearningSnapshot("card", "deck", subject.id, LearningKind.FLASHCARD, "Cards", "Front", "Back")
        assertTrue(ReviewContent.same(item, item.copy(title = "Renamed")))
        assertFalse(ReviewContent.same(item, item.copy(answer = "Changed")))
        assertFalse(ReviewContent.same(item, item.copy(subjectId = "another")))
    }
    @Test fun oldPreferencesDefaultToSkyAndBothPalettesRoundTripInBackups() {
        val old = Portability.decode("""{"preferences":{"theme":"DARK"}}""")
        assertEquals(ColorPalette.SKY, old.preferences!!.palette)
        ColorPalette.entries.forEach { palette ->
            val pack = StudyPack(preferences = Preferences(theme = ThemeMode.DARK, palette = palette))
            assertEquals(pack, Portability.decode(Portability.encode(pack)))
        }
    }

}
