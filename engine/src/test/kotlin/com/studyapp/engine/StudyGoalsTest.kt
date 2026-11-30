package com.studyapp.engine

import java.time.*
import org.junit.Test
import org.junit.Assert.*
import kotlinx.serialization.encodeToString

class StudyGoalsTest {
    private val zone=ZoneId.of("UTC")
    private val now=Instant.parse("2026-11-29T12:00:00Z").toEpochMilli()
    private val item=LearningSnapshot("note","note","s",LearningKind.NOTE,"Recall","Question","Answer")
    private fun event(id:String,at:Long)=LearningEvent(id,item,rating=Rating.GOOD,at=at,nextDueAt=null,scheduled=false)
    @Test fun dailyAndWeeklyTargetsUseLocalDatesAndDoNotDoubleCountQuizLogs(){
        val monday=Instant.parse("2026-11-23T12:00:00Z").toEpochMilli()
        val pack=StudyPack(learningEvents=listOf(event("today",now-1000),event("week",monday),event("last-week",monday-86400000),event("future",now+1000)),reviewLogs=listOf(ReviewLog("duplicate","q",now-1000,Rating.GOOD,now+1000,"QUIZ")))
        val report=StudyGoalProgress.report(pack,Preferences(goals=StudyGoals(1,200,2)),now,zone)
        assertEquals(1L,report.daily.first().completed);assertTrue(report.daily.first().reached);assertEquals(2L,report.weekly.last().completed);assertTrue(report.weekly.last().reached);assertTrue(report.achievements.isEmpty())
        val local=StudyGoalProgress.report(pack,Preferences(),now,ZoneId.of("Pacific/Kiritimati"));assertEquals(1L,local.weekly.last().completed)
    }
    @Test fun achievementsAreOptionalDerivedEvidenceAndExcludeFutureActivity(){
        val future=StudyPack(learningEvents=listOf(event("future",now+1000)))
        assertTrue(StudyGoalProgress.report(future,Preferences(showAchievements=true),now,zone).achievements.none {it.earned})
        val events=(0 until 100).map {event("event-$it",now-it*1000)}
        val report=StudyGoalProgress.report(StudyPack(learningEvents=events),Preferences(showAchievements=true),now,zone)
        assertTrue(report.achievements.single {it.id=="first-study"}.earned);assertTrue(report.achievements.single {it.id=="hundred-reviews"}.earned);assertFalse(report.achievements.single {it.id=="ten-quizzes"}.earned)
    }
    @Test fun goalValidationAndPreferenceRoundTripAreAdditive(){
        for(goals in listOf(StudyGoals(dailyReviews=0),StudyGoals(dailyReviews=501),StudyGoals(weeklyFocusMinutes=0),StudyGoals(weeklyFocusMinutes=10081),StudyGoals(weeklyActiveDays=0),StudyGoals(weeklyActiveDays=8)))assertThrows(IllegalArgumentException::class.java){goals.validate()}
        val preferences=Preferences(goals=StudyGoals(45,500,5),showAchievements=true)
        assertEquals(preferences,Portability.json.decodeFromString<Preferences>(Portability.json.encodeToString(preferences)))
        assertEquals(StudyGoals(),Portability.json.decodeFromString<Preferences>("{}").goals)
    }
    @Test fun calendarKeepsLeapDaysPlansAndExamsWithoutInventingFutureActivity(){
        val subject=Subject("s","Science");val leap=YearMonth.of(2028,2)
        val exam=Examination("exam","Final","s","2028-02-29",milestones=listOf(ExamMilestone("milestone","Revise","2028-02-28")))
        val pack=StudyPack(subjects=listOf(subject),plans=listOf(DailyPlan("2028-02-29",listOf(PlanTask("task","Practice",done=true)))),workspace=StudyWorkspace(examinations=listOf(exam)))
        val days=StudyCalendar.month(pack,Preferences(),leap,now,zone)
        assertEquals(29,days.size);assertTrue(days.all {it.activity==null});assertEquals(listOf("Final"),days.last().exams);assertEquals(1,days.last().completedTasks);assertEquals(1,days[27].milestones.size)
        val archived=pack.copy(subjects=listOf(subject.copy(archived=true)))
        assertTrue(StudyCalendar.month(archived,Preferences(),leap,now,zone).all {it.exams.isEmpty() && it.milestones.isEmpty()})
    }
    @Test fun pastCalendarUsesTheSelectedMonthAndKeepsDeletedSourceHistory(){
        val at=Instant.parse("2026-10-01T10:00:00Z").toEpochMilli()
        val pack=StudyPack(learningEvents=listOf(event("old",at),event("today",now)))
        val days=StudyCalendar.month(pack,Preferences(),YearMonth.of(2026,10),now,zone)
        assertEquals(31,days.size);assertEquals(1,days.first().activity!!.reviews);assertEquals(1,days.sumOf {it.activity?.reviews ?: 0})
    }
}
