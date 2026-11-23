package com.studyapp.engine

import org.junit.Assert.*
import org.junit.Test
import java.time.ZonedDateTime
import kotlin.random.Random

class EngineTest {
    private val q = Question(id = "q", prompt = "Select primes", type = QuestionType.MULTIPLE,
        options = listOf(Option("a", "2"), Option("b", "3"), Option("c", "4"), Option("d", "6")), correctIds = setOf("a", "b"), hint = "Only two")
    private val config = QuizConfig(marking = Marking(4000, -1000, 500))
    private fun quiz() = Quiz(id = "quiz", subjectId = "subject", title = "Math", questions = listOf(q), config = config)
    private fun rejects(block: () -> Unit) { try { block(); fail("Expected rejection") } catch (_: IllegalArgumentException) {} }
    @Test fun exactMultipleChoiceAndSkipped() {
        assertEquals(4000L, Grading.question(q, Answer(setOf("a", "b")), config).earned)
        assertEquals(-1000L, Grading.question(q, Answer(setOf("a")), config).earned)
        assertEquals(0L, Grading.question(q, Answer(hinted = true), config).earned)
    }
    @Test fun partialCreditPenalizesGuessing() {
        val c = config.copy(partialCredit = true)
        assertEquals(2000L, Grading.question(q, Answer(setOf("a")), c).earned)
        assertEquals(-1000L, Grading.question(q, Answer(setOf("a", "b", "c", "d")), c).earned)
        assertEquals(-1000L, Grading.question(q, Answer(setOf("a", "c")), c).earned)
    }
    @Test fun overridesHintAndFinalClamp() {
        val custom = q.copy(marking = Marking(2000, -750, 100))
        assertEquals(1900L, Grading.question(custom, Answer(setOf("a", "b"), true), config).earned)
        val a = QuizEngine.start(quiz(), now = 0).copy(answers = mapOf("q" to Answer(setOf("d"), true)))
        assertEquals(0L, Grading.result(a).earned)
        assertEquals(-1500L, Grading.result(a.copy(config = config.copy(allowNegativeTotal = true))).earned)
    }
    @Test fun invalidAnswersRejected() {
        rejects { Grading.question(q, Answer(setOf("alien")), config) }
        rejects { q.copy(type = QuestionType.SINGLE).validate() }
        rejects { config.copy(totalSeconds = -1).validate() }
        rejects { Marking(correct = Long.MAX_VALUE).validate() }
    }
    @Test fun singleAndTrueFalse() {
        val tf = Question(prompt = "Sky blue?", type = QuestionType.TRUE_FALSE, options = listOf(Option("t", "True"), Option("f", "False")), correctIds = setOf("t"))
        assertTrue(Grading.question(tf, Answer(setOf("t")), config).correct)
        assertFalse(Grading.question(tf, Answer(setOf("f")), config).correct)
        rejects { Grading.question(tf, Answer(setOf("t", "f")), config) }
    }
    @Test fun deadlinesCannotBeResetByNavigationOrRestart() {
        var a = QuizEngine.start(quiz(), config.copy(totalSeconds = 10, questionSeconds = 5), now = 1000)
        a = QuizEngine.select(a, "a", 2000)
        val restored = Portability.json.decodeFromString<Attempt>(Portability.json.encodeToString(Attempt.serializer(), a))
        assertEquals(6000L, QuizEngine.questionDeadline(QuizEngine.navigate(restored, 0, 4000), "q"))
        val expired = QuizEngine.select(restored, "b", 6000)
        assertEquals(setOf("a"), expired.answers["q"]!!.selected)
        assertTrue("q" in expired.locked)
        assertEquals(11000L, QuizEngine.tick(expired, 20000).finishedAt)
    }
    @Test fun immediateFeedbackLocksAndFinishedIsImmutable() {
        var a = QuizEngine.start(quiz(), config.copy(immediateFeedback = true), now = 0)
        a = QuizEngine.select(a, "a", 1)
        a = QuizEngine.check(a, 2)
        assertEquals(a, QuizEngine.select(a, "b", 3))
        val done = QuizEngine.finish(a, 4)
        assertEquals(done, QuizEngine.finish(done, 8))
        assertEquals(done, QuizEngine.hint(done, 9))
    }
    @Test fun shufflePreservesIdentifiersAndCorrectness() {
        val quiz = quiz().copy(questions = (1..25).map { q.copy(id = "q$it") })
        val a = QuizEngine.start(quiz, config.copy(shuffleQuestions = true, shuffleOptions = true), 0, Random(42))
        assertEquals(quiz.questions.map { it.id }.toSet(), a.questions.map { it.id }.toSet())
        assertNotEquals(quiz.questions.map { it.id }, a.questions.map { it.id })
        a.questions.forEach { assertEquals(q.correctIds, it.correctIds); assertTrue(Grading.question(it, Answer(it.correctIds), a.config).correct) }
    }
    @Test fun retryIncludesIncorrectAndSkipped() {
        val a = QuizEngine.start(quiz().copy(questions = listOf(q, q.copy(id = "q2"))), now = 0).copy(answers = mapOf("q" to Answer(q.correctIds)))
        assertEquals(listOf("q2"), QuizEngine.retryQuiz(a).questions.map { it.id })
    }
    @Test fun revisionIntervalsAndLapses() {
        val initial = ReviewState("q", "quiz", 0)
        val good = RevisionScheduler.review(initial, Rating.GOOD, 100)
        assertEquals(1, good.intervalDays)
        val next = RevisionScheduler.review(good, Rating.GOOD, good.dueAt)
        assertEquals(3, next.intervalDays)
        val failed = RevisionScheduler.review(next, Rating.AGAIN, next.dueAt)
        assertEquals(next.dueAt + 600000, failed.dueAt)
        assertEquals(0, failed.repetitions); assertEquals(1, failed.lapses)
        var state = initial
        repeat(200) { state = RevisionScheduler.review(state, Rating.EASY, state.dueAt) }
        assertTrue(state.intervalDays <= 3650); assertEquals(3500, state.easePermille)
    }
    @Test fun backupRoundTripAndUnsupportedVersions() {
        val p = StudyPack(subjects = listOf(Subject("subject", "Math")), quizzes = listOf(quiz()), attempts = listOf(QuizEngine.start(quiz(), now = 0)))
        assertEquals(p, Portability.decode(Portability.encode(p)))
        rejects { Portability.validate(p.copy(version = 4)) }
        rejects { Portability.validate(p.copy(subjects = emptyList())) }
        rejects { Portability.validate(p.copy(quizzes = listOf(quiz(), quiz()))) }
        rejects { Portability.validate(p.copy(attempts = listOf(p.attempts.first().copy(index = 9)))) }
    }
    @Test fun csvRoundTripMultilineUnicodeQuotesAndTrailingEmpty() {
        val questions = listOf(q.copy(prompt = "What, \"exactly\"?\r\nनमस्ते", explanation = "line 1\nline 2"))
        assertEquals(questions, QuizCsv.decode(QuizCsv.encode(questions)))
        assertEquals(emptyList<Question>(), QuizCsv.decode(QuizCsv.encode(emptyList())))
        rejects { QuizCsv.decode("wrong,header\n") }
        rejects { QuizCsv.parse("\"unclosed") }
        rejects { QuizCsv.parse("\"closed\"extra") }
    }
    @Test fun reminderQuietHoursAndTimezones() {
        val now = ZonedDateTime.parse("2026-11-21T20:00:00+05:30[Asia/Kolkata]")
        val p = Preferences(reminderHour = 23)
        assertEquals(7, ReminderPolicy.next(now, p).hour)
        assertEquals(22, ReminderPolicy.next(now, p).dayOfMonth)
        assertTrue(ReminderPolicy.quiet(23, 22, 7)); assertTrue(ReminderPolicy.quiet(6, 22, 7)); assertFalse(ReminderPolicy.quiet(12, 22, 7))
        assertFalse(ReminderPolicy.quiet(12, 0, 0))
        val dst = ZonedDateTime.parse("2026-03-07T23:00:00-05:00[America/New_York]")
        assertTrue(ReminderPolicy.delayMillis(dst, p.copy(reminderHour = 8)) > 0)
    }
    @Test fun passThresholdAndIntegerRounding() {
        val a = QuizEngine.start(quiz(), now = 0).copy(answers = mapOf("q" to Answer(q.correctIds)))
        assertTrue(Grading.result(a).passed); assertEquals(100.0, Grading.result(a).percent, 0.0)
        val thirds = q.copy(options = q.options + Option("e", "5"), correctIds = setOf("a", "b", "e"))
        assertEquals(1333L, Grading.question(thirds, Answer(setOf("a")), config.copy(partialCredit = true)).earned)
    }
}
