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
    fun reminders(): ReminderScheduler
}
@Singleton class ReminderScheduler @Inject constructor(@dagger.hilt.android.qualifiers.ApplicationContext private val context: Context) {
    fun schedule(p: Preferences, replace: Boolean = true) {
        val work = WorkManager.getInstance(context)
        if (!p.reminders) { work.cancelUniqueWork("study-reminder"); return }
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(ReminderPolicy.delayMillis(ZonedDateTime.now(), p), TimeUnit.MILLISECONDS)
            .addTag("study-reminder").build()
        work.enqueueUniqueWork("study-reminder", if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP, request)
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
        val hour = ZonedDateTime.now().hour
        val library = deps.repository().library.first()
        val plan = RevisionPlanner.plan(library.subjects, library.quizzes, library.reviews, library.logs, p, System.currentTimeMillis(), java.time.ZoneId.systemDefault(), library.recallContext)
        val learning = LearningPlanner.queue(library.subjects, library.study.items, library.study.learningStates, library.study.learningEvents, library.logs, p, System.currentTimeMillis(), java.time.ZoneId.systemDefault(), library.recallContext)
        val due = if (learning.remaining == 0) 0 else plan.due.size + learning.due.size
        val activeSubjects = library.subjects.filter { !it.archived }.map { it.id }.toSet()
        val planned = if (p.planningReminders) library.study.plans.find { it.date == ZonedDateTime.now().toLocalDate().toString() }?.tasks?.count { !it.done && (it.subjectId == null || it.subjectId in activeSubjects) } ?: 0 else 0
        val permission = Build.VERSION.SDK_INT < 33 || applicationContext.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (ReminderPolicy.shouldNotify(p, hour, due, permission, planned)) {
            deps.reminders().channel()
            val intent = Intent(applicationContext, MainActivity::class.java).putExtra(if (due == 0 && planned > 0) "open_today" else "open_revision", true)
            val pending = PendingIntent.getActivity(applicationContext, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val notification = NotificationCompat.Builder(applicationContext, "study").setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("A little progress today")
                .setContentText(when { due > 0 && planned > 0 -> "$due reviews and $planned planned tasks are ready."; due > 0 -> "$due items are ready for revision."; planned > 0 -> "$planned planned tasks are waiting."; else -> "Make time for a little study when you're ready." })
                .setContentIntent(pending).setAutoCancel(true).build()
            try { NotificationManagerCompat.from(applicationContext).notify(1, notification) } catch (_: SecurityException) { /* Permission may be revoked between check and delivery. */ }
        }
        // Append a successor instead of replacing/cancelling this running worker.
        val next = OneTimeWorkRequestBuilder<ReminderWorker>().setInitialDelay(ReminderPolicy.delayMillis(ZonedDateTime.now(), p), TimeUnit.MILLISECONDS).build()
        WorkManager.getInstance(applicationContext).enqueueUniqueWork("study-reminder", ExistingWorkPolicy.APPEND_OR_REPLACE, next)
        return Result.success()
    }
}
