package com.studyapp.engine

import java.time.Instant
import java.time.ZoneId

data class RevisionPlan(val due: List<ReviewState>, val reviewedToday: Int, val remaining: Int, val nextDue: Long?)
object RevisionPlanner {
    fun reviewedToday(logs: List<ReviewLog>, now: Long, zone: ZoneId): Int {
        val midnight = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
        return logs.count { it.source == "REVISION" && it.at in midnight..now }
    }
    fun plan(subjects: List<Subject>, quizzes: List<Quiz>, reviews: List<ReviewState>, logs: List<ReviewLog>, p: Preferences, now: Long, zone: ZoneId, context: RecallContext = RecallContext(), scope: RecallScope? = null): RevisionPlan {
        p.validate()
        val activeSubjects = subjects.filter { !it.archived }.map { it.id }.toSet()
        val activeQuizzes = quizzes.filter { it.subjectId in activeSubjects }.associateBy { it.id }
        val candidates = reviews.mapNotNull { state ->
            val quiz = activeQuizzes[state.quizId]?.takeIf { q -> q.questions.any { it.id == state.questionId } } ?: return@mapNotNull null
            val target = context.target(quiz, state.questionId)
            val policy = context.resolve(target, p)
            if (!policy.included || (scope != null && scope !in target.chain)) null else state to RecallPolicies.due(state.dueAt, state.lastReviewedAt, policy.recurrence, zone, state.intervalDays == 0 && state.lastReviewedAt != null)
        }
        val count = reviewedToday(logs, now, zone)
        val remaining = (p.dailyReviewLimit - count).coerceAtLeast(0)
        return RevisionPlan(if (p.revisionEnabled && p.quizRevision) candidates.filter { it.second <= now }.sortedWith(compareBy<Pair<ReviewState, Long>> { it.second }.thenBy { it.first.questionId }).map { it.first } else emptyList(), count, remaining, candidates.filter { it.second > now }.minOfOrNull { it.second })
    }
}
