package com.studyapp.engine

import java.time.*
import org.junit.Assert.*
import org.junit.Test

class LearningTrendsTest {
    private val first=LocalDate.of(2026,11,1)
    private fun days()=(0L..13).map {ActivityDay(first.plusDays(it),0,0,0,0,0,0)}
    @Test fun unequalSampleSizesUseSeparateDenominatorsAndPercentagePointChanges(){
        val input=days().mapIndexed {i,d->when(i){0->d.copy(answered=4,correct=3,reviews=10,recalled=2,focusMillis=60000);13->d.copy(answered=10,correct=5,reviews=2,recalled=2,focusMillis=180000,written=3);else->d}}
        val result=LearningTrends.compare(input)!!
        assertEquals(-25.0,result.quizChangePoints!!,0.000001);assertEquals(80.0,result.recallChangePoints!!,0.000001)
        assertEquals(120000L,result.focusChangeMillis);assertEquals(3,result.current.written)
        assertEquals(first.plusDays(6),result.previous.last);assertEquals(first.plusDays(7),result.current.first)
    }
    @Test fun emptyAndOneSidedEvidenceAreNotInventedZeroAccuracy(){
        val empty=LearningTrends.compare(days())!!;assertNull(empty.current.quizAccuracy);assertNull(empty.previous.selfRatedRecall);assertNull(empty.quizChangePoints)
        val one=LearningTrends.compare(days().dropLast(1)+days().last().copy(reviews=1,recalled=0,skipped=8,written=9))!!
        assertEquals(0.0,one.current.selfRatedRecall!!,0.0);assertNull(one.recallChangePoints);assertNull(one.current.quizAccuracy)
        assertNull(LearningTrends.compare(days().take(13)))
    }
    @Test fun duplicateMissingOrInvalidDaysRejectInsteadOfChangingTheWindow(){
        assertThrows(IllegalArgumentException::class.java){LearningTrends.compare(days().dropLast(1)+days()[12])}
        assertThrows(IllegalArgumentException::class.java){LearningTrends.compare(days().dropLast(1)+days().last().copy(date=first.plusDays(15)))}
        assertThrows(IllegalArgumentException::class.java){LearningTrends.compare(days().dropLast(1)+days().last().copy(answered=1,correct=2))}
    }
    @Test fun reportSplitsLocalWeekBoundariesFiltersFutureAndDoesNotDoubleCountQuizLogs(){
        val zone=ZoneId.of("America/New_York");val today=LocalDate.of(2026,11,8);val now=today.atTime(12,0).atZone(zone).toInstant().toEpochMilli()
        val q=Question("q","Q?",options=listOf(Option("a","A"),Option("b","B")),correctIds=setOf("a"))
        val quiz=Quiz("quiz","subject",title="Q",questions=listOf(q))
        fun attempt(at:Long,option:String)=QuizEngine.finish(QuizEngine.select(QuizEngine.start(quiz,now=at-10),option,at-5),at)
        val boundary=today.minusDays(6).atStartOfDay(zone).toInstant().toEpochMilli()
        val before=attempt(boundary-1,"a");val current=attempt(boundary,"b");val future=attempt(now+1000,"a")
        val day=LocalDate.of(2026,11,1);val start=day.atStartOfDay(zone).toInstant().toEpochMilli();val end=day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val focus=StudySession("focus",startedAt=start,targetMinutes=0,spans=listOf(SessionSpan(start,end)),runningSince=null,finishedAt=end)
        val pack=StudyPack(subjects=listOf(Subject("subject","S")),quizzes=listOf(quiz),attempts=listOf(before,current,future),reviewLogs=listOf(ReviewLog("log","q",boundary,Rating.GOOD,now+86400000,"QUIZ")),sessions=listOf(focus,focus.copy(id="overlap")))
        val result=LearningAnalytics.report(pack,Preferences(),now,zone).trend!!
        assertEquals(1,result.previous.answered);assertEquals(1,result.previous.correct);assertEquals(1,result.current.answered);assertEquals(0,result.current.correct)
        assertEquals(0,result.current.reviews);assertEquals(25*3600000L,result.previous.focusMillis);assertEquals(0,result.current.focusMillis)
        assertNull(LearningAnalytics.report(pack,Preferences(),now,zone,7).trend)
    }
}
