package com.studyapp.android.data

import androidx.room.withTransaction
import com.studyapp.engine.*
import javax.inject.Inject
import javax.inject.Singleton

@Singleton class FeatureSettingsRepository @Inject constructor(private val db: StudyDatabase, private val repository: StudyRepository) {
    private val dao get() = db.featureSettingsDao()
    private fun key(scope: RecallScope) = "${scope.kind}:${scope.id}"
    suspend fun savePolicy(next: RecallPolicy, expected: RecallPolicy?, preferences: Preferences, now: Long = System.currentTimeMillis()) = db.withTransaction {
        val pack = repository.snapshot()
        val policies = RecallPolicies.save(pack.recallPolicies, next, expected)
        Portability.validate(pack.copy(recallPolicies = policies))
        dao.put(RecallPolicyRow(key(next.scope), PayloadStorage.encode(db, next)))
        // Explicit inclusion/settings can activate existing never-scheduled content without
        // resetting a single existing interval, grade or historical event.
        val context = RecallContext.from(pack.copy(recallPolicies = policies))
        val archived = pack.subjects.filter { it.archived }.map { it.id }.toSet()
        val knownLearning = pack.learningStates.map { it.itemId }.toSet()
        LearningCatalog.items(pack.decks, pack.notes, pack.qaBanks).forEach { item ->
            val target = context.target(item, item.subjectId in archived)
            if (next.scope in target.chain && item.itemId !in knownLearning && context.resolve(target, preferences).included) {
                db.contentDao().put(LearningStateRow(item.itemId, item.sourceId, PayloadStorage.encode(db, LearningState(item.itemId, item.sourceId, item.kind, now))))
            }
        }
        val knownQuestions = pack.reviews.map { it.questionId }.toSet()
        pack.quizzes.forEach { quiz -> quiz.questions.forEach { question ->
            val target = context.target(quiz, question.id, quiz.subjectId in archived)
            if (next.scope in target.chain && question.id !in knownQuestions && context.resolve(target, preferences).included) {
                db.dao().put(ReviewRow(question.id, PayloadStorage.encode(db, ReviewState(question.id, quiz.id, now))))
            }
        } }
    }
    suspend fun resetPolicy(expected: RecallPolicy) = db.withTransaction {
        val current = repository.snapshot().recallPolicies.find { it.scope == expected.scope }
        require(current == expected) { "Recall settings changed; reopen them before resetting" }
        dao.deletePolicy(key(expected.scope))
    }
    suspend fun savePreset(next: ExamPreset, expected: ExamPreset?) = db.withTransaction {
        val saved = ExamPresets.save(repository.snapshot().examPresets, next, expected).single { it.id == next.id }
        dao.put(ExamPresetRow(saved.id, PayloadStorage.encode(db, saved)))
    }
    suspend fun deletePreset(expected: ExamPreset) = db.withTransaction {
        ExamPresets.remove(repository.snapshot().examPresets, expected)
        dao.deletePreset(expected.id)
    }
}
