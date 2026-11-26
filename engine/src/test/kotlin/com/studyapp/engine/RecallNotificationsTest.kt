package com.studyapp.engine
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Test
import org.junit.Assert.*

class RecallNotificationsTest {
    private val zone = ZoneId.of("UTC")
    private val now = ZonedDateTime.of(2026, 11, 26, 19, 30, 0, 0, zone).toInstant().toEpochMilli()
    private val p = Preferences(reminders = true)
    private val target = RecallTarget("card", "FLASHCARD", "subject", null, "deck", RecallScopeKind.DECK, RecallScopeKind.CARD)
    private fun entry(due: Long = now - 86400000L, minute: Int = 19 * 60) = RecallDue(target, due, RecallPolicies.resolve(target, emptyMap(), p).copy(reminderMinute = minute))
    @Test fun overlappingScopesProduceOneDigestAndDurableClaimsMoveNextSlotToTomorrow() {
        val e = entry(); val plan = RecallNotifications.plan(listOf(e, e), p, now, zone, emptyMap())
        assertEquals(1, plan.notice!!.itemCount)
        val claims = plan.notice.keys.associateWith { now } + ("digest:test" to now)
        val after = RecallNotifications.plan(listOf(e), p, now + 1, zone, claims)
        assertNull(after.notice); assertTrue(after.nextAt!! > now + 12 * 3600000L)
    }
    @Test fun quietOvernightSlotMovesToMorningAndDoesNotKeepDeferringForever() {
        val morning = ZonedDateTime.of(2026, 11, 27, 7, 0, 0, 0, zone).toInstant().toEpochMilli()
        val late = entry(minute = 23 * 60)
        assertNotNull(RecallNotifications.plan(listOf(late), p, morning, zone, emptyMap()).notice)
        val night = morning - 3600000L
        val plan = RecallNotifications.plan(listOf(late), p, night, zone, emptyMap())
        assertNull(plan.notice); assertEquals(morning, plan.nextAt)
    }
    @Test fun newlyDueAfterTodaysClockWaitsForNextDayAndSnoozeDoesNotChangeQueueEligibility() {
        val e = entry(now - 1000)
        val plan = RecallNotifications.plan(listOf(e), p, now, zone, emptyMap())
        assertNull(plan.notice); assertEquals("2026-11-27T19:00Z[UTC]", java.time.Instant.ofEpochMilli(plan.nextAt!!).atZone(zone).toString())
        val snoozed = entry().copy(policy = entry().policy.copy(snoozedUntil = now + 60000))
        assertEquals(1, RecallPolicies.eligible(listOf(snoozed), null, now).size)
        assertNull(RecallNotifications.plan(listOf(snoozed), p, now, zone, emptyMap()).notice)
        assertEquals(now + 60000, RecallNotifications.plan(listOf(snoozed), p, now, zone, emptyMap()).nextAt)
    }
    @Test fun spacingDailyCapAndRestoreSuppressionDeferWithoutClaimingItems() {
        val e = entry()
        val spaced = RecallNotifications.plan(listOf(e), p, now, zone, mapOf("digest:a" to now - 1000))
        assertNull(spaced.notice); assertEquals(now - 1000 + RecallNotifications.MIN_SPACING, spaced.nextAt)
        val capped = RecallNotifications.plan(listOf(e), p, now, zone, (0..3).associate { "digest:$it" to now - (it + 1) * 3600000L })
        assertNull(capped.notice); assertTrue(capped.nextAt!! > now + 12 * 3600000L)
        assertNull(RecallNotifications.plan(listOf(e), p, now, zone, mapOf("restored:2026-11-26" to now)).notice)
    }
    @Test fun independentPlanningReminderCanRunWhileRecallPausedAndTogglesRemainHardGates() {
        val paused = p.copy(revisionEnabled = false)
        val plan = RecallNotifications.plan(emptyList(), paused, now, zone, emptyMap(), plannedTasks = 1)
        assertEquals(1, plan.notice!!.plannedCount); assertEquals(0, plan.notice.itemCount)
        assertNull(RecallNotifications.plan(emptyList(), paused.copy(planningReminders = false), now, zone, emptyMap(), plannedTasks = 1).notice)
        assertNull(RecallNotifications.plan(listOf(entry()), p.copy(reminders = false), now, zone, emptyMap()).nextAt)
        val limited = RecallNotifications.plan(listOf(entry()), p, now, zone, emptyMap(), reviewBudget = false)
        assertNull(limited.notice); assertTrue(limited.nextAt!! > now + 12 * 3600000L)
    }
}
