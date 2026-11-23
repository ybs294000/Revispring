package com.studyapp.android.core

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import androidx.work.*
import com.studyapp.android.MainActivity
import com.studyapp.android.R
import com.studyapp.android.data.*
import com.studyapp.engine.*
import dagger.hilt.*
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit
import javax.inject.*

@EntryPoint @InstallIn(SingletonComponent::class) interface TimerDependencies {
    fun content(): ContentRepository
    fun settings(): SettingsRepository
    fun timers(): TimerScheduler
}

@Singleton class TimerScheduler @Inject constructor(@ApplicationContext private val context: Context) {
    private var planned = emptyMap<String, Long>()
    @Synchronized fun reconcile(sessions: List<StudySession>, now: Long = System.currentTimeMillis(), force: Boolean = false) {
        val work = WorkManager.getInstance(context)
        val next = sessions.mapNotNull { s -> TimerAlerts.deadline(s)?.let { s.id to it } }.toMap()
        planned.forEach { (id, deadline) ->
            if (next[id] != deadline) {
                TimerAlarms.cancel(context, id, deadline)
                if (sessions.find { it.id == id }?.completionHandled != true) work.cancelUniqueWork(name(id, deadline))
            }
        }
        next.forEach { (id, deadline) -> if (force || planned[id] != deadline) {
            TimerAlarms.schedule(context, id, deadline)
            val request = OneTimeWorkRequestBuilder<TimerCompletionWorker>()
                .setInputData(workDataOf("session" to id, "deadline" to deadline))
                .setInitialDelay((deadline - now).coerceAtLeast(0), TimeUnit.MILLISECONDS)
                .addTag("session-timer").build()
            // The deadline in the name prevents a stale pre-pause job from replacing a resumed one.
            work.enqueueUniqueWork(name(id, deadline), ExistingWorkPolicy.KEEP, request)
        } }
        planned = next
    }
    companion object { fun name(id: String, deadline: Long) = "timer:$id:$deadline" }
}

class TimerCompletionWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getString("session") ?: return Result.failure()
        val deadline = inputData.getLong("deadline", -1)
        if (!validId(id) || !validTime(deadline)) return Result.failure()
        return if (TimerDelivery(applicationContext).deliver(id, deadline)) Result.success() else Result.retry()
    }
}

/** Shared by the alarm receiver and the durable WorkManager recovery path. */
class TimerDelivery(private val context: Context) {
    suspend fun deliver(id: String, deadline: Long): Boolean {
        val deps = EntryPointAccessors.fromApplication(context, TimerDependencies::class.java)
        val p = deps.settings().preferences.first()
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("timers", "Timer completions", NotificationManager.IMPORTANCE_DEFAULT))
        val permission = (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled() && manager.getNotificationChannel("timers").importance != NotificationManager.IMPORTANCE_NONE
        val now = System.currentTimeMillis()
        val current = deps.content().session(id)
        if (current != null && TimerAlerts.deadline(current) == deadline && now < deadline) return false
        val session = deps.content().consumeTimerCompletion(id, deadline, p, permission, now) ?: return true
        val intent = Intent(context, MainActivity::class.java).setData("studyapp:session/${session.id}".toUri()).putExtra("open_session", session.id)
        val pending = PendingIntent.getActivity(context, session.id.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = NotificationCompat.Builder(context, "timers").setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(if (session.kind == SessionKind.FOCUS) "Focus session complete" else "Break complete")
            .setContentText(session.goal.ifBlank { session.subjectName })
            .setContentIntent(pending).setOnlyAlertOnce(true).setAutoCancel(true).build()
        try { NotificationManagerCompat.from(context).notify("timer:$id", 2, notification) } catch (_: SecurityException) { /* Permission may change after the claim. */ }
        return true
    }
}
