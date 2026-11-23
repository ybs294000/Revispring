package com.studyapp.engine

/** Recall identity ignores option display order and collection titles. */
object ReviewContent {
    fun same(a: Question, b: Question): Boolean = a.copy(options = a.options.sortedBy { it.id }) == b.copy(options = b.options.sortedBy { it.id })
    fun same(a: LearningSnapshot, b: LearningSnapshot): Boolean = a.copy(title = "") == b.copy(title = "")
}
