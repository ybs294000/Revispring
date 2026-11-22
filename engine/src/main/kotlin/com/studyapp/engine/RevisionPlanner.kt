package com.studyapp.engine

import java.time.Instant
import java.time.ZoneId

data class RevisionPlan(val due: List<ReviewState>, val reviewedToday: Int, val remaining: Int, val nextDue: Long?)
object RevisionPlanner {
    fun reviewedToday(logs: List<ReviewLog>, now: Long, zone: ZoneId): Int {
        val midnight = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
        return logs.count { it.source == "REVISION" && it.at in midnight..now }
    }
    fun plan(subjects: List<Subject>, quizzes: List<Quiz>, reviews: List<ReviewState>, logs: List<ReviewLog>, p: Preferences, now: Long, zone: ZoneId): RevisionPlan {
        p.validate()
        val activeSubjects = subjects.filter { !it.archived }.map { it.id }.toSet()
        val activeQuizzes = quizzes.filter { it.subjectId in activeSubjects }.associateBy { it.id }
        val candidates = reviews.filter { r -> activeQuizzes[r.quizId]?.questions?.any { it.id == r.questionId } == true }
        val count = reviewedToday(logs, now, zone)
        val remaining = (p.dailyReviewLimit - count).coerceAtLeast(0)
        return RevisionPlan(if (p.revisionEnabled && p.quizRevision) candidates.filter { it.dueAt <= now }.sortedBy { it.dueAt } else emptyList(), count, remaining, candidates.filter { it.dueAt > now }.minOfOrNull { it.dueAt })
    }
}
