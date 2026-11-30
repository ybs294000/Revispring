package com.studyapp.engine

import java.time.*
import kotlinx.serialization.Serializable

@Serializable data class StudyGoals(val dailyReviews:Int=20,val weeklyFocusMinutes:Int=300,val weeklyActiveDays:Int=4){
    fun validate(){require(dailyReviews in 1..500 && weeklyFocusMinutes in 1..10080 && weeklyActiveDays in 1..7){"Choose 1–500 reviews, 1–10,080 weekly focus minutes and 1–7 active days"}}
}
data class GoalProgress(val label:String,val completed:Long,val target:Long){val reached:Boolean get()=completed>=target}
data class StudyAchievement(val id:String,val title:String,val detail:String,val earned:Boolean)
data class GoalReport(val daily:List<GoalProgress>,val weekly:List<GoalProgress>,val achievements:List<StudyAchievement>)

/** Optional, descriptive progress. Goals never alter due dates or block study. */
object StudyGoalProgress {
    fun report(pack:StudyPack,preferences:Preferences,now:Long,zone:ZoneId):GoalReport {
        preferences.validate();require(validTime(now))
        val today=Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val monday=today.minusDays((today.dayOfWeek.value-1).toLong())
        val report=LearningAnalytics.report(pack,preferences,now,zone,90)
        val day=report.days.last();val week=report.days.filter {it.date>=monday}
        val daily=listOf(GoalProgress("Recall reviews today",day.reviews.toLong(),preferences.goals.dailyReviews.toLong()),GoalProgress("Focus minutes today",day.focusMillis/60000,preferences.dailyFocusMinutes.toLong()))
        val weekly=listOf(GoalProgress("Focus minutes this week",week.sumOf {it.focusMillis}/60000,preferences.goals.weeklyFocusMinutes.toLong()),GoalProgress("Active days this week",week.count {it.active}.toLong(),preferences.goals.weeklyActiveDays.toLong()))
        // These thresholds are derived from local evidence, not a claim about retention or mastery.
        val attempts=pack.attempts.count {it.finishedAt?.let {at->at<=now}==true}
        val reviews=pack.learningEvents.count {it.at<=now}+pack.reviewLogs.count {it.source=="REVISION" && it.at<=now}
        val achievements=if(!preferences.showAchievements)emptyList() else listOf(
            StudyAchievement("first-study","First step","Complete a quiz or record a recall review.",attempts+reviews>0),
            StudyAchievement("ten-quizzes","Ten quizzes","Finish ten quiz attempts.",attempts>=10),
            StudyAchievement("hundred-reviews","One hundred reviews","Record one hundred recall reviews.",reviews>=100),
            StudyAchievement("seven-day-streak","A steady week","Study on seven consecutive days within the last 90 days.",report.longestStreak>=7),
        )
        return GoalReport(daily,weekly,achievements)
    }
}

data class StudyCalendarDay(val date:LocalDate,val activity:ActivityDay?,val planned:Int,val completedTasks:Int,val exams:List<String>,val milestones:List<String>)
/** Calendar is an evidence/plan view. Future review counts are forecasts in Learning insights. */
object StudyCalendar {
    fun month(pack:StudyPack,preferences:Preferences,month:YearMonth,now:Long,zone:ZoneId):List<StudyCalendarDay>{
        require(validTime(now) && month.year in 1970..9998)
        val today=Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val first=month.atDay(1);val last=month.atEndOfMonth()
        val cutoff=minOf(today,last)
        val activity=if(first>today)emptyMap() else {
            val at=minOf(now,cutoff.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()-1)
            LearningAnalytics.report(pack,preferences,at,zone,maxOf(7,month.lengthOfMonth())).days.associateBy {it.date}
        }
        val plans=pack.plans.associateBy {it.date}
        val exams=pack.workspace.examinations.filter {!it.archived && pack.subjects.any {s->s.id==it.subjectId && !s.archived}}
        return (1..month.lengthOfMonth()).map {day->
            val date=month.atDay(day);val plan=plans[date.toString()]
            StudyCalendarDay(date,activity[date],plan?.tasks?.size ?: 0,plan?.tasks?.count {it.done} ?: 0,
                exams.filter {it.date==date.toString()}.map {it.title},
                exams.flatMap {exam->exam.milestones.filter {it.date==date.toString()}.map {"${exam.title}: ${it.title}${if(it.completed)" · done" else ""}"}})
        }
    }
}
