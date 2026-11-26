package com.studyapp.android.core

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.*
import com.studyapp.android.MainActivity
import com.studyapp.android.R
import com.studyapp.android.data.SettingsRepository
import com.studyapp.android.data.StudyRepository
import com.studyapp.android.data.FeatureSettingsRepository
import com.studyapp.engine.Preferences
import com.studyapp.engine.ReminderPolicy
import com.studyapp.engine.RevisionPlanner
import com.studyapp.engine.LearningPlanner
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@EntryPoint @InstallIn(SingletonComponent::class) interface ReminderDependencies {
    fun settings(): SettingsRepository
    fun repository(): StudyRepository
    fun features(): FeatureSettingsRepository
    fun reminders(): ReminderScheduler
}
@Singleton class ReminderScheduler @Inject constructor(@dagger.hilt.android.qualifiers.ApplicationContext private val context: Context) {
    fun permitted(): Boolean = (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) && NotificationManagerCompat.from(context).areNotificationsEnabled()
    fun schedule(p: Preferences, replace: Boolean = true) = scheduleAt(p, System.currentTimeMillis() + ReminderPolicy.delayMillis(ZonedDateTime.now(), p), replace)
    fun scheduleAt(p: Preferences, nextAt: Long?, replace: Boolean = true, append: Boolean = false) {
        val work = WorkManager.getInstance(context)
        if (!p.reminders || nextAt == null) { work.cancelUniqueWork("study-reminder"); return }
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay((nextAt - System.currentTimeMillis()).coerceAtLeast(1000), TimeUnit.MILLISECONDS)
            .addTag("study-reminder").build()
        work.enqueueUniqueWork("study-reminder", if (append) ExistingWorkPolicy.APPEND_OR_REPLACE else if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP, request)
    }
    suspend fun reconcile(p: Preferences, features: FeatureSettingsRepository, append: Boolean = false) {
        val at = if (!p.reminders) null else if (!permitted()) System.currentTimeMillis() + ReminderPolicy.delayMillis(ZonedDateTime.now(), p) else features.reminderPlan(p).nextAt
        scheduleAt(p, at, append = append)
    }
    fun channel() {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("study", "Study reminders", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "Your scheduled study and revision reminders" })
    }
}
class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val deps = EntryPointAccessors.fromApplication(applicationContext, ReminderDependencies::class.java)
        val p = deps.settings().preferences.first()
        if (!p.reminders) return Result.success()
        val notice = deps.features().consumeNotice(p, deps.reminders().permitted())
        val latest = deps.settings().preferences.first()
        if (notice != null && latest.reminders && deps.reminders().permitted()) {
            val due = if (latest.revisionEnabled) notice.itemCount else 0
            val planned = if (latest.planningReminders) notice.plannedCount else 0
            val generic = notice.generic && latest.revisionEnabled && !latest.dueOnlyReminder
            if (due > 0 || planned > 0 || generic) {
                deps.reminders().channel()
                val intent = Intent(applicationContext, MainActivity::class.java).putExtra(if (due == 0 && planned > 0) "open_today" else "open_revision", true)
                val pending = PendingIntent.getActivity(applicationContext, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                val notification = NotificationCompat.Builder(applicationContext, "study").setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle("A little progress today")
                    .setContentText(when { due > 0 && planned > 0 -> "$due reviews and $planned planned tasks are ready."; due > 0 -> "$due items are ready for revision."; planned > 0 -> "$planned planned tasks are waiting."; else -> "Make time for a little study when you're ready." })
                    .setContentIntent(pending).setAutoCancel(true).build()
                try { NotificationManagerCompat.from(applicationContext).notify(1, notification) } catch (_: SecurityException) { /* A revoked permission consumes this delivery claim. */ }
            }
        }
        deps.reminders().reconcile(latest, deps.features(), append = true)
        return Result.success()
    }
}
