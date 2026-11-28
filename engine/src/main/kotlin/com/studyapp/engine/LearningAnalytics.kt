package com.studyapp.engine

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class ActivityDay(val date: LocalDate, val answered: Int, val correct: Int, val skipped: Int, val reviews: Int, val recalled: Int, val focusMillis: Long,val written: Int=0,val pendingWritten: Int=0,val assessedWritten: Int=0) {
    val active: Boolean get() = answered + skipped + reviews + written > 0 || focusMillis > 0
}
data class TopicPractice(val subjectId: String?, val unitId: String?, val title: String, val answered: Int, val correct: Int, val reviews: Int, val recalled: Int,val written: Int=0,val pendingWritten: Int=0,val assessedWritten: Int=0) {
    val evidence: Int get() = answered + reviews
    val quizAccuracy: Double? get() = if (answered == 0) null else correct.toDouble() / answered
    val selfReportedRecall: Double? get() = if (reviews == 0) null else recalled.toDouble() / reviews
    // This is a transparent practice indicator, never a probability of actual knowledge.
    val practiceIndicator: Double? get() = if (evidence == 0) null else (correct + recalled).toDouble() / evidence
}
data class ReviewForecast(val date: LocalDate, val items: Int)
data class LearningReport(val days: List<ActivityDay>, val topics: List<TopicPractice>, val units: List<TopicPractice>, val forecast: List<ReviewForecast>, val currentStreak: Int, val longestStreak: Int, val recommendations: List<String>,val trend:LearningTrend?=null)

