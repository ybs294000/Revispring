package com.studyapp.engine

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.Normalizer
import java.util.Locale
import kotlinx.serialization.Serializable

internal fun boundedDecimal(value: String): BigDecimal? {
    if(value.isBlank() || value.length>128)return null
    val decimal=value.trim().toBigDecimalOrNull() ?: return null
    return decimal.takeIf {it.precision()<=100 && it.scale() in -100..100}
}
@Serializable data class NumericalSpec(val expected: String,val absoluteTolerance: String="0",val relativeTolerancePercent: String="0") {
    fun validate() {
        require(boundedDecimal(expected)!=null) {"Enter a finite decimal answer"}
        require(boundedDecimal(absoluteTolerance)?.signum()?.let {it>=0}==true) {"Absolute tolerance must be nonnegative"}
        require(boundedDecimal(relativeTolerancePercent)?.let {it>=BigDecimal.ZERO && it<=BigDecimal(100)}==true) {"Relative tolerance must be 0–100 percent"}
    }
    fun accepts(text: String): Boolean {
        validate();val value=boundedDecimal(text) ?: return false;val target=boundedDecimal(expected)!!
        val tolerance=maxOf(boundedDecimal(absoluteTolerance)!!,target.abs().multiply(boundedDecimal(relativeTolerancePercent)!!).divide(BigDecimal(100)))
        return value.subtract(target).abs()<=tolerance
    }
}
@Serializable data class TextBlank(val id: String=newId(),val label: String="Answer",val accepted: List<String>,val caseSensitive: Boolean=false) {
    fun normalize(text: String): String {
        val value=Normalizer.normalize(text,Normalizer.Form.NFC).trim().replace(Regex("[\\p{Z}\\s]+")," ")
        return if(caseSensitive)value else value.lowercase(Locale.ROOT)
    }
    fun validate() {require(validId(id) && label.isNotBlank() && label.length<=100 && accepted.size in 1..100 && accepted.all {it.isNotBlank() && it.length<=1000});require(accepted.map(::normalize).distinct().size==accepted.size)}
    fun accepts(text: String)=normalize(text) in accepted.map(::normalize)
}
@Serializable data class MatchingSpec(val left: List<Option>,val right: List<Option>,val correct: Map<String,String>) {
    fun validate() {
        for(options in listOf(left,right))require(options.size in 2..12 && options.all {validId(it.id) && it.text.isNotBlank() && it.text.length<=20000} && options.map {it.id}.distinct().size==options.size)
        require(correct.keys==left.map {it.id}.toSet() && correct.values.all {id->right.any {it.id==id}}) {"Every left item needs a valid matching answer"}
    }
}
@Serializable enum class QuestionContextKind { PASSAGE, CASE_STUDY }
@Serializable data class QuestionContext(val id: String=newId(),val title: String,val text: String,val kind: QuestionContextKind=QuestionContextKind.PASSAGE) {
    fun validate(){require(validId(id) && title.isNotBlank() && title.length<=300 && text.isNotBlank() && text.length<=100000)}
}
@Serializable data class DescriptiveSpec(val modelAnswer: String,val rubric: List<String> = emptyList(),val minimumWords: Int=0,val maximumWords: Int=10000) {
    fun validate(){require(modelAnswer.isNotBlank() && modelAnswer.length<=40000 && rubric.size<=30 && rubric.all {it.isNotBlank() && it.length<=500} && minimumWords in 0..10000 && maximumWords in minimumWords..10000)}
}

/** Version-two rules; exact decimal comparisons and explicitly identified self-assessment. */
object AdvancedGrading {
    fun question(q: Question,a: Answer,config: QuizConfig): Grade {
        q.validate();config.validate();a.validateFor(q)
        val marking=q.marking ?: config.marking
        var skipped=false;var pending=false;var selfAssessed=false
        val credit=when(q.type) {
            QuestionType.NUMERICAL -> {skipped=a.text.isBlank();if(q.numerical!!.accepts(a.text))BigDecimal.ONE else BigDecimal.ZERO}
            QuestionType.FILL_BLANKS -> {
                skipped=a.blanks.values.all {it.isBlank()};val hits=q.blanks.count {it.accepts(a.blanks[it.id].orEmpty())}
                fraction(hits,q.blanks.size,config.partialCredit)
            }
            QuestionType.MATCHING -> {
                skipped=a.matches.isEmpty();val expected=q.matching!!.correct
                fraction(expected.count {(left,right)->a.matches[left]==right},expected.size,config.partialCredit)
            }
            QuestionType.ORDERING -> {
                skipped=a.order.isEmpty();fraction(q.correctOrder.indices.count {a.order.getOrNull(it)==q.correctOrder[it]},q.correctOrder.size,config.partialCredit)
            }
            QuestionType.DESCRIPTIVE -> {
                skipped=a.text.isBlank();pending=!skipped && a.selfMarkPermille==null;selfAssessed=!skipped && !pending
                BigDecimal(a.selfMarkPermille ?: 0).divide(BigDecimal(1000))
            }
            else -> error("This question uses the version-one choice policy")
        }
        var earned=when {skipped || pending->0L;credit.signum()==0->marking.wrong;else->credit.multiply(BigDecimal(marking.correct)).setScale(0,RoundingMode.HALF_UP).longValueExact()}
        if(!skipped && !pending && a.hinted && config.hints)earned-=marking.hintPenalty
        return Grade(earned,marking.correct,!skipped && !pending && credit.compareTo(BigDecimal.ONE)==0,skipped,pending,selfAssessed)
    }
    private fun fraction(hits: Int,count: Int,partial: Boolean): BigDecimal=when {hits==count->BigDecimal.ONE;!partial->BigDecimal.ZERO;else->BigDecimal(hits).divide(BigDecimal(count),12,RoundingMode.HALF_UP)}
}

@Serializable data class QuestionExtras(
    val numerical: NumericalSpec?=null,val blanks: List<TextBlank> = emptyList(),val matching: MatchingSpec?=null,
    val correctOrder: List<String> = emptyList(),val descriptive: DescriptiveSpec?=null,val context: QuestionContext?=null,
) {
    fun apply(q: Question)=q.copy(numerical=numerical,blanks=blanks,matching=matching,correctOrder=correctOrder,descriptive=descriptive,context=context)
    companion object {fun from(q: Question)=QuestionExtras(q.numerical,q.blanks,q.matching,q.correctOrder,q.descriptive,q.context)}
}
