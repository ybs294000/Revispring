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
        val value = Preferences(theme = ThemeMode.DARK, reminders = false, revisionEnabled = false, dueOnlyReminder = false,
            reminderHour = 11, reminderMinute = 37, quietStart = 20, quietEnd = 8, dailyReviewLimit = 17,
            defaults = QuizConfig(marking = Marking(4000, -1000, 500), partialCredit = true, hints = false, totalSeconds = 120, questionSeconds = 20, shuffleOptions = true, shuffleQuestions = true, immediateFeedback = true))
        deps.settings().update { value }
        assertEquals(value, deps.settings().preferences.first())
    }
}
