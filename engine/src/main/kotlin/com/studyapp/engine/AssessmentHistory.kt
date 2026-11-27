package com.studyapp.engine

import kotlinx.serialization.Serializable

fun validateQuestionContexts(questions: List<Question>) {
    require(questions.mapNotNull {it.context}.groupBy {it.id}.values.all {it.distinct().size==1}) {"Shared passages must have the same definition"}
}
fun Answer.validateFor(q: Question) {
    require(selfMarkPermille==null || (q.type==QuestionType.DESCRIPTIVE && selfMarkPermille in 0..1000 && text.isNotBlank())) {"Invalid self-assessment"}
    require(text.length<=if(q.type==QuestionType.NUMERICAL)128 else 20000)
    if(q.type.isChoice)require(text.isEmpty() && blanks.isEmpty() && matches.isEmpty() && order.isEmpty() && selfMarkPermille==null)
    else require(selected.isEmpty())
    if(q.type !in listOf(QuestionType.NUMERICAL,QuestionType.DESCRIPTIVE))require(text.isEmpty())
    if(q.type==QuestionType.FILL_BLANKS)require(q.blanks.map {it.id}.containsAll(blanks.keys) && blanks.values.all {it.length<=1000}) else require(blanks.isEmpty())
    if(q.type==QuestionType.MATCHING) {
        val spec=requireNotNull(q.matching)
        require(spec.left.map {it.id}.containsAll(matches.keys) && spec.right.map {it.id}.containsAll(matches.values)) {"Unknown matching item"}
    } else require(matches.isEmpty())
    if(q.type==QuestionType.ORDERING)require(order.isEmpty() || (order.size==q.options.size && order.toSet()==q.options.map {it.id}.toSet())) {"Order every item exactly once"} else require(order.isEmpty())
}

/** An appended assessment never rewrites the original finished attempt. */
@Serializable data class AssessmentRevision(
    val id: String=newId(),val attemptId: String,val questionId: String,val sequence: Int,
    val scorePermille: Int,val at: Long,val comment: String="",
) {
    fun validate() {require(validId(id) && validId(attemptId) && validId(questionId) && sequence in 1..10000 && scorePermille in 0..1000 && validTime(at) && comment.length<=5000)}
}
object AssessmentHistory {
    fun validate(revisions: List<AssessmentRevision>,attempts: List<Attempt>) {
        require(revisions.size<=50000 && revisions.map {it.id}.distinct().size==revisions.size)
        val known=attempts.associateBy {it.id}
        revisions.forEach {revision->
            revision.validate();val attempt=requireNotNull(known[revision.attemptId]) {"Assessment attempt is missing"}
            require(attempt.finishedAt!=null && revision.at>=attempt.finishedAt && attempt.questions.any {it.id==revision.questionId && it.type==QuestionType.DESCRIPTIVE} && attempt.answers[revision.questionId]?.text?.isNotBlank()==true) {"Assessment needs a finished descriptive response"}
        }
        revisions.groupBy {it.attemptId to it.questionId}.values.forEach {group->
            val ordered=group.sortedBy {it.sequence}
            require(ordered.map {it.sequence}==(1..ordered.size).toList() && ordered.zipWithNext().all {(a,b)->b.at>=a.at}) {"Assessment revisions must preserve their sequence"}
        }
    }
    fun answers(attempt: Attempt,revisions: List<AssessmentRevision>): Map<String,Answer> {
        val relevant=revisions.filter {it.attemptId==attempt.id};validate(relevant,listOf(attempt))
        val latest=relevant.groupBy {it.questionId}.mapValues {(_,values)->values.maxBy {it.sequence}}
        return attempt.answers.mapValues {(id,answer)->latest[id]?.let {answer.copy(selfMarkPermille=it.scorePermille)} ?: answer}
    }
    fun grades(attempt: Attempt,revisions: List<AssessmentRevision>): Map<String,Grade> {
        val answers=answers(attempt,revisions)
        return attempt.questions.associate {it.id to Grading.question(it,answers[it.id] ?: Answer(),attempt.config)}
    }
    fun result(attempt: Attempt,revisions: List<AssessmentRevision>): Result = Grading.calculate(attempt.copy(answers=answers(attempt,revisions),resultSnapshot=null,gradeSnapshots=emptyMap()))
}

/** Rubric self scores use the same one-per-mille precision as the stored history. */
object AssessmentScores {
    fun parsePercent(text: String): Int? {
        val value=boundedDecimal(text) ?: return null
        if(value<java.math.BigDecimal.ZERO || value>java.math.BigDecimal(100))return null
        return runCatching {value.movePointRight(1).intValueExact()}.getOrNull()
    }
    fun percent(score: Int): String {require(score in 0..1000);return java.math.BigDecimal.valueOf(score.toLong(),1).stripTrailingZeros().toPlainString()}
}
