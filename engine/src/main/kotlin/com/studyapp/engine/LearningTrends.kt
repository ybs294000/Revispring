package com.studyapp.engine

import java.time.LocalDate

/** Calendar-period evidence, with distinct denominators for objective and self-rated work. */
data class PracticePeriod(
    val first:LocalDate,val last:LocalDate,val answered:Int,val correct:Int,val skipped:Int,
    val reviews:Int,val recalled:Int,val written:Int,val focusMillis:Long,
) {
    val quizAccuracy:Double? get()=if(answered==0)null else correct.toDouble()/answered
    val selfRatedRecall:Double? get()=if(reviews==0)null else recalled.toDouble()/reviews
}
data class LearningTrend(val previous:PracticePeriod,val current:PracticePeriod) {
    val quizChangePoints:Double? get()=difference(current.quizAccuracy,previous.quizAccuracy)
    val recallChangePoints:Double? get()=difference(current.selfRatedRecall,previous.selfRatedRecall)
    val focusChangeMillis:Long get()=current.focusMillis-previous.focusMillis
    private fun difference(current:Double?,previous:Double?)=if(current==null || previous==null)null else (current-previous)*100
}
object LearningTrends {
    /** Includes today as a partial calendar day; absence of evidence never becomes 0% retention. */
    fun compare(days:List<ActivityDay>,window:Int=7):LearningTrend? {
        require(window in 1..30)
        if(days.size<window*2)return null
        val selected=days.takeLast(window*2)
        require(selected.zipWithNext().all {(a,b)->a.date.plusDays(1)==b.date}) {"Trend periods require consecutive calendar days"}
        require(selected.all {it.answered>=0 && it.correct in 0..it.answered && it.skipped>=0 && it.reviews>=0 && it.recalled in 0..it.reviews && it.written>=0 && it.focusMillis>=0}) {"Invalid activity evidence"}
        fun summarize(values:List<ActivityDay>)=PracticePeriod(values.first().date,values.last().date,values.sumOf {it.answered},values.sumOf {it.correct},values.sumOf {it.skipped},values.sumOf {it.reviews},values.sumOf {it.recalled},values.sumOf {it.written},values.sumOf {it.focusMillis})
        return LearningTrend(summarize(selected.take(window)),summarize(selected.takeLast(window)))
    }
}
