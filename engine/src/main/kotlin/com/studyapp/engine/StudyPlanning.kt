package com.studyapp.engine

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.ZoneId

@Serializable data class PlanTask(
    val id: String = newId(), val title: String, val subjectId: String? = null, val subjectName: String = "General study",
    val minutes: Int = 25, val done: Boolean = false,
) {
    fun validate() { require(validId(id) && title.isNotBlank() && title.length <= 500 && (subjectId == null || validId(subjectId)) && subjectName.isNotBlank() && subjectName.length <= 300 && minutes in 1..480) { "Invalid plan task" } }
}
@Serializable data class DailyPlan(val date: String, val tasks: List<PlanTask> = emptyList(), val note: String = "") {
    fun validate() { val parsed = runCatching { LocalDate.parse(date) }.getOrNull(); require(parsed != null && parsed.year in 1..9999 && parsed.toString() == date) { "Use a valid date in YYYY-MM-DD format" }; require(tasks.size <= 100 && tasks.map { it.id }.distinct().size == tasks.size && note.length <= 8000); tasks.forEach { it.validate() } }
}
data class PlanSuggestion(val title: String, val subjectId: String?, val subjectName: String, val minutes: Int)
object PlanningEngine {
    fun suggestions(day: LocalDate, zone: ZoneId, subjects: List<Subject>, quizzes: List<Quiz>, reviews: List<ReviewState>, learning: List<LearningSnapshot>, schedules: List<LearningState>, previous: DailyPlan?, budgetMinutes: Int): List<PlanSuggestion> {
        require(budgetMinutes in 1..1440)
        val active = subjects.filter { !it.archived }.associateBy { it.id }
        val quizSubjects = quizzes.associate { it.id to it.subjectId }
        val itemSubjects = learning.associate { it.itemId to it.subjectId }
        val cutoff = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val counts = (reviews.filter { it.dueAt < cutoff }.mapNotNull { quizSubjects[it.quizId] } + schedules.filter { it.dueAt < cutoff }.mapNotNull { itemSubjects[it.itemId] }).filter { it in active }.groupingBy { it }.eachCount()
        val candidates = previous?.tasks.orEmpty().filter { !it.done && (it.subjectId == null || it.subjectId in active) }.map { PlanSuggestion(it.title, it.subjectId, it.subjectName, it.minutes) }.toMutableList()
        counts.entries.sortedWith(compareByDescending<Map.Entry<String,Int>> { it.value }.thenBy { active[it.key]!!.name }).forEach { (id, count) -> candidates.add(PlanSuggestion("Review $count due item(s)", id, active[id]!!.name, minOf(50, maxOf(10, count * 2)))) }
        var remaining = budgetMinutes
        return candidates.distinctBy { it.title to it.subjectId }.mapNotNull { candidate ->
            if (remaining == 0) null else candidate.copy(minutes = minOf(candidate.minutes, remaining)).also { remaining -= it.minutes }
        }.take(100)
    }
}
data class LearningQueue(val due: List<LearningState>, val remaining: Int, val reviewedToday: Int)
object LearningPlanner {
    fun enabled(kind: LearningKind, p: Preferences): Boolean = p.revisionEnabled && when (kind) { LearningKind.FLASHCARD -> p.flashcardRevision; LearningKind.NOTE -> p.noteRevision; LearningKind.QA -> p.qaRevision; LearningKind.SHEET -> p.sheetRevision }
    fun reviewedToday(events: List<LearningEvent>, now: Long, zone: ZoneId): Int {
        val midnight = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
        return events.count { it.scheduled && it.at in midnight..now }
    }
    fun queue(subjects: List<Subject>, items: List<LearningSnapshot>, schedules: List<LearningState>, events: List<LearningEvent>, quizLogs: List<ReviewLog>, p: Preferences, now: Long, zone: ZoneId, context: RecallContext = RecallContext(), scope: RecallScope? = null): LearningQueue {
        val activeSubjects = subjects.filter { !it.archived }.map { it.id }.toSet()
        val eligible = items.filter { it.subjectId in activeSubjects && enabled(it.kind, p) }.associateBy { it.itemId }
        val due = schedules.mapNotNull { state ->
            val item = eligible[state.itemId] ?: return@mapNotNull null
            val target = context.target(item)
            val policy = context.resolve(target, p)
            val at = RecallPolicies.due(state.dueAt, state.lastReviewedAt, policy.recurrence, zone, state.intervalDays == 0 && state.lastReviewedAt != null)
            if (policy.included && (scope == null || scope in target.chain) && at <= now) state to at else null
        }.distinctBy { it.first.itemId }.sortedWith(compareBy<Pair<LearningState, Long>> { it.second }.thenBy { it.first.itemId })
        val count = reviewedToday(events, now, zone) + RevisionPlanner.reviewedToday(quizLogs, now, zone)
        return LearningQueue(due.map { it.first }, (p.dailyReviewLimit - count).coerceAtLeast(0), count)
    }
}
