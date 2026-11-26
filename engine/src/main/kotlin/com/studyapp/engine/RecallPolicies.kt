package com.studyapp.engine

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.ZoneId

@Serializable enum class RecallScopeKind { TYPE, SUBJECT, UNIT, QUIZ, QUESTION, DECK, CARD, NOTE, QA_BANK, QA_ITEM }
@Serializable data class RecallScope(val kind: RecallScopeKind, val id: String) {
    fun validate() { require(validId(id)); if (kind == RecallScopeKind.TYPE) require(id in setOf("QUIZ", "FLASHCARD", "NOTE", "SHEET", "QA")) }
}
@Serializable enum class RecallMode { ADAPTIVE, FIXED, WEEKDAYS }
@Serializable data class RecallRecurrence(val mode: RecallMode = RecallMode.ADAPTIVE, val intervalDays: Int = 1, val weekdays: Set<Int> = emptySet()) {
    fun validate() { require(intervalDays in 1..3650 && weekdays.all { it in 1..7 } && (mode != RecallMode.WEEKDAYS || weekdays.isNotEmpty())) }
}
/** Null means inherit. A pause on any ancestor cannot be bypassed by a child override. */
@Serializable data class RecallPolicy(
    val scope: RecallScope, val included: Boolean? = null, val paused: Boolean = false,
    val recurrence: RecallRecurrence? = null, val notifications: Boolean? = null,
    val reminderMinute: Int? = null, val snoozedUntil: Long? = null,
) {
    fun validate() { scope.validate(); recurrence?.validate(); require(reminderMinute == null || reminderMinute in 0..1439); require(snoozedUntil == null || validTime(snoozedUntil)) }
}
data class RecallTarget(val itemId: String, val type: String, val subjectId: String, val unitId: String?, val sourceId: String, val sourceKind: RecallScopeKind, val itemKind: RecallScopeKind, val archived: Boolean = false) {
    val chain: List<RecallScope> get() = buildList {
        add(RecallScope(RecallScopeKind.TYPE, type)); add(RecallScope(RecallScopeKind.SUBJECT, subjectId))
        unitId?.let { add(RecallScope(RecallScopeKind.UNIT, it)) }
        add(RecallScope(sourceKind, sourceId))
        val item = RecallScope(itemKind, itemId); if (item != last()) add(item)
    }
}
data class EffectiveRecall(val included: Boolean, val paused: Boolean, val notifications: Boolean, val recurrence: RecallRecurrence, val reminderMinute: Int, val snoozedUntil: Long?, val inheritedFrom: RecallScope?)
data class RecallDue(val target: RecallTarget, val dueAt: Long, val policy: EffectiveRecall)
data class RecallAlert(val key: String, val itemId: String, val dueAt: Long, val notifyAt: Long)

object RecallPolicies {
    fun scopes(pack: StudyPack): Set<RecallScope> = buildSet {
        listOf("QUIZ", "FLASHCARD", "NOTE", "SHEET", "QA").forEach { add(RecallScope(RecallScopeKind.TYPE, it)) }
        pack.subjects.forEach { add(RecallScope(RecallScopeKind.SUBJECT, it.id)) }
        pack.chapters.forEach { add(RecallScope(RecallScopeKind.UNIT, it.id)) }
        pack.quizzes.forEach { quiz -> add(RecallScope(RecallScopeKind.QUIZ, quiz.id)); quiz.questions.forEach { add(RecallScope(RecallScopeKind.QUESTION, it.id)) } }
        pack.decks.forEach { deck -> add(RecallScope(RecallScopeKind.DECK, deck.id)); deck.cards.forEach { add(RecallScope(RecallScopeKind.CARD, it.id)) } }
        pack.notes.forEach { add(RecallScope(RecallScopeKind.NOTE, it.id)) }
        pack.qaBanks.forEach { bank -> add(RecallScope(RecallScopeKind.QA_BANK, bank.id)); bank.questions.forEach { add(RecallScope(RecallScopeKind.QA_ITEM, it.id)) } }
    }
    fun reachable(pack: StudyPack): List<RecallPolicy> { val scopes = scopes(pack); return pack.recallPolicies.filter { it.scope in scopes } }

