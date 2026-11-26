package com.studyapp.engine

import java.time.*
import org.junit.Test
import org.junit.Assert.*

class LearningAnalyticsTest {
    private val zone=ZoneId.of("UTC")
    private val now=Instant.parse("2026-11-26T12:00:00Z").toEpochMilli()
    private val subject=Subject("subject","Science")
    private val quiz=Quiz("quiz",subject.id,title="Test",questions=listOf(Question("q","Q?",options=listOf(Option("a","A"),Option("b","B")),correctIds=setOf("a"))))
    private fun pack()=StudyPack(subjects=listOf(subject),quizzes=listOf(quiz))
    @Test fun emptyHistoryHasNoInventedRetentionOrMastery() {
        val report=LearningAnalytics.report(pack(),Preferences(),now,zone)
        assertEquals(90,report.days.size);assertTrue(report.topics.isEmpty());assertEquals(0,report.currentStreak);assertEquals(30,report.forecast.size)
        assertTrue(report.recommendations.any { it.contains("start building") })
    }
    @Test fun quizAndSelfRatingsRemainSeparateAndQuizReviewLogsDoNotDoubleCount() {
        val start=QuizEngine.start(quiz,now=now-1000)
        val finished=QuizEngine.finish(QuizEngine.select(start,"a",now-900),now-800)
        val log=ReviewLog("duplicate","q",now-800,Rating.GOOD,now+86400000,"QUIZ")
        val item=LearningSnapshot("note","note",subject.id,LearningKind.NOTE,"Recall","Prompt","Answer")
        val event=LearningEvent("event",item,rating=Rating.AGAIN,at=now-500,nextDueAt=null,scheduled=false)
        val report=LearningAnalytics.report(pack().copy(attempts=listOf(finished),reviewLogs=listOf(log),learningEvents=listOf(event)),Preferences(),now,zone)
        val topic=report.topics.single();assertEquals(1,topic.answered);assertEquals(1,topic.reviews);assertEquals(1.0,topic.quizAccuracy!!,0.0);assertEquals(0.0,topic.selfReportedRecall!!,0.0);assertEquals(.5,topic.practiceIndicator!!,0.0)
        assertEquals(1,report.currentStreak);assertFalse(report.recommendations.any { it.startsWith("Revisit") })
    }
    @Test fun skippedAndFutureAttemptsAreNotCorrectAnswersAndDeletedHistoryIsRetained() {
        val skipped=QuizEngine.finish(QuizEngine.start(quiz,now=now-1000),now-500)
        val future=QuizEngine.finish(QuizEngine.start(quiz,now=now+1000),now+2000)
        val report=LearningAnalytics.report(StudyPack(attempts=listOf(skipped,future)),Preferences(),now,zone)
        assertEquals(1,report.days.last().skipped);assertEquals(0,report.days.last().answered);assertNull(report.topics.single().quizAccuracy);assertNull(report.topics.single().subjectId)
    }
    @Test fun focusUnionSplitsDstDaysAndBreaksNeverInflateStudyTime() {
        val dst=ZoneId.of("America/New_York");val day=LocalDate.of(2026,11,1)
        val start=day.atStartOfDay(dst).toInstant().toEpochMilli();val end=day.plusDays(1).atStartOfDay(dst).toInstant().toEpochMilli()
        val session=StudySession("focus",startedAt=start,targetMinutes=0,spans=listOf(SessionSpan(start,end)),runningSince=null,finishedAt=end)
        val duplicate=session.copy(id="duplicate");val breakTime=session.copy(id="break",kind=SessionKind.BREAK)
        val report=LearningAnalytics.report(StudyPack(sessions=listOf(session,duplicate,breakTime)),Preferences(),end+1000,dst)
        assertEquals(25*60*60*1000L,report.days.first { it.date==day }.focusMillis)
        assertEquals(1,report.currentStreak)
    }
    @Test fun forecastUsesInheritedPauseAndOverdueWorkIsBucketedToday() {
        val p=pack().copy(reviews=listOf(ReviewState("q","quiz",now-86400000)))
        assertEquals(1,LearningAnalytics.report(p,Preferences(),now,zone).forecast.first().items)
        val paused=p.copy(recallPolicies=listOf(RecallPolicy(RecallScope(RecallScopeKind.SUBJECT,subject.id),paused=true)))
        assertEquals(0,LearningAnalytics.report(paused,Preferences(),now,zone).forecast.sumOf { it.items })
        assertEquals(0,LearningAnalytics.report(p,Preferences(revisionEnabled=false),now,zone).forecast.sumOf { it.items })
    }
}
