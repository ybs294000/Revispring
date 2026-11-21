package com.studyapp.engine
import org.junit.Test
import org.junit.Assert.*

class SnapshotTest {
    private val q = Question(id = "q", prompt = "Q", options = listOf(Option("a", "A"), Option("b", "B")), correctIds = setOf("a"), hint = "Hint")
    private fun start(config: QuizConfig = QuizConfig()) = QuizEngine.start(Quiz(subjectId = "s", title = "Q", questions = listOf(q)), config, 1000)
    @Test fun completionFreezesResultAndGradesAndSurvivesJsonRoundTrip() {
        val answered = QuizEngine.select(start(), "a", 2000)
        val done = QuizEngine.finish(answered, 3000)
        assertNotNull(done.resultSnapshot)
        assertEquals(1000L, done.gradeSnapshots["q"]!!.earned)
        val decoded = Portability.json.decodeFromString<Attempt>(Portability.json.encodeToString(Attempt.serializer(), done))
        Portability.validateAttempt(decoded)
        assertEquals(done, decoded)
        assertEquals(done.resultSnapshot, Grading.result(done))
    }
    @Test fun timeoutAlsoFreezesSnapshots() {
        val done = QuizEngine.tick(start(QuizConfig(totalSeconds = 1)), 9000)
        assertEquals(2000L, done.finishedAt)
        assertEquals(1, done.resultSnapshot!!.skipped)
        Portability.validateAttempt(done)
    }
    @Test fun clearingPreservesHintUseAndCannotChangeFinishedAttempt() {
        var a = QuizEngine.hint(start(), 1500)
        a = QuizEngine.select(a, "a", 2000)
        a = QuizEngine.clear(a, 2500)
        assertTrue(a.answers["q"]!!.hinted)
        assertTrue(a.answers["q"]!!.selected.isEmpty())
        val done = QuizEngine.finish(a, 3000)
        assertEquals(done, QuizEngine.clear(done, 4000))
    }
    @Test fun retryAcceptsMaximumLengthQuizTitles() {
        val a = QuizEngine.finish(start().copy(title = "Q".repeat(300)), 2000)
        val retry = QuizEngine.retryQuiz(a)
        retry.validate(false)
        assertEquals(300, retry.title.length)
    }
    @Test(expected = IllegalArgumentException::class) fun tamperedResultSnapshotRejected() {
        val done = QuizEngine.finish(start(), 3000)
        Portability.validateAttempt(done.copy(resultSnapshot = done.resultSnapshot!!.copy(earned = 9999)))
    }
}
