package com.studyapp.engine
import org.junit.Test
import org.junit.Assert.*
import java.time.ZoneId
import java.time.Instant

class RevisionPolicyTest {
    private val now = Instant.parse("2026-11-21T12:00:00Z").toEpochMilli()
    private val q = Question(id = "q", prompt = "Q", options = listOf(Option("a", "A"), Option("b", "B")), correctIds = setOf("a"))
    private val quiz = Quiz(id = "quiz", subjectId = "s", title = "Q", questions = listOf(q))
    @Test fun queueExcludesArchivedAndMissingQuestionsAndHonorsPause() {
        val subjects = listOf(Subject("s", "Subject"))
        val reviews = listOf(ReviewState("q", "quiz", now - 1), ReviewState("missing", "quiz", now - 1))
        val plan = RevisionPlanner.plan(subjects, listOf(quiz), reviews, emptyList(), Preferences(), now, ZoneId.of("UTC"))
        assertEquals(listOf("q"), plan.due.map { it.questionId })
        assertTrue(RevisionPlanner.plan(subjects.map { it.copy(archived = true) }, listOf(quiz), reviews, emptyList(), Preferences(), now, ZoneId.of("UTC")).due.isEmpty())
        assertTrue(RevisionPlanner.plan(subjects, listOf(quiz), reviews, emptyList(), Preferences(revisionEnabled = false), now, ZoneId.of("UTC")).due.isEmpty())
    }
    @Test fun quotaCountsManualReviewsInLocalDayAndIgnoresFutureOrQuizLogs() {
        val logs = listOf(
            ReviewLog(questionId = "q", at = now - 1, rating = Rating.GOOD, nextDueAt = now),
            ReviewLog(questionId = "q", at = now - 1, rating = Rating.GOOD, nextDueAt = now, source = "QUIZ"),
            ReviewLog(questionId = "q", at = now + 1, rating = Rating.GOOD, nextDueAt = now + 2),
            ReviewLog(questionId = "q", at = now - RevisionScheduler.DAY, rating = Rating.GOOD, nextDueAt = now),
        )
        val plan = RevisionPlanner.plan(listOf(Subject("s", "S")), listOf(quiz), emptyList(), logs, Preferences(dailyReviewLimit = 1), now, ZoneId.of("Asia/Kolkata"))
        assertEquals(1, plan.reviewedToday); assertEquals(0, plan.remaining)
    }
    @Test fun notificationPolicyHandlesPermissionToggleQuietHoursAndDueCount() {
        val p = Preferences(reminders = true)
        assertTrue(ReminderPolicy.shouldNotify(p, 19, 3, true))
        assertFalse(ReminderPolicy.shouldNotify(p, 19, 3, false))
        assertFalse(ReminderPolicy.shouldNotify(p.copy(reminders = false), 19, 3, true))
        assertFalse(ReminderPolicy.shouldNotify(p, 23, 3, true))
        assertFalse(ReminderPolicy.shouldNotify(p, 19, 0, true))
        assertFalse(ReminderPolicy.shouldNotify(p.copy(revisionEnabled = false), 19, 3, true))
        assertTrue(ReminderPolicy.shouldNotify(p.copy(dueOnlyReminder = false), 19, 0, true))
    }
}
