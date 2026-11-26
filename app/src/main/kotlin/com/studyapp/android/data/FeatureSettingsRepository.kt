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
        seed(pack.copy(recallPolicies = policies), next.scope, preferences, now)
    }
    suspend fun activateScope(scope: RecallScope, preferences: Preferences, now: Long = System.currentTimeMillis()) = db.withTransaction {
        val pack = repository.snapshot()
        require(scope in RecallPolicies.scopes(pack)) { "Recall scope no longer exists" }
        seed(pack, scope, preferences, now)
    }
    private suspend fun seed(pack: StudyPack, scope: RecallScope, preferences: Preferences, now: Long) {
        // Explicit inclusion/settings can activate existing never-scheduled content without
        // resetting a single existing interval, grade or historical event.
        val context = RecallContext.from(pack)
        val archived = pack.subjects.filter { it.archived }.map { it.id }.toSet()
        val knownLearning = pack.learningStates.map { it.itemId }.toSet()
        LearningCatalog.items(pack.decks, pack.notes, pack.qaBanks).forEach { item ->
            val target = context.target(item, item.subjectId in archived)
            if (scope in target.chain && item.itemId !in knownLearning && context.resolve(target, preferences).included) {
                db.contentDao().put(LearningStateRow(item.itemId, item.sourceId, PayloadStorage.encode(db, LearningState(item.itemId, item.sourceId, item.kind, now))))
            }
        }
        val knownQuestions = pack.reviews.map { it.questionId }.toSet()
        pack.quizzes.forEach { quiz -> quiz.questions.forEach { question ->
            val target = context.target(quiz, question.id, quiz.subjectId in archived)
            if (scope in target.chain && question.id !in knownQuestions && context.resolve(target, preferences).included) {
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

    private suspend fun noticePlan(pack: StudyPack, preferences: Preferences, now: Long, zone: java.time.ZoneId): RecallNoticePlan {
        val claims = dao.claims((now - 14 * 86400000L).coerceAtLeast(0)).associate { it.id to it.claimedAt }
        val day = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toString()
        val active = pack.subjects.filter { !it.archived }.map { it.id }.toSet()
        val planned = pack.plans.find { it.date == day }?.tasks?.count { !it.done && (it.subjectId == null || it.subjectId in active) } ?: 0
        val reviewed = LearningPlanner.reviewedToday(pack.learningEvents, now, zone) + RevisionPlanner.reviewedToday(pack.reviewLogs, now, zone)
        val result = RecallNotifications.plan(RecallNotifications.entries(pack, preferences, zone), preferences, now, zone, claims, planned, reviewed < preferences.dailyReviewLimit)
        val futurePlan = if (preferences.reminders && preferences.planningReminders) pack.plans.filter { it.date > day && it.tasks.any { task -> !task.done && (task.subjectId == null || task.subjectId in active) } }.minByOrNull { it.date } else null
        val futureAt = futurePlan?.let {
            val minute = RecallPolicies.notificationMinute(preferences.reminderHour * 60 + preferences.reminderMinute, preferences)
            java.time.LocalDate.parse(it.date).atTime(minute / 60, minute % 60).atZone(zone).toInstant().toEpochMilli()
        }
        return result.copy(nextAt = listOfNotNull(result.nextAt, futureAt).minOrNull())
    }
    suspend fun reminderPlan(preferences: Preferences, now: Long = System.currentTimeMillis(), zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): RecallNoticePlan = db.withTransaction {
        noticePlan(repository.snapshot(), preferences, now, zone)
    }
    suspend fun consumeNotice(preferences: Preferences, permission: Boolean, now: Long = System.currentTimeMillis(), zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): RecallNotice? = db.withTransaction {
        if (!permission) return@withTransaction null
        val notice = noticePlan(repository.snapshot(), preferences, now, zone).notice ?: return@withTransaction null
        notice.keys.forEach { require(dao.claim(RecallClaimRow(it, now)) != -1L) { "Reminder was already claimed" } }
        dao.claim(RecallClaimRow("digest:${java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()}:$now", now))
        dao.pruneClaims((now - 14 * 86400000L).coerceAtLeast(0))
        notice
    }
    suspend fun bulk(expected: List<CollectionVersion>, destination: CollectionDestination?, delete: Boolean) = db.withTransaction {
        val before = repository.snapshot()
        val after = BulkCollections.apply(before, expected, destination, delete)
        val keys = expected.map { it.key }.toSet()
        if (delete) {
            expected.forEach { version -> when (version.key.kind) {
                CollectionKind.QUIZ -> {
                    before.quizzes.single { it.id == version.key.id }.questions.forEach { db.dao().deleteReview(it.id) }
                    db.dao().deleteQuiz(version.key.id)
                }
                CollectionKind.DECK -> { db.contentDao().deleteSchedules(version.key.id); db.contentDao().deleteDeck(version.key.id) }
                CollectionKind.NOTE -> { db.contentDao().deleteSchedules(version.key.id); db.contentDao().deleteNote(version.key.id) }
                CollectionKind.QA -> { db.contentDao().deleteSchedules(version.key.id); db.contentDao().deleteQaBank(version.key.id) }
            } }
        } else {
            after.quizzes.filter { CollectionKey(CollectionKind.QUIZ, it.id) in keys }.forEach { db.dao().put(QuizRow(it.id, it.subjectId, PayloadStorage.encode(db, it))) }
            after.decks.filter { CollectionKey(CollectionKind.DECK, it.id) in keys }.forEach { db.contentDao().put(DeckRow(it.id, it.subjectId, PayloadStorage.encode(db, it))) }
            after.notes.filter { CollectionKey(CollectionKind.NOTE, it.id) in keys }.forEach { db.contentDao().put(NoteRow(it.id, it.subjectId, PayloadStorage.encode(db, it))) }
            after.qaBanks.filter { CollectionKey(CollectionKind.QA, it.id) in keys }.forEach { db.contentDao().put(QaBankRow(it.id, it.subjectId, PayloadStorage.encode(db, it))) }
        }
        FeatureSettingsStorage.prune(db, before.copy(quizzes = after.quizzes, decks = after.decks, notes = after.notes, qaBanks = after.qaBanks))
    }
}
