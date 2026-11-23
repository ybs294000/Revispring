package com.studyapp.android
import android.app.Application
import com.studyapp.android.core.ReminderScheduler
import com.studyapp.android.core.TimerScheduler
import com.studyapp.android.data.StudyRepository
import kotlinx.coroutines.flow.*
import com.studyapp.android.data.SettingsRepository
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.*
import javax.inject.Inject
@HiltAndroidApp class StudyApplication : Application() {
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var reminders: ReminderScheduler
    @Inject lateinit var timers: TimerScheduler
    @Inject lateinit var repository: StudyRepository
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    override fun onCreate() {
        super.onCreate()
        reminders.channel()
        applicationScope.launch {
            repository.library.map { it.study.sessions }.distinctUntilChanged().collect { sessions -> timers.reconcile(sessions) }
        }
        applicationScope.launch {
            var previous: com.studyapp.engine.Preferences? = null
            settings.preferences.collect { prefs ->
                val old = previous
                val changed = old == null || old.reminders != prefs.reminders || old.reminderHour != prefs.reminderHour || old.reminderMinute != prefs.reminderMinute || old.quietStart != prefs.quietStart || old.quietEnd != prefs.quietEnd || old.dueOnlyReminder != prefs.dueOnlyReminder || old.revisionEnabled != prefs.revisionEnabled
                if (changed) reminders.schedule(prefs, replace = old != null)
                previous = prefs
            }
        }
    }
}
