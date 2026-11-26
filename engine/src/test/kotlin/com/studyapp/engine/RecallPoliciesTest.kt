package com.studyapp.engine

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class RecallPoliciesTest {
    private val subject = RecallScope(RecallScopeKind.SUBJECT, "subject")
    private val unit = RecallScope(RecallScopeKind.UNIT, "unit")
    private val deck = RecallScope(RecallScopeKind.DECK, "deck")
    private val card = RecallScope(RecallScopeKind.CARD, "card")
    private val target = RecallTarget("card", "FLASHCARD", "subject", "unit", "deck", RecallScopeKind.DECK, RecallScopeKind.CARD)
    private val p = Preferences(reminders = true)
    private fun resolve(vararg policies: RecallPolicy, preferences: Preferences = p, item: RecallTarget = target) = RecallPolicies.resolve(item, policies.associateBy { it.scope }, preferences)
    @Test fun inclusionCanOverrideButGlobalTypeArchiveAndAncestorPausesCannot() {
        val excluded = RecallPolicy(subject, included = false)
        val included = RecallPolicy(card, included = true)
        assertFalse(resolve(excluded).included); assertTrue(resolve(excluded, included).included)
        for (scope in listOf(subject, unit, deck, card)) assertFalse(resolve(excluded, included, RecallPolicy(scope, paused = true)).included)
        assertFalse(resolve(included, preferences = p.copy(revisionEnabled = false)).included)
        assertFalse(resolve(included, preferences = p.copy(flashcardRevision = false)).included)
        assertFalse(resolve(included, item = target.copy(archived = true)).notifications)
        assertFalse(resolve(RecallPolicy(card, notifications = true), preferences = p.copy(reminders = false)).notifications)
    }
    @Test fun independentNotificationAndRecurrenceOverridesInheritThroughHierarchy() {
        val parent = RecallPolicy(subject, recurrence = RecallRecurrence(RecallMode.FIXED, 3), notifications = false, reminderMinute = 480, snoozedUntil = 1000)
        val child = RecallPolicy(card, notifications = true, snoozedUntil = 500)
        val effective = resolve(parent, child)
        assertTrue(effective.included); assertTrue(effective.notifications)
        assertEquals(3, effective.recurrence.intervalDays); assertEquals(480, effective.reminderMinute)
        assertEquals(1000L, effective.snoozedUntil)
    }
    @Test fun fixedAndWeekdayIntervalsUseCalendarDaysAcrossDst() {
        val zone = ZoneId.of("America/New_York")
        val last = ZonedDateTime.of(2026, 3, 7, 12, 30, 0, 0, zone).toInstant().toEpochMilli()
        val fixed = RecallPolicies.due(last + 1000, last, RecallRecurrence(RecallMode.FIXED, 1), zone)
        assertEquals("2026-03-08T00:00-05:00[America/New_York]", java.time.Instant.ofEpochMilli(fixed).atZone(zone).toString())
        val weekdays = RecallPolicies.due(last, last, RecallRecurrence(RecallMode.WEEKDAYS, weekdays = setOf(1)), zone)
        assertEquals("2026-03-09", java.time.Instant.ofEpochMilli(weekdays).atZone(zone).toLocalDate().toString())
        assertEquals(last, RecallPolicies.due(last, null, RecallRecurrence(RecallMode.FIXED, 8), zone))
        assertEquals(last + 1000, RecallPolicies.due(last + 1000, last, RecallRecurrence(), zone))
    }
    @Test fun scopeUnionIsDeduplicatedAndNotificationClaimsQuietHoursSnoozeAreRespected() {
        val zone = ZoneId.of("UTC")
        val now = ZonedDateTime.of(2026, 11, 25, 19, 30, 0, 0, zone).toInstant().toEpochMilli()
        val effective = resolve()
        val due = RecallDue(target, now - 3600000, effective)
        assertEquals(1, RecallPolicies.eligible(listOf(due, due), subject, now).size)
        assertTrue(RecallPolicies.eligible(listOf(due), RecallScope(RecallScopeKind.UNIT, "other"), now).isEmpty())
        val alert = RecallPolicies.alerts(listOf(due, due), p, now, zone, emptySet()).single()
        assertTrue(RecallPolicies.alerts(listOf(due), p, now, zone, setOf(alert.key)).isEmpty())
        assertTrue(RecallPolicies.alerts(listOf(due.copy(policy = effective.copy(snoozedUntil = now + 1))), p, now, zone, emptySet()).isEmpty())
        assertTrue(RecallPolicies.alerts(listOf(due), p.copy(quietStart = 19, quietEnd = 20), now, zone, emptySet()).isEmpty())
        assertTrue(RecallPolicies.alerts(listOf(due.copy(policy = effective.copy(reminderMinute = 23 * 60))), p, now, zone, emptySet()).isEmpty())
    }
    @Test fun staleEditsAndDuplicatePoliciesCannotOverwriteNewerState() {
        val a = RecallPolicy(card)
        val saved = RecallPolicies.save(emptyList(), a, null)
        val b = a.copy(paused = true)
        assertEquals(listOf(b), RecallPolicies.save(saved, b, a))
        try { RecallPolicies.save(listOf(b), a, a); fail() } catch (_: IllegalArgumentException) { }
        try { RecallPolicies.validate(listOf(a, a)); fail() } catch (_: IllegalArgumentException) { }
        try { RecallRecurrence(RecallMode.WEEKDAYS).validate(); fail() } catch (_: IllegalArgumentException) { }
    }
    @Test fun fixedQueuesUseEffectiveDatesWithoutMutatingAdaptiveStateAndAgainStillRetries() {
        val zone = ZoneId.of("UTC")
        val last = ZonedDateTime.of(2026, 11, 25, 12, 0, 0, 0, zone).toInstant().toEpochMilli()
        val now = last + 2 * 86400000L
        val subjectModel = Subject("subject", "Cells")
        val deckModel = Deck("deck", "subject", "unit", "Cards", listOf(Flashcard("card", "Front", "Back")))
        val item = LearningCatalog.items(listOf(deckModel), emptyList(), emptyList()).single()
        val state = LearningState("card", "deck", LearningKind.FLASHCARD, last + 8 * 86400000L, 8, lastReviewedAt = last)
        val policy = RecallPolicy(subject, recurrence = RecallRecurrence(RecallMode.FIXED, 1))
        val context = RecallContext(listOf(policy), mapOf("deck" to "unit"))
        val queue = LearningPlanner.queue(listOf(subjectModel), listOf(item), listOf(state), emptyList(), emptyList(), p, now, zone, context, unit)
        assertEquals(listOf(state), queue.due); assertTrue(state.dueAt > now)
        assertTrue(LearningPlanner.queue(listOf(subjectModel), listOf(item), listOf(state), emptyList(), emptyList(), p, now, zone, context.copy(policies = listOf(policy.copy(paused = true)))).due.isEmpty())
        val next = LearningScheduler.rate(state, Rating.AGAIN, now)
        assertEquals(now + 600000L, context.due(target, next.dueAt, next.lastReviewedAt, p, zone, true))
        assertTrue(LearningPlanner.queue(listOf(subjectModel), listOf(item), listOf(next), emptyList(), emptyList(), p, now + 599999, zone, context).due.isEmpty())
        assertEquals(listOf(next), LearningPlanner.queue(listOf(subjectModel), listOf(item), listOf(next), emptyList(), emptyList(), p, now + 600000, zone, context).due)
    }
    @Test fun formatFiveRetainsScopedRecallAndPresetsButOlderPacksCannotClaimThem() {
        val source = Subject("subject", "Cells")
        val policy = RecallPolicy(subject, paused = true)
        val preset = ExamPreset("preset", "Exam", QuizConfig(totalSeconds = 900))
        val pack = StudyPack(subjects = listOf(source), recallPolicies = listOf(policy), examPresets = listOf(preset))
        assertEquals(pack, Portability.decode(Portability.encode(pack)))
        for (version in 1..4) try { Portability.validate(pack.copy(version = version)); fail() } catch (_: IllegalArgumentException) { }
        try { Portability.validate(pack.copy(recallPolicies = listOf(RecallPolicy(card)))); fail() } catch (_: IllegalArgumentException) { }
    }
}
