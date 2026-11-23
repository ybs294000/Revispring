package com.studyapp.engine

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Serializable enum class SessionKind { FOCUS, BREAK }
@Serializable data class SessionSpan(val start: Long, val end: Long)
@Serializable data class Reflection(val worked: String = "", val difficult: String = "", val nextStep: String = "", val feeling: Int = 3) {
    fun validate() { require(worked.length <= 4000 && difficult.length <= 4000 && nextStep.length <= 4000 && feeling in 1..5) { "Reflection is too long or has an invalid rating" } }
}
@Serializable data class StudySession(
    val id: String = newId(), val subjectId: String? = null, val subjectName: String = "General study", val goal: String = "",
    val kind: SessionKind = SessionKind.FOCUS, val targetMinutes: Int = 25, val startedAt: Long,
    val spans: List<SessionSpan> = emptyList(), val runningSince: Long? = startedAt, val finishedAt: Long? = null,
    val reflection: Reflection? = null,
    val timerCompletedAt: Long? = null, val completionHandled: Boolean = false,
) {
    fun validate() {
        require(validId(id) && (subjectId == null || validId(subjectId)) && subjectName.isNotBlank() && subjectName.length <= 300 && goal.length <= 1000)
        require(targetMinutes in 0..480 && startedAt in 0..253402300799000L && spans.size <= 1000)
        require(spans.all { it.start >= startedAt && it.end >= it.start && it.end <= 253402300799000L })
        require(spans.zipWithNext().all { (a,b) -> a.end <= b.start }) { "Study intervals overlap" }
        require(runningSince == null || (runningSince >= (spans.lastOrNull()?.end ?: startedAt) && runningSince <= 253402300799000L))
        require(targetMinutes == 0 || runningSince == null || validTime(runningSince + targetMinutes * 60_000L - spans.sumOf { it.end - it.start })) { "Timer deadline is outside the supported date range" }
        require(runningSince == null || spans.size < 1000) { "Too many running intervals" }
        require(finishedAt == null || (finishedAt <= 253402300799000L && runningSince == null && finishedAt >= (spans.lastOrNull()?.end ?: startedAt)))
        require(!completionHandled || timerCompletedAt != null) { "Only a timed completion can be handled" }
        require(timerCompletedAt == null || (targetMinutes > 0 && finishedAt == timerCompletedAt && spans.sumOf { it.end - it.start } == targetMinutes * 60_000L)) { "Invalid timer completion" }
        require(reflection == null || finishedAt != null) { "Finish the session before reflecting" }; reflection?.validate()
        require(targetMinutes == 0 || spans.sumOf { it.end - it.start } <= targetMinutes * 60_000L) { "Timed session exceeded its target" }
    }
}
object SessionEngine {
    fun elapsed(s: StudySession, now: Long): Long = s.spans.sumOf { it.end - it.start } + (s.runningSince?.let { (now - it).coerceAtLeast(0) } ?: 0)
    fun tick(s: StudySession, now: Long): StudySession {
        if (s.finishedAt != null || s.runningSince == null || s.targetMinutes == 0) return s
        val saved = s.spans.sumOf { it.end - it.start }
        val remaining = s.targetMinutes * 60_000L - saved
        if (now - s.runningSince < remaining) return s
        val end = s.runningSince + remaining
        return s.copy(spans = s.spans + SessionSpan(s.runningSince, end), runningSince = null, finishedAt = end, timerCompletedAt = end)
    }
    fun pause(s: StudySession, now: Long): StudySession {
        val current = tick(s, now)
        val since = current.runningSince ?: return current
        require(current.spans.size < 1000) { "Finish this session before starting another interval" }
        return current.copy(spans = current.spans + SessionSpan(since, maxOf(since, now)), runningSince = null)
    }
    fun resume(s: StudySession, now: Long): StudySession {
        if (s.finishedAt != null || s.runningSince != null) return s
        require(s.spans.size < 1000) { "Finish this session before starting another interval" }
        require(now >= (s.spans.lastOrNull()?.end ?: s.startedAt)) { "Device clock moved backwards" }
        return s.copy(runningSince = now)
    }
    fun finish(s: StudySession, now: Long): StudySession {
        val current = pause(s, now)
        return if (current.finishedAt != null) current else current.copy(finishedAt = maxOf(now, current.spans.lastOrNull()?.end ?: current.startedAt))
    }
    fun focusMillisOn(sessions: List<StudySession>, day: LocalDate, zone: ZoneId, now: Long): Long {
        val start = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val intervals = sessions.filter { it.kind == SessionKind.FOCUS }.flatMap { original ->
            val s = tick(original, now)
            val spans = s.spans + (s.runningSince?.let { listOf(SessionSpan(it, maxOf(it, now))) } ?: emptyList())
            spans.map { SessionSpan(maxOf(it.start, start), minOf(it.end, end, now)) }.filter { it.end > it.start }
        }.sortedBy { it.start }
        var total = 0L; var from = 0L; var to = 0L
        intervals.forEach { span ->
            if (span.start > to) { total += to - from; from = span.start; to = span.end }
            else to = maxOf(to, span.end)
        }
        return total + to - from
    }
    fun today(sessions: List<StudySession>, zone: ZoneId, now: Long): Long = focusMillisOn(sessions, Instant.ofEpochMilli(now).atZone(zone).toLocalDate(), zone, now)
}
