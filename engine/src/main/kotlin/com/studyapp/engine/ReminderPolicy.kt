package com.studyapp.engine

import java.time.Duration
import java.time.ZonedDateTime

object ReminderPolicy {
    fun shouldNotify(p: Preferences, hour: Int, dueCount: Int, permission: Boolean, plannedTasks: Int = 0): Boolean =
        p.reminders && permission && !quiet(hour, p.quietStart, p.quietEnd) && (!p.dueOnlyReminder || (p.revisionEnabled && dueCount > 0) || (p.planningReminders && plannedTasks > 0))
    fun quiet(hour: Int, start: Int, end: Int): Boolean = when {
        start == end -> false
        start < end -> hour in start until end
        else -> hour >= start || hour < end
    }
    fun next(now: ZonedDateTime, p: Preferences): ZonedDateTime {
        p.validate()
        var target = now.withHour(p.reminderHour).withMinute(p.reminderMinute).withSecond(0).withNano(0)
        if (!target.isAfter(now)) target = target.plusDays(1)
        if (quiet(target.hour, p.quietStart, p.quietEnd)) {
            val crossesMidnight = p.quietStart > p.quietEnd
            if (crossesMidnight && target.hour >= p.quietStart) target = target.plusDays(1)
            target = target.withHour(p.quietEnd).withMinute(0).withSecond(0).withNano(0)
        }
        check(target.isAfter(now))
        return target
    }
    fun delayMillis(now: ZonedDateTime, p: Preferences): Long = Duration.between(now, next(now, p)).toMillis().coerceAtLeast(1000)
}
