package com.studyapp.android

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.data.*
import com.studyapp.engine.*
import java.time.ZoneId
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class FeatureSettingsStorageTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private lateinit var db: StudyDatabase
    private lateinit var repository: StudyRepository
    private lateinit var content: ContentRepository
    private lateinit var features: FeatureSettingsRepository
    private val name = "features-${newId()}.db"
    private val subject = Subject("subject", "Biology")
    private val unit = Chapter("unit", subject.id, "Cells")
    private val deck = Deck("deck", subject.id, unit.id, "Recall", listOf(Flashcard("card", "Cell?", "A unit of life")))
    private fun open() {
        db = Room.databaseBuilder(context, StudyDatabase::class.java, name).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6).build()
        repository = StudyRepository(db); content = ContentRepository(db, repository); features = FeatureSettingsRepository(db, repository)
    }
    @Before fun setup() = runBlocking { open(); repository.save(subject); repository.save(unit); content.save(deck, 1000) }
    @After fun cleanup() { db.close(); context.deleteDatabase(name) }
    @Test fun inheritanceAndPresetsSurviveReopenAndExactBackupRoundTrip() = runBlocking {
        val parent = RecallPolicy(RecallScope(RecallScopeKind.SUBJECT, subject.id), included = false, recurrence = RecallRecurrence(RecallMode.FIXED, 3), notifications = false)
        val child = RecallPolicy(RecallScope(RecallScopeKind.CARD, "card"), included = true, reminderMinute = 480)
        features.savePolicy(parent, null, Preferences(), 2000); features.savePolicy(child, null, Preferences(), 2000)
        val preset = ExamPreset("preset", "Practice exam", QuizConfig(totalSeconds = 900))
        features.savePreset(preset, null)
        val original = repository.snapshot()
        assertEquals(1000L, original.learningStates.single().dueAt)
        db.close(); open(); assertEquals(original, repository.snapshot())
        val restored = Portability.decode(Portability.encode(original))
        db.clearAllTables(); repository.import(restored)
        assertEquals(original, repository.snapshot())
        val library = repository.library.first()
        val target = library.recallContext.target(library.study.items.single())
        val policy = library.recallContext.resolve(target, Preferences())
        assertTrue(policy.included); assertFalse(policy.notifications); assertEquals(3, policy.recurrence.intervalDays)
        assertEquals(listOf(preset), library.study.examPresets)
    }
    @Test fun pausesMovesAndResetPreserveProgressAndStaleEditsCannotOverwrite() = runBlocking {
        val policy = RecallPolicy(RecallScope(RecallScopeKind.CARD, "card"), paused = true)
        features.savePolicy(policy, null, Preferences(), 2000)
        val before = repository.snapshot().learningStates
        content.save(deck.copy(chapterId = null), 3000)
        assertEquals(before, repository.snapshot().learningStates)
        val changed = policy.copy(paused = false)
        features.savePolicy(changed, policy, Preferences(), 3000)
        try { features.savePolicy(policy, policy, Preferences(), 4000); fail() } catch (_: IllegalArgumentException) { }
        assertEquals(listOf(changed), repository.snapshot().recallPolicies)
        features.resetPolicy(changed)
        assertEquals(before, repository.snapshot().learningStates); assertTrue(repository.snapshot().recallPolicies.isEmpty())
    }
    @Test fun deletedContentPrunesItsPoliciesWithoutDeletingHistoryOrUnrelatedSettings() = runBlocking {
        val parent = RecallPolicy(RecallScope(RecallScopeKind.SUBJECT, subject.id), notifications = false)
        val child = RecallPolicy(RecallScope(RecallScopeKind.CARD, "card"), paused = true)
        val event = content.rate("card", Rating.GOOD, "", false, null, newId(), Preferences(), 2000)
        features.savePolicy(parent, null, Preferences()); features.savePolicy(child, null, Preferences())
        content.save(deck.copy(cards = emptyList()))
        assertEquals(listOf(parent), repository.snapshot().recallPolicies)
        repository.deleteSubject(subject.id)
        val pack = repository.snapshot(); Portability.validate(pack)
        assertTrue(pack.recallPolicies.isEmpty()); assertEquals(listOf(event), pack.learningEvents)
    }
    @Test fun invalidPolicyImportsAndDuplicatePresetsRollBackAndClaimsAreIdempotent() = runBlocking {
        val before = repository.snapshot()
        val bad = RecallPolicy(RecallScope(RecallScopeKind.CARD, "missing"), paused = true)
        try { repository.import(before.copy(recallPolicies = listOf(bad))); fail() } catch (_: IllegalArgumentException) { }
        assertEquals(before, repository.snapshot())
        val first = ExamPreset("first", "Exam", QuizConfig())
        features.savePreset(first, null)
        try { features.savePreset(ExamPreset("second", "Exam", QuizConfig()), null); fail() } catch (_: IllegalArgumentException) { }
        assertEquals(listOf(first), repository.snapshot().examPresets)
        assertTrue(db.featureSettingsDao().claim(RecallClaimRow("key", 1000)) != -1L)
        assertEquals(-1L, db.featureSettingsDao().claim(RecallClaimRow("key", 1001)))
        assertEquals(1, db.featureSettingsDao().claims(0).size)
    }
    @Test fun scheduledRatingUsesEffectiveFixedDueAndCannotBypassAParentPause() = runBlocking {
        val now = 1795600000000L
        val state = LearningState("card", deck.id, LearningKind.FLASHCARD, now + 8 * 86400000L, 8, lastReviewedAt = now - 3 * 86400000L)
        db.contentDao().put(LearningStateRow(state.itemId, state.sourceId, PayloadStorage.encode(db, state)))
        val policy = RecallPolicy(RecallScope(RecallScopeKind.SUBJECT, subject.id), recurrence = RecallRecurrence(RecallMode.FIXED, 1))
        features.savePolicy(policy, null, Preferences(), now)
        val event = content.rate("card", Rating.GOOD, "", true, state.dueAt, newId(), Preferences(), now, ZoneId.of("UTC"))
        val after = repository.snapshot().learningStates.single()
        assertTrue(after.dueAt > event.nextDueAt!!)
        assertEquals(1, repository.snapshot().learningEvents.size)
        val paused = policy.copy(paused = true); features.savePolicy(paused, policy, Preferences(), now)
        try { content.rate("card", Rating.GOOD, "", true, after.dueAt, newId(), Preferences(), now + 20 * 86400000L); fail() } catch (_: IllegalArgumentException) { }
        assertEquals(after, repository.snapshot().learningStates.single())
        assertEquals(1, repository.snapshot().learningEvents.size)
    }
    @Test fun concurrentReminderWorkersClaimOneDigestAndDeniedPermissionDoesNotConsumeIt() = runBlocking {
        val preferences = Preferences(reminders = true, reminderHour = 0, reminderMinute = 0, quietStart = 0, quietEnd = 0)
        assertNull(features.consumeNotice(preferences, false))
        assertTrue(db.featureSettingsDao().claims(0).isEmpty())
        val results = kotlinx.coroutines.coroutineScope {
            listOf(async(kotlinx.coroutines.Dispatchers.IO) { features.consumeNotice(preferences, true) }, async(kotlinx.coroutines.Dispatchers.IO) { features.consumeNotice(preferences, true) }).map { it.await() }
        }
        assertEquals(1, results.count { it != null })
        assertEquals(1, results.filterNotNull().single().itemCount)
        assertEquals(1, db.featureSettingsDao().claims(0).count { it.id.startsWith("digest:") })
        assertNull(features.consumeNotice(preferences, true))
        assertEquals(1000L, repository.snapshot().learningStates.single().dueAt)
    }
    @Test fun futurePlanRetainsBackgroundWakeupEvenWhenRecallIsPaused() = runBlocking {
        val zone = ZoneId.systemDefault(); val now = System.currentTimeMillis()
        val tomorrow = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(1)
        content.save(DailyPlan(tomorrow.toString(), listOf(PlanTask(title = "Read tomorrow"))))
        val p = Preferences(reminders = true, revisionEnabled = false, planningReminders = true, reminderHour = 10, reminderMinute = 15, quietStart = 0, quietEnd = 0)
        val plan = features.reminderPlan(p, now, zone)
        assertNull(plan.notice)
        assertEquals(tomorrow.atTime(10, 15).atZone(zone).toInstant().toEpochMilli(), plan.nextAt)
    }
}
