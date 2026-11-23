package com.studyapp.android

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.*
import androidx.work.testing.TestListenableWorkerBuilder
import com.studyapp.android.core.*
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class TimerNotificationTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val deps get() = EntryPointAccessors.fromApplication(context, TestDependencies::class.java)
    private val timerDeps get() = EntryPointAccessors.fromApplication(context, TimerDependencies::class.java)
    private val manager get() = context.getSystemService(NotificationManager::class.java)
    @Before fun setup() = runBlocking {
        WorkManager.getInstance(context).cancelAllWorkByTag("session-timer").result.get()
        deps.database().clearAllTables(); manager.cancelAll()
        if (Build.VERSION.SDK_INT >= 33) InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        timerDeps.settings().update { Preferences(timerNotifications = true, quietStart = 0, quietEnd = 0) }
    }
    @After fun clean() = runBlocking {
        timerDeps.settings().update { Preferences() }; deps.database().clearAllTables()
        WorkManager.getInstance(context).cancelAllWorkByTag("session-timer").result.get(); manager.cancelAll()
    }
    private suspend fun worker(id: String, deadline: Long) = TestListenableWorkerBuilder<TimerCompletionWorker>(context)
        .setInputData(workDataOf("session" to id, "deadline" to deadline)).build().doWork()
    @Test fun backgroundWorkerPostsOnceAndTappingTargetsTheCompletedSession() = runBlocking {
        val now = System.currentTimeMillis()
        val session = deps.content().startSession(null, "Review cells", 1, SessionKind.FOCUS, now - 61000)
        worker(session.id, now - 1000)
        withTimeout(15000) { while (manager.activeNotifications.none { it.tag == "timer:${session.id}" }) delay(50) }
        val posted = manager.activeNotifications.single { it.tag == "timer:${session.id}" }
        assertEquals("Focus session complete", posted.notification.extras.getString(android.app.Notification.EXTRA_TITLE))
        assertTrue(deps.content().session(session.id)!!.completionHandled)
        worker(session.id, now - 1000)
        assertEquals(1, manager.activeNotifications.count { it.tag == "timer:${session.id}" })
        posted.notification.contentIntent.send()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        withTimeout(10000) {
            while (true) {
                var found = false
                instrumentation.runOnMainSync {
                    val resumed = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)
                    val activity = resumed.filterIsInstance<MainActivity>().firstOrNull { it.intent.getStringExtra("open_session") == session.id }
                    if (activity != null) { found = true; activity.finish() }
                }
                if (found) break
                delay(50)
            }
        }
    }
    @Test fun pausedAndManuallyFinishedSessionsDoNotNotify() = runBlocking {
        val now = System.currentTimeMillis()
        val s = deps.content().startSession(null, "Pause", 1, SessionKind.FOCUS, now - 10000)
        deps.content().changeSession(s.id, now) { SessionEngine.pause(it, now) }
        worker(s.id, s.startedAt + 60000)
        assertTrue(manager.activeNotifications.isEmpty())
        deps.content().changeSession(s.id, now + 1) { SessionEngine.finish(it, now + 1) }
        worker(s.id, s.startedAt + 60000)
        assertTrue(manager.activeNotifications.isEmpty())
    }
    @Test fun disabledAndQuietAlertsAreConsumedWithoutPostingOrReplay() = runBlocking {
        timerDeps.settings().update { it.copy(timerNotifications = false) }
        val now = System.currentTimeMillis()
        val s = deps.content().startSession(null, "Disabled", 1, SessionKind.FOCUS, now - 61000)
        worker(s.id, now - 1000)
        assertTrue(manager.activeNotifications.isEmpty()); assertTrue(deps.content().session(s.id)!!.completionHandled)
        val hour = java.time.ZonedDateTime.now().hour
        timerDeps.settings().update { it.copy(timerNotifications = true, quietStart = hour, quietEnd = (hour + 1) % 24) }
        worker(s.id, now - 1000)
        val next = deps.content().startSession(null, "Quiet break", 1, SessionKind.BREAK, now - 61000)
        worker(next.id, now - 1000)
        assertTrue(manager.activeNotifications.isEmpty()); assertTrue(deps.content().session(next.id)!!.completionHandled)
    }
    @Test fun earlyWorkerRetriesAndMalformedInputFailsSafely() = runBlocking {
        val now = System.currentTimeMillis()
        val s = deps.content().startSession(null, "Future", 1, SessionKind.FOCUS, now)
        assertEquals(ListenableWorker.Result.retry(), worker(s.id, now + 60000))
        assertNull(deps.content().session(s.id)!!.finishedAt)
        assertEquals(ListenableWorker.Result.failure(), worker("bad/id", -1))
        assertTrue(manager.activeNotifications.isEmpty())
    }
    @Test fun schedulerKeepsOneJobForAnUnchangedDeadlineAndCancelsOnPause() = runBlocking {
        val now = System.currentTimeMillis()
        val s = deps.content().startSession(null, "Scheduled", 1, SessionKind.FOCUS, now)
        val scheduler = TimerScheduler(context)
        scheduler.reconcile(listOf(s), now); scheduler.reconcile(listOf(s), now)
        val work = WorkManager.getInstance(context)
        val name = TimerScheduler.name(s.id, now + 60000)
        withTimeout(10000) { while (work.getWorkInfosForUniqueWork(name).get().isEmpty()) delay(25) }
        assertEquals(1, work.getWorkInfosForUniqueWork(name).get().size)
        assertNotNull(TimerAlarms.pending(context, s.id, now + 60000, android.app.PendingIntent.FLAG_NO_CREATE))
        val paused = deps.content().changeSession(s.id, now + 1) { SessionEngine.pause(it, now + 1) }
        scheduler.reconcile(listOf(paused), now + 1)
        withTimeout(10000) { while (work.getWorkInfosForUniqueWork(name).get().any { !it.state.isFinished }) delay(25) }
        assertTrue(work.getWorkInfosForUniqueWork(name).get().all { it.state.isFinished })
        assertNull(TimerAlarms.pending(context, s.id, now + 60000, android.app.PendingIntent.FLAG_NO_CREATE))
    }
    @Test fun staleAlarmBroadcastCompletesWithoutFinishingARunningTimer() = runBlocking {
        val now = System.currentTimeMillis()
        val s = deps.content().startSession(null, "Future alarm", 1, SessionKind.FOCUS, now)
        val delivered = CompletableDeferred<Unit>()
        val intent = android.content.Intent(context, TimerAlarmReceiver::class.java).putExtra("session", s.id).putExtra("deadline", now - 1000)
        context.sendOrderedBroadcast(intent, null, object : android.content.BroadcastReceiver() {
            override fun onReceive(context: Context, intent: android.content.Intent) { delivered.complete(Unit) }
        }, android.os.Handler(android.os.Looper.getMainLooper()), 0, null, null)
        withTimeout(10000) { delivered.await() }
        assertNull(deps.content().session(s.id)!!.finishedAt); assertTrue(manager.activeNotifications.isEmpty())
    }

}
