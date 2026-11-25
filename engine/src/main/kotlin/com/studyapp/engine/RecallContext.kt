package com.studyapp.engine

/** Domain-only lookup shared by queue selection, grading guards and notification planning. */
data class RecallContext(val policies: List<RecallPolicy> = emptyList(), val unitBySource: Map<String, String?> = emptyMap()) {
    private val indexed by lazy(LazyThreadSafetyMode.PUBLICATION) { policies.associateBy { it.scope } }
    fun target(item: LearningSnapshot, archived: Boolean = false): RecallTarget {
        val source = when(item.kind) { LearningKind.FLASHCARD -> RecallScopeKind.DECK; LearningKind.NOTE, LearningKind.SHEET -> RecallScopeKind.NOTE; LearningKind.QA -> RecallScopeKind.QA_BANK }
        val kind = when(item.kind) { LearningKind.FLASHCARD -> RecallScopeKind.CARD; LearningKind.NOTE, LearningKind.SHEET -> RecallScopeKind.NOTE; LearningKind.QA -> RecallScopeKind.QA_ITEM }
        return RecallTarget(item.itemId, item.kind.name, item.subjectId, unitBySource[item.sourceId], item.sourceId, source, kind, archived)
    }
    fun target(quiz: Quiz, questionId: String, archived: Boolean = false) = RecallTarget(questionId, "QUIZ", quiz.subjectId, quiz.chapterId, quiz.id, RecallScopeKind.QUIZ, RecallScopeKind.QUESTION, archived)
    fun resolve(target: RecallTarget, p: Preferences) = RecallPolicies.resolve(target, indexed, p)
    fun due(target: RecallTarget, nativeDue: Long, last: Long?, p: Preferences, zone: java.time.ZoneId, relearning: Boolean = false) = RecallPolicies.due(nativeDue, last, resolve(target, p).recurrence, zone, relearning)
    companion object {
        fun from(pack: StudyPack) = RecallContext(pack.recallPolicies,
            (pack.decks.map { it.id to it.chapterId } + pack.notes.map { it.id to it.chapterId } + pack.qaBanks.map { it.id to it.chapterId }).toMap())
    }
}