    fun validate(policies: List<RecallPolicy>) {
        require(policies.size <= 100_000 && policies.map { it.scope }.distinct().size == policies.size) { "Too many or duplicate recall policies" }
        policies.forEach { it.validate() }
    }
    fun save(policies: List<RecallPolicy>, next: RecallPolicy, expected: RecallPolicy?): List<RecallPolicy> {
        validate(policies); next.validate()
        require(policies.find { it.scope == next.scope } == expected) { "Recall settings changed; reopen them before saving" }
        val result = policies.filterNot { it.scope == next.scope } + next
        validate(result); return result
    }
    fun resolve(target: RecallTarget, policies: Map<RecallScope, RecallPolicy>, preferences: Preferences): EffectiveRecall {
        val typeEnabled = when (target.type) { "QUIZ" -> preferences.quizRevision; "FLASHCARD" -> preferences.flashcardRevision; "NOTE" -> preferences.noteRevision; "SHEET" -> preferences.sheetRevision; "QA" -> preferences.qaRevision; else -> false }
        var included = true; var paused = !preferences.revisionEnabled || !typeEnabled || target.archived
        var notifications = preferences.reminders; var recurrence = RecallRecurrence()
        var minute = preferences.reminderHour * 60 + preferences.reminderMinute; var snooze: Long? = null; var source: RecallScope? = null
        target.chain.forEach { scope -> policies[scope]?.let { policy ->
            policy.included?.let { included = it; source = scope }
            paused = paused || policy.paused
            policy.notifications?.let { notifications = it }
            policy.recurrence?.let { recurrence = it }
            policy.reminderMinute?.let { minute = it }
            policy.snoozedUntil?.let { snooze = maxOf(snooze ?: 0, it) }
        } }
        return EffectiveRecall(included && !paused, paused, notifications && preferences.reminders && !paused && included, recurrence, minute, snooze, source)
    }
    fun due(nativeDueAt: Long, lastReviewedAt: Long?, recurrence: RecallRecurrence, zone: ZoneId, relearning: Boolean = false): Long {
        recurrence.validate(); require(validTime(nativeDueAt) && (lastReviewedAt == null || validTime(lastReviewedAt)))
        if (lastReviewedAt == null || relearning || recurrence.mode == RecallMode.ADAPTIVE) return nativeDueAt
        val last = Instant.ofEpochMilli(lastReviewedAt).atZone(zone).toLocalDate()
        val next = when (recurrence.mode) {
            RecallMode.ADAPTIVE -> last // handled above
            RecallMode.FIXED -> last.plusDays(recurrence.intervalDays.toLong())
            RecallMode.WEEKDAYS -> (1L..7L).map { last.plusDays(it) }.first { it.dayOfWeek.value in recurrence.weekdays }
        }
        return next.atStartOfDay(zone).toInstant().toEpochMilli().coerceAtMost(MAX_EPOCH_MILLIS)
    }
    fun eligible(due: List<RecallDue>, scope: RecallScope?, now: Long): List<RecallDue> = due.asSequence()
        .filter { it.policy.included && !it.policy.paused && it.dueAt <= now && (scope == null || scope in it.target.chain) }
        .distinctBy { it.target.type to it.target.itemId }.sortedWith(compareBy<RecallDue> { it.dueAt }.thenBy { it.target.itemId }).toList()
    /** One digest can contain all returned candidates. Claims are persisted before posting. */
    fun notificationMinute(minute: Int, preferences: Preferences): Int =
        if (ReminderPolicy.quiet(minute / 60, preferences.quietStart, preferences.quietEnd)) preferences.quietEnd * 60 else minute
    fun alerts(due: List<RecallDue>, preferences: Preferences, now: Long, zone: ZoneId, claimed: Set<String>): List<RecallAlert> {
        if (!preferences.reminders || !preferences.revisionEnabled) return emptyList()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        if (ReminderPolicy.quiet(Instant.ofEpochMilli(now).atZone(zone).hour, preferences.quietStart, preferences.quietEnd)) return emptyList()
        return eligible(due, null, now).mapNotNull { entry ->
            val policy = entry.policy
            if (!policy.notifications || (policy.snoozedUntil ?: 0) > now) return@mapNotNull null
            val minute = notificationMinute(policy.reminderMinute, preferences)
            val time = today.atTime(minute / 60, minute % 60).atZone(zone)
            if (entry.dueAt > time.toInstant().toEpochMilli()) return@mapNotNull null
            val at = maxOf(time.toInstant().toEpochMilli(), policy.snoozedUntil ?: 0)
            val key = "${entry.target.type}:${entry.target.itemId}:${entry.dueAt}:$today"
            if (at > now || key in claimed) null else RecallAlert(key, entry.target.itemId, entry.dueAt, at)
        }
    }
}