/** Objective accuracy and self-rated recall remain separate; deleted content keeps historical evidence. */
object LearningAnalytics {
    private data class Evidence(val at: Long, val subject: String?, val unit: String?, val answered: Int = 0, val correct: Int = 0, val skipped: Int = 0, val reviews: Int = 0, val recalled: Int = 0,val written: Int=0,val pendingWritten: Int=0,val assessedWritten: Int=0)
    fun report(pack: StudyPack, preferences: Preferences, now: Long, zone: ZoneId, days: Int = 90): LearningReport {
        require(validTime(now) && days in 7..366)
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val first = today.minusDays(days.toLong() - 1)
        val from = first.atStartOfDay(zone).toInstant().toEpochMilli()
        val quizzes = pack.quizzes.associateBy { it.id }
        val questions = pack.quizzes.flatMap { q -> q.questions.map { it.id to q } }.toMap()
        val subjectNames = pack.subjects.associate { it.id to it.name }
        val unitNames = pack.chapters.associate { it.id to it.name }
        val units = (pack.decks.map { it.id to it.chapterId } + pack.notes.map { it.id to it.chapterId } + pack.qaBanks.map { it.id to it.chapterId }).toMap()
        val evidence = buildList {
            pack.attempts.filter { it.finishedAt?.let { at -> at in from..now } == true }.forEach { attempt ->
                val quiz = quizzes[attempt.quizId]
                val assessed=if(attempt.questions.any {it.type==QuestionType.DESCRIPTIVE})AssessmentHistory.grades(attempt,pack.workspace.assessments) else emptyMap()
                attempt.questions.forEach { question ->
                    val grade = assessed[question.id] ?: attempt.gradeSnapshots[question.id] ?: Grading.question(question,attempt.answers[question.id] ?: Answer(),attempt.config)
                    if(question.type==QuestionType.DESCRIPTIVE) add(Evidence(attempt.finishedAt!!,quiz?.subjectId,quiz?.chapterId,written=if(grade.skipped)0 else 1,pendingWritten=if(grade.pending)1 else 0,assessedWritten=if(grade.selfAssessed)1 else 0))
                    else add(Evidence(attempt.finishedAt!!,quiz?.subjectId,quiz?.chapterId,if (grade.skipped) 0 else 1,if (grade.correct) 1 else 0,if (grade.skipped) 1 else 0))
                }
            }
            pack.learningEvents.filter { it.at in from..now }.forEach { event -> add(Evidence(event.at,event.snapshot.subjectId,units[event.snapshot.sourceId],reviews=1,recalled=if (event.rating == Rating.AGAIN) 0 else 1)) }
            // QUIZ logs duplicate the same attempt evidence; only standalone revision ratings count here.
            pack.reviewLogs.filter { it.source == "REVISION" && it.at in from..now }.forEach { event ->
                val quiz = questions[event.questionId]
                add(Evidence(event.at,quiz?.subjectId,quiz?.chapterId,reviews=1,recalled=if (event.rating == Rating.AGAIN) 0 else 1))
            }
        }
        val byDay = evidence.groupBy { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() }
        val focus = focusDays(pack.sessions,first,today,zone,now)
        val activity = (0 until days).map { offset ->
            val date=first.plusDays(offset.toLong());val events=byDay[date].orEmpty()
            ActivityDay(date,events.sumOf { it.answered },events.sumOf { it.correct },events.sumOf { it.skipped },events.sumOf { it.reviews },events.sumOf { it.recalled },focus[date] ?: 0,events.sumOf {it.written},events.sumOf {it.pendingWritten},events.sumOf {it.assessedWritten})
        }
        fun topic(subject: String?, unit: String?, title: String, values: List<Evidence>) = TopicPractice(subject,unit,title,values.sumOf { it.answered },values.sumOf { it.correct },values.sumOf { it.reviews },values.sumOf { it.recalled },values.sumOf {it.written},values.sumOf {it.pendingWritten},values.sumOf {it.assessedWritten})
        val topics = evidence.groupBy { it.subject }.map { (id, values) -> topic(id,null,subjectNames[id] ?: "Deleted or unavailable subject",values) }.sortedBy { it.title.lowercase() }
        val topicUnits = evidence.filter { it.unit != null }.groupBy { it.subject to it.unit }.map { (key, values) -> topic(key.first,key.second,unitNames[key.second] ?: "Unavailable unit",values) }.sortedBy { it.title.lowercase() }
        val forecastCounts = RecallNotifications.entries(pack,preferences,zone).filter { it.policy.included }.groupingBy { entry -> maxOf(today,Instant.ofEpochMilli(entry.dueAt).atZone(zone).toLocalDate()) }.eachCount()
        val forecast = (0L..29).map { date -> val day=today.plusDays(date);ReviewForecast(day,forecastCounts[day] ?: 0) }
        var run=0;var longest=0
        activity.forEach { day -> run=if (day.active) run+1 else 0;longest=maxOf(longest,run) }
        val streakEnd=if (activity.last().active) activity.lastIndex else activity.lastIndex-1
        var streak=0;var index=streakEnd
        while (index>=0 && activity[index--].active) streak++
        val recommendations=buildList {
            if (forecast.first().items>0) add("Review ${forecast.first().items} due item(s); the daily limit still applies.")
            topics.filter { it.evidence>=5 && (it.practiceIndicator ?: 1.0)<0.6 && pack.subjects.any { s -> s.id==it.subjectId && !s.archived } }.sortedBy { it.practiceIndicator }.take(3).forEach { add("Revisit ${it.title}: recent practice suggests it needs attention (${it.evidence} observations).") }
            val pending=activity.sumOf {it.pendingWritten};if(pending>0)add("Self-assess $pending written response(s) against their models and rubrics.")
            if (evidence.isEmpty()) add("Complete a quiz or review to start building a practice history.")
            if (activity.takeLast(7).sumOf { it.focusMillis }==0L) add("Try a short focus session; reading time is not guessed from screen activity.")
        }
        return LearningReport(activity,topics,topicUnits,forecast,streak,longest,recommendations,LearningTrends.compare(activity))
    }
    private fun focusDays(sessions: List<StudySession>, first: LocalDate, last: LocalDate, zone: ZoneId, now: Long): Map<LocalDate,Long> {
        val from=first.atStartOfDay(zone).toInstant().toEpochMilli();val until=minOf(now,last.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
        val spans=sessions.filter { it.kind==SessionKind.FOCUS }.flatMap { original ->
            val session=SessionEngine.tick(original,now)
            (session.spans + listOfNotNull(session.runningSince?.let { SessionSpan(it,now.coerceAtLeast(it)) })).map { SessionSpan(maxOf(from,it.start),minOf(until,it.end)) }.filter { it.end>it.start }
        }.sortedBy { it.start }
        val merged=mutableListOf<SessionSpan>()
        spans.forEach { span -> val previous=merged.lastOrNull();if (previous!=null && span.start<=previous.end) merged[merged.lastIndex]=previous.copy(end=maxOf(previous.end,span.end)) else merged+=span }
        val totals=mutableMapOf<LocalDate,Long>()
        merged.forEach { span ->
            var cursor=span.start
            while (cursor<span.end) {
                val day=Instant.ofEpochMilli(cursor).atZone(zone).toLocalDate();val end=minOf(span.end,day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
                check(end>cursor);totals[day]=(totals[day] ?: 0)+(end-cursor);cursor=end
            }
        }
        return totals
    }
}
