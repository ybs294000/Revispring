package com.studyapp.engine

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class RecallNotice(val keys: Set<String>, val itemCount: Int, val plannedCount: Int, val generic: Boolean)
data class RecallNoticePlan(val notice: RecallNotice?, val nextAt: Long?)

/** Single digests, durable daily claims, at least30minutes apart and at most4per day. */
object RecallNotifications {
    const val MIN_SPACING = 30 * 60_000L
    const val MAX_DIGESTS = 4
    fun entries(pack: StudyPack, preferences: Preferences, zone: ZoneId): List<RecallDue> {
        val context = RecallContext.from(pack)
        val archived = pack.subjects.filter { it.archived }.map { it.id }.toSet()
        val quizzes = pack.quizzes.associateBy { it.id }
        val items = LearningCatalog.items(pack.decks, pack.notes, pack.qaBanks).associateBy { it.itemId }
        return pack.reviews.mapNotNull { state ->
            val quiz = quizzes[state.quizId]?.takeIf { it.questions.any { q -> q.id == state.questionId } } ?: return@mapNotNull null
            val target = context.target(quiz, state.questionId, quiz.subjectId in archived)
            RecallDue(target, context.due(target, state.dueAt, state.lastReviewedAt, preferences, zone, state.intervalDays == 0 && state.lastReviewedAt != null), context.resolve(target, preferences))
        } + pack.learningStates.mapNotNull { state ->
            val item = items[state.itemId] ?: return@mapNotNull null
            val target = context.target(item, item.subjectId in archived)
            RecallDue(target, context.due(target, state.dueAt, state.lastReviewedAt, preferences, zone, state.intervalDays == 0 && state.lastReviewedAt != null), context.resolve(target, preferences))
        }
    }
    fun plan(entries: List<RecallDue>, preferences: Preferences, now: Long, zone: ZoneId, claims: Map<String, Long>, plannedTasks: Int = 0, reviewBudget: Boolean = true): RecallNoticePlan {
        require(validTime(now)); preferences.validate()
        if (!preferences.reminders) return RecallNoticePlan(null, null)
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val start = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val digests = claims.filter { it.key.startsWith("digest:") && it.value in start..now }.values
        val last = digests.maxOrNull()
        val spacing = last?.plus(MIN_SPACING) ?: 0
        val restored = "restored:$today" in claims
        val capped = digests.size >= MAX_DIGESTS || restored
        val inQuietHours = ReminderPolicy.quiet(Instant.ofEpochMilli(now).atZone(zone).hour, preferences.quietStart, preferences.quietEnd)
        val due = if (reviewBudget) RecallPolicies.alerts(entries, preferences, now, zone, claims.keys) else emptyList()
        val dailyKey = "daily:$today"
        val planned = if (preferences.planningReminders) plannedTasks.coerceAtLeast(0) else 0
        val generic = !preferences.dueOnlyReminder && preferences.revisionEnabled
        val dailyAvailable = (planned > 0 || generic) && dailyKey !in claims
        val dailyAt = clock(today, preferences.reminderHour * 60 + preferences.reminderMinute, preferences, zone)
        val dailyReady = dailyAvailable && dailyAt <= now
        val notice = if (!capped && !inQuietHours && spacing <= now && (due.isNotEmpty() || dailyReady)) {
            RecallNotice(due.map { it.key }.toSet() + if (dailyReady) setOf(dailyKey) else emptySet(), due.size, if (dailyReady) planned else 0, dailyReady && generic)
        } else null
        val next = mutableListOf<Long>()
        entries.filter { it.policy.included && it.policy.notifications && !it.policy.paused }.forEach { entry ->
            val policy = entry.policy
            var day = maxOf(today, Instant.ofEpochMilli(entry.dueAt).atZone(zone).toLocalDate())
            if ((capped || !reviewBudget) && day == today) day = day.plusDays(1)
            if (entry.dueAt > clock(day, policy.reminderMinute, preferences, zone)) day = day.plusDays(1)
            var at = maxOf(clock(day, policy.reminderMinute, preferences, zone), policy.snoozedUntil ?: 0)
            day = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
            var attempts = 0
            while ("${entry.target.type}:${entry.target.itemId}:${entry.dueAt}:$day" in claims && attempts++ < 8) {
                day = day.plusDays(1); at = clock(day, policy.reminderMinute, preferences, zone)
            }
            next += afterQuiet(maxOf(at, spacing, now + 1000), preferences, zone)
        }
        if ((planned > 0 || generic) && (dailyAvailable || dailyKey in claims)) {
            val day = if (capped || dailyKey in claims) today.plusDays(1) else today
            next += afterQuiet(maxOf(clock(day, preferences.reminderHour * 60 + preferences.reminderMinute, preferences, zone), spacing, now + 1000), preferences, zone)
        }
        return RecallNoticePlan(notice, next.minOrNull())
    }
    private fun clock(day: LocalDate, minute: Int, p: Preferences, zone: ZoneId): Long {
        val effective = RecallPolicies.notificationMinute(minute, p)
        return day.atTime(effective / 60, effective % 60).atZone(zone).toInstant().toEpochMilli()
    }
    private fun afterQuiet(at: Long, p: Preferences, zone: ZoneId): Long {
        var date = Instant.ofEpochMilli(at).atZone(zone)
        if (ReminderPolicy.quiet(date.hour, p.quietStart, p.quietEnd)) {
            if (p.quietStart > p.quietEnd && date.hour >= p.quietStart) date = date.plusDays(1)
            date = date.withHour(p.quietEnd).withMinute(0).withSecond(0).withNano(0)
        }
        return date.toInstant().toEpochMilli()
    }
}
