package com.studyapp.engine

/** Single-owner buffer; an old persistence acknowledgement cannot remove newer input. */
data class PendingAnswerEdit(val attemptId: String,val questionId: String,val answer: Answer,val at: Long,val sequence: Long)
class AnswerEdits {
    private var sequence=0L
    private val pending=linkedMapOf<Pair<String,String>,PendingAnswerEdit>()
    val size: Int get()=pending.size
    fun put(attempt: String,question: String,answer: Answer,at: Long) {
        require(validId(attempt) && validId(question) && validTime(at) && sequence<Long.MAX_VALUE)
        val key=attempt to question;require(key in pending || pending.size<2000)
        pending[key]=PendingAnswerEdit(attempt,question,answer,at,++sequence)
    }
    fun snapshot(attempt: String?=null)=pending.values.filter {attempt==null || it.attemptId==attempt}.toList()
    fun acknowledge(edit: PendingAnswerEdit){val key=edit.attemptId to edit.questionId;if(pending[key]?.sequence==edit.sequence)pending.remove(key)}
}
