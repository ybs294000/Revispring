package com.studyapp.android

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.testing.TestListenableWorkerBuilder
import com.studyapp.android.core.*
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class ReminderTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val deps get() = EntryPointAccessors.fromApplication(context, ReminderDependencies::class.java)
    @Before fun prepare() = runBlocking {
        EntryPointAccessors.fromApplication(context, TestDependencies::class.java).database().clearAllTables()
        deps.settings().update { Preferences(reminderHour = 0, reminderMinute = 0) }
    }
    @After fun clean() = runBlocking {
        deps.settings().update { Preferences() }
        context.getSystemService(NotificationManager::class.java).cancelAll()
    }
    @Test fun remindersPostWhenAllowedAndStaySilentWhenDisabled() = runBlocking {
        if (Build.VERSION.SDK_INT >= 33) InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        deps.reminders().channel()
        deps.settings().update { it.copy(reminders = true, dueOnlyReminder = false, quietStart = 0, quietEnd = 0) }
        TestListenableWorkerBuilder<ReminderWorker>(context).build().doWork()
        val manager = context.getSystemService(NotificationManager::class.java)
        withTimeout(5000) { while (manager.activeNotifications.none { it.id == 1 }) delay(50) }
        assertTrue(manager.activeNotifications.any { it.id == 1 })
        manager.cancelAll()
        withTimeout(5000) { while (manager.activeNotifications.isNotEmpty()) delay(50) }
        deps.settings().update { it.copy(reminders = false) }
        TestListenableWorkerBuilder<ReminderWorker>(context).build().doWork()
        assertTrue(manager.activeNotifications.isEmpty())
    }
    @Test fun dueOnlyReminderDoesNotPostWithoutDueQuestions() = runBlocking {
        if (Build.VERSION.SDK_INT >= 33) InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        val testDeps = EntryPointAccessors.fromApplication(context, TestDependencies::class.java)
        testDeps.database().clearAllTables()
        deps.settings().update { it.copy(reminders = true, dueOnlyReminder = true, quietStart = 0, quietEnd = 0) }
        TestListenableWorkerBuilder<ReminderWorker>(context).build().doWork()
        assertTrue(context.getSystemService(NotificationManager::class.java).activeNotifications.isEmpty())
    }
    @Test fun settingsRoundTripPreservesAllFields() = runBlocking {
        val value = Preferences(theme = ThemeMode.DARK, palette = ColorPalette.FOREST, reminders = false, revisionEnabled = false, dueOnlyReminder = false,
            reminderHour = 11, reminderMinute = 37, quietStart = 20, quietEnd = 8, dailyReviewLimit = 17,
            quizRevision = false, flashcardRevision = false, noteRevision = false, qaRevision = false, sheetRevision = false,
            reflections = false, focusMinutes = 42, breakMinutes = 11, dailyFocusMinutes = 123, shuffleCards = true, planningReminders = false, timerNotifications = true,
            defaults = QuizConfig(marking = Marking(4000, -1000, 500), partialCredit = true, hints = false, totalSeconds = 120, questionSeconds = 20, shuffleOptions = true, shuffleQuestions = true, immediateFeedback = true))
        deps.settings().update { value }
        assertEquals(value, deps.settings().preferences.first())
    }
    @Test fun unfinishedPlanCanNotifyWithRevisionDisabledAndRespectsItsToggle() = runBlocking {
        if (Build.VERSION.SDK_INT >= 33) InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        val testDeps = EntryPointAccessors.fromApplication(context, TestDependencies::class.java)
        testDeps.database().clearAllTables()
        val today = java.time.LocalDate.now().toString()
        testDeps.content().save(DailyPlan(today, listOf(PlanTask(title = "Read cells"))))
        deps.settings().update { Preferences(reminderHour = 0, reminderMinute = 0, reminders = true, revisionEnabled = false, dueOnlyReminder = true, planningReminders = true, quietStart = 0, quietEnd = 0) }
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.cancelAll()
        TestListenableWorkerBuilder<ReminderWorker>(context).build().doWork()
        withTimeout(5000) { while (manager.activeNotifications.none { it.id == 1 }) delay(50) }
        assertEquals("1 planned tasks are waiting.", manager.activeNotifications.single { it.id == 1 }.notification.extras.getString(android.app.Notification.EXTRA_TEXT))
        manager.cancelAll()
        withTimeout(5000) { while (manager.activeNotifications.isNotEmpty()) delay(50) }
        deps.settings().update { it.copy(planningReminders = false) }
        TestListenableWorkerBuilder<ReminderWorker>(context).build().doWork()
        assertTrue(manager.activeNotifications.isEmpty())
    }
    @Test fun scopedPauseSuppressesPostingAndResumePostsOnlyOneDigest() = runBlocking {
        if (Build.VERSION.SDK_INT >= 33) InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        val test = EntryPointAccessors.fromApplication(context, TestDependencies::class.java)
        val subject = Subject("reminder-subject", "Cells")
        test.repository().save(subject)
        test.content().save(Deck("reminder-deck", subject.id, title = "Cells", cards = listOf(Flashcard("reminder-card", "Cell?", "Life"))), System.currentTimeMillis() - 86400000L)
        val policy = RecallPolicy(RecallScope(RecallScopeKind.SUBJECT, subject.id), paused = true)
        val preferences = Preferences(reminders = true, reminderHour = 0, reminderMinute = 0, quietStart = 0, quietEnd = 0)
        deps.features().savePolicy(policy, null, preferences)
        deps.settings().update { preferences }
        val manager = context.getSystemService(NotificationManager::class.java); manager.cancelAll()
        TestListenableWorkerBuilder<ReminderWorker>(context).build().doWork()
        assertTrue(manager.activeNotifications.isEmpty())
        deps.features().savePolicy(policy.copy(paused = false), policy, preferences)
        TestListenableWorkerBuilder<ReminderWorker>(context).build().doWork()
        withTimeout(5000) { while (manager.activeNotifications.none { it.id == 1 }) delay(50) }
        assertEquals(1, manager.activeNotifications.count { it.id == 1 })
        manager.cancelAll(); withTimeout(5000) { while (manager.activeNotifications.isNotEmpty()) delay(50) }
        TestListenableWorkerBuilder<ReminderWorker>(context).build().doWork()
        assertTrue(manager.activeNotifications.isEmpty())
        assertEquals(1, test.database().featureSettingsDao().claims(0).count { it.id.startsWith("digest:") })
    }
}
