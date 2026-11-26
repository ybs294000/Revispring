package com.studyapp.engine

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.ZoneId
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.security.MessageDigest

@Serializable data class SyllabusTopic(val id: String = newId(), val title: String, val unitId: String? = null, val estimatedMinutes: Int = 60, val completedPercent: Int = 0, val priority: Int = 3) {
    fun validate() { require(validId(id) && title.isNotBlank() && title.length<=300 && (unitId==null || validId(unitId)) && estimatedMinutes in 1..100000 && completedPercent in 0..100 && priority in 1..5) { "Check syllabus title, estimate, progress and priority" } }
    val remainingMinutes: Int get() = (estimatedMinutes.toLong()*(100-completedPercent)+99).div(100).toInt()
}
@Serializable data class ExamMilestone(val id: String = newId(), val title: String, val date: String, val completed: Boolean = false) {
    fun validate() { require(validId(id) && title.isNotBlank() && title.length<=300); examDate(date) }
}
@Serializable data class Examination(val id: String = newId(), val title: String, val subjectId: String, val date: String, val startMinute: Int = 540, val topics: List<SyllabusTopic> = emptyList(), val milestones: List<ExamMilestone> = emptyList(), val archived: Boolean = false) {
    fun validate() {
        require(validId(id) && validId(subjectId) && title.isNotBlank() && title.length<=300 && startMinute in 0..1439 && topics.size<=1000 && milestones.size<=100)
        val day=examDate(date);require(topics.map { it.id }.distinct().size==topics.size && milestones.map { it.id }.distinct().size==milestones.size)
        topics.forEach { it.validate() };milestones.forEach { it.validate();require(examDate(it.date)<=day) { "Milestone must not follow the exam" } }
    }
    fun at(zone: ZoneId): Long = examDate(date).atTime(startMinute/60,startMinute%60).atZone(zone).toInstant().toEpochMilli()
}
fun examDate(text: String): LocalDate = LocalDate.parse(text).also { require(it.year in 1..9999 && it.toString()==text) { "Use a date in YYYY-MM-DD format" } }
data class ExamPlanEntry(val date: String, val topicId: String, val task: PlanTask)
data class ExamPlanProposal(val examId: String, val entries: List<ExamPlanEntry>, val unscheduledMinutes: Int, val freeMinutes: Int, val availableDays: Int) {
    val fits: Boolean get() = unscheduledMinutes==0
}
/** A proposal must be explicitly reviewed/applied; it never overwrites a user's existing plan. */
object ExaminationPlanner {
    fun daysUntil(exam: Examination, now: Long, zone: ZoneId): Long = ChronoUnit.DAYS.between(Instant.ofEpochMilli(now).atZone(zone).toLocalDate(),examDate(exam.date))
    fun taskId(exam: String, topic: String, date: String): String = "exam-"+MessageDigest.getInstance("SHA-256").digest("$exam:$topic:$date".toByteArray()).joinToString("") { "%02x".format(it) }
    fun propose(exam: Examination, subjectName: String, today: LocalDate, dailyMinutes: Int, weekdays: Set<Int>, existing: List<DailyPlan>, includeExamDay: Boolean = false): ExamPlanProposal {
        exam.validate();require(!exam.archived && subjectName.isNotBlank() && dailyMinutes in 1..480 && weekdays.isNotEmpty() && weekdays.all { it in 1..7 })
        val last=examDate(exam.date).let { if (includeExamDay) it else it.minusDays(1) }
        require(ChronoUnit.DAYS.between(today,last)<=366) { "Plan exams within the next year" }
        if (last<today) return ExamPlanProposal(exam.id,emptyList(),exam.topics.sumOf { it.remainingMinutes },0,0)
        val plans=existing.associateBy { it.date };require(plans.size==existing.size)
        existing.forEach { it.validate() }
        val dates=(0..ChronoUnit.DAYS.between(today,last)).map { today.plusDays(it) }.filter { it.dayOfWeek.value in weekdays }
        val work=exam.topics.sortedWith(compareByDescending<SyllabusTopic> { it.priority }.thenBy { it.title }.thenBy { it.id }).associateWith { topic ->
            val allocated=dates.sumOf { date -> plans[date.toString()]?.tasks.orEmpty().filter { !it.done && it.id==taskId(exam.id,topic.id,date.toString()) }.sumOf { it.minutes } }
            (topic.remainingMinutes-allocated).coerceAtLeast(0)
        }.toMutableMap()
        val entries=mutableListOf<ExamPlanEntry>();var freeTotal=0
        dates.forEach { date ->
            val old=plans[date.toString()];var budget=(dailyMinutes-old?.tasks.orEmpty().sumOf { it.minutes }).coerceAtLeast(0)
            freeTotal+=budget;var slots=100-old?.tasks.orEmpty().size
            work.keys.forEach { topic ->
                val id=taskId(exam.id,topic.id,date.toString())
                if (budget>0 && slots>0 && work.getValue(topic)>0 && old?.tasks.orEmpty().none { it.id==id }) {
                    val minutes=minOf(budget,work.getValue(topic));budget-=minutes;slots--;work[topic]=work.getValue(topic)-minutes
                    entries+=ExamPlanEntry(date.toString(),topic.id,PlanTask(id,"${exam.title}: ${topic.title}".take(500),exam.subjectId,subjectName,minutes))
                }
            }
        }
        return ExamPlanProposal(exam.id,entries,work.values.sum(),freeTotal,dates.size)
    }
    fun apply(proposal: ExamPlanProposal, expected: List<DailyPlan>, actual: List<DailyPlan>): List<DailyPlan> {
        val affected=proposal.entries.map { it.date }.toSet()
        require(expected.filter { it.date in affected }.associateBy { it.date }==actual.filter { it.date in affected }.associateBy { it.date }) { "Your plan changed. Generate a fresh proposal." }
        val next=actual.associateBy { it.date }.toMutableMap()
        proposal.entries.groupBy { it.date }.forEach { (date, entries) ->
            val old=next[date] ?: DailyPlan(date)
            require(entries.all { entry -> old.tasks.none { it.id==entry.task.id } }) { "This proposal has already been applied" }
            next[date]=old.copy(tasks=old.tasks+entries.map { it.task }).also { it.validate() }
        }
        return next.values.sortedBy { it.date }
    }
}
