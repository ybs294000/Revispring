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
    @Inject lateinit var features: com.studyapp.android.data.FeatureSettingsRepository
    @Inject lateinit var backupControl: com.studyapp.android.data.BackupControl
    @Inject lateinit var backupScheduler: com.studyapp.android.core.AutomaticBackupScheduler
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @OptIn(FlowPreview::class)
    override fun onCreate() {
        super.onCreate()
        reminders.channel()
        applicationScope.launch {
            runCatching { com.studyapp.android.data.ImageStorage(this@StudyApplication).recoverInterruptedPrintPins() }
                .onFailure { android.util.Log.w("StudyApp", "Could not release interrupted print pins; media remains protected") }
        }
        val library = repository.library.retryWhen { error, _ ->
            if (error is CancellationException) false else { android.util.Log.e("StudyApp", "Could not read reminder/session data", error); delay(30_000); true }
        }.shareIn(applicationScope, SharingStarted.Eagerly, 1)
        applicationScope.launch {
            library.map { it.study.sessions }.distinctUntilChanged().collect { sessions -> timers.reconcile(sessions) }
        }
        applicationScope.launch {
            combine(settings.preferences, library) { prefs, snapshot -> prefs to snapshot }
                .debounce(300).collect { (prefs, _) ->
                    try { reminders.reconcile(prefs, features) }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (error: Exception) { android.util.Log.e("StudyApp", "Could not refresh reminder schedule", error); reminders.schedule(prefs) }
                }
        }
        applicationScope.launch {
            backupControl.state.map { Triple(it.enabled, it.intervalHours, it.folder) }.distinctUntilChanged().catch { error ->
                android.util.Log.e("StudyApp", "Could not read automatic-backup configuration", error)
                emit(Triple<Boolean, Long, String?>(false, 24L, null))
            }.collect { (enabled, hours, folder) ->
                backupScheduler.schedule(enabled && folder?.let { backupControl.granted(it) } == true, hours)
            }
        }
    }
}
