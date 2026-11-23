package com.studyapp.engine

import org.junit.Test
import org.junit.Assert.*
import java.time.ZoneId

class TimerAlertsTest {
    private val session = StudySession(id = "timer", startedAt = 1000, targetMinutes = 1)
    private val p = Preferences(timerNotifications = true, quietStart = 0, quietEnd = 0)
    private val utc = ZoneId.of("UTC")
    @Test fun deadlineSurvivesPauseAndResumeWithoutCountingPauseGap() {
        assertEquals(61000L, TimerAlerts.deadline(session))
        val paused = SessionEngine.pause(session, 21000)
        assertNull(TimerAlerts.deadline(paused))
        val resumed = SessionEngine.resume(paused, 101000)
        assertEquals(141000L, TimerAlerts.deadline(resumed))
        val finished = SessionEngine.tick(resumed, 200000)
        assertEquals(141000L, finished.timerCompletedAt); assertEquals(141000L, TimerAlerts.deadline(finished))
        finished.validate()
    }
    @Test fun manualFinishAndStopwatchNeverProduceCompletionAlerts() {
        assertNull(TimerAlerts.deadline(SessionEngine.finish(session, 10000)))
        assertNull(TimerAlerts.deadline(session.copy(targetMinutes = 0)))
    }
    @Test fun permissionSettingQuietHoursAndHandledFlagSuppressDelivery() {
        val done = SessionEngine.tick(session, 61000)
        assertTrue(TimerAlerts.shouldNotify(done, p, true, 61000, utc))
        assertFalse(TimerAlerts.shouldNotify(done, p.copy(timerNotifications = false), true, 61000, utc))
        assertFalse(TimerAlerts.shouldNotify(done, p, false, 61000, utc))
        assertFalse(TimerAlerts.shouldNotify(done, p.copy(quietStart = 23, quietEnd = 7), true, 61000, utc))
        assertFalse(TimerAlerts.shouldNotify(done.copy(completionHandled = true), p, true, 61000, utc))
        assertNull(TimerAlerts.deadline(done.copy(completionHandled = true)))
    }
    @Test fun delayedAlertsExpireAndFutureCompletionDoesNotNotify() {
        val done = SessionEngine.tick(session, 61000)
        assertFalse(TimerAlerts.shouldNotify(done, p, true, 60000, utc))
        assertFalse(TimerAlerts.shouldNotify(done, p, true, 61001 + 24 * 60 * 60000L, utc))
    }
    @Test fun markerCannotBeForgedOnAManualOrUnfinishedSession() {
        fun rejects(s: StudySession) { try { s.validate(); fail("Invalid completion") } catch (_: IllegalArgumentException) {} }
        rejects(session.copy(completionHandled = true))
        rejects(SessionEngine.finish(session, 10000).copy(timerCompletedAt = 10000))
    }
    @Test fun versionTwoBackupsUpgradeAndVersionThreePreservesReceipt() {
        val legacy = Portability.decode("""{"format":"studyapp","version":2,"sessions":[{"id":"timer","startedAt":1000,"targetMinutes":1}]}""")
        assertEquals(3, legacy.version); assertNull(legacy.sessions.single().timerCompletedAt)
        val done = SessionEngine.tick(session, 61000).copy(completionHandled = true)
        val pack = StudyPack(sessions = listOf(done), preferences = p)
        assertEquals(pack, Portability.decode(Portability.encode(pack)))
        try { Portability.validate(pack.copy(version = 2)); fail("Need v3") } catch (_: IllegalArgumentException) {}
    }
}
