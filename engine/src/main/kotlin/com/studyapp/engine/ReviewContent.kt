package com.studyapp.engine

/** Recall identity ignores option display order and collection titles. */
object ReviewContent {
    fun same(a: Question, b: Question): Boolean = canonical(a)==canonical(b)
    private fun canonical(q: Question)=q.copy(options=q.options.sortedBy {it.id},matching=q.matching?.let {it.copy(left=it.left.sortedBy {v->v.id},right=it.right.sortedBy {v->v.id})})
    fun same(a: LearningSnapshot, b: LearningSnapshot): Boolean = a.copy(title = "") == b.copy(title = "")
}
