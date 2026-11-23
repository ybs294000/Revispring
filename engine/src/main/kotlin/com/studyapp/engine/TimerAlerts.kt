package com.studyapp.engine

import java.time.Instant
import java.time.ZoneId

object TimerAlerts {
    /** No work for a stopwatch, paused session, manual finish or consumed completion. */
    fun deadline(session: StudySession): Long? {
        if (session.completionHandled) return null
        session.timerCompletedAt?.let { return it }
        if (session.finishedAt != null || session.targetMinutes == 0) return null
        val since = session.runningSince ?: return null
        return since + session.targetMinutes * 60_000L - session.spans.sumOf { it.end - it.start }
    }
    fun shouldNotify(session: StudySession, p: Preferences, permission: Boolean, now: Long, zone: ZoneId): Boolean {
        if (!p.timerNotifications || !permission || session.timerCompletedAt == null || session.completionHandled) return false
        // Don't replay old pending alerts after a long-delayed job or a backup restore.
        if (now < session.timerCompletedAt || now - session.timerCompletedAt > 24 * 60 * 60_000L) return false
        val hour = Instant.ofEpochMilli(now).atZone(zone).hour
        val quiet = if (p.quietStart == p.quietEnd) false else if (p.quietStart < p.quietEnd) hour in p.quietStart until p.quietEnd else hour >= p.quietStart || hour < p.quietEnd
        return !quiet
    }
}
