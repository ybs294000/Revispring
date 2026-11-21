package com.studyapp.engine
import org.junit.Test
import org.junit.Assert.*
import java.time.ZonedDateTime

class EdgeCasesTest {
    private fun rejects(block: () -> Unit) { try { block(); fail("Expected rejection") } catch (_: IllegalArgumentException) {} }
    @Test fun safeIdentifiersAndOrphanReferences() {
        assertFalse(validId("../../quiz")); assertFalse(validId("a/b")); assertTrue(validId("uuid:some-value_1"))
        rejects { Portability.validate(StudyPack(subjects = listOf(Subject("bad/id", "Subject")))) }
        rejects { Portability.validate(StudyPack(subjects = listOf(Subject("s", "Subject")), chapters = listOf(Chapter("c", "missing", "Chapter")))) }
        rejects { Portability.validate(StudyPack(reviewLogs = listOf(ReviewLog(questionId = "q", at = 20, rating = Rating.GOOD, nextDueAt = 10)))) }
    }
    @Test fun allCorrectOptionsSupportPartialCreditWithoutDivisionByZero() {
        val q = Question(prompt = "All", type = QuestionType.MULTIPLE, options = listOf(Option("a", "A"), Option("b", "B")), correctIds = setOf("a", "b"))
        assertEquals(500L, Grading.question(q, Answer(setOf("a")), QuizConfig(partialCredit = true)).earned)
    }
    @Test fun daytimeQuietHoursMoveToEndAndEqualHoursDisable() {
        val now = ZonedDateTime.parse("2026-11-21T08:00:00Z")
        val p = Preferences(reminderHour = 12, quietStart = 10, quietEnd = 15)
        assertEquals(15, ReminderPolicy.next(now, p).hour)
        assertEquals(12, ReminderPolicy.next(now, p.copy(quietStart = 0, quietEnd = 0)).hour)
    }
    @Test fun expiredQuestionCannotRevealHintOrChangeAnswer() {
        val q = Question(prompt = "Q", options = listOf(Option("a", "A"), Option("b", "B")), correctIds = setOf("a"), hint = "Hint")
        val a = QuizEngine.start(Quiz(subjectId = "s", title = "Q", questions = listOf(q)), QuizConfig(questionSeconds = 1), now = 0)
        val hint = QuizEngine.hint(a, 1000)
        assertNull(hint.answers[q.id]); assertTrue(q.id in hint.locked)
        assertEquals(hint, QuizEngine.select(hint, "a", 2000))
    }
    @Test fun markingHintCanReduceCorrectAnswerBelowZeroOnlyAtAggregatePolicy() {
        val q = Question(prompt = "Q", options = listOf(Option("a", "A"), Option("b", "B")), correctIds = setOf("a"))
        val c = QuizConfig(marking = Marking(1000, -500, 2000))
        assertEquals(-1000L, Grading.question(q, Answer(setOf("a"), true), c).earned)
        assertEquals(1000L, Grading.question(q, Answer(setOf("a"), true), c.copy(hints = false)).earned)
    }
}
