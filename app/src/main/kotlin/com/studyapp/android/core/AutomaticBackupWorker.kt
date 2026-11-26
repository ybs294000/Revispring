package com.studyapp.android.core

import android.content.Context
import androidx.work.*
import com.studyapp.android.data.BackupControl
import com.studyapp.android.data.AutomaticBackups
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

@EntryPoint @InstallIn(SingletonComponent::class) interface BackupDependencies {
    fun control(): BackupControl
    fun billing(): com.studyapp.android.data.PlayBilling
    fun backups(): AutomaticBackups
}
@Singleton class AutomaticBackupScheduler @Inject constructor(@ApplicationContext private val context: Context) {
    fun schedule(enabled: Boolean, hours: Long) {
        val work = WorkManager.getInstance(context)
        if (!enabled) { work.cancelUniqueWork("automatic-study-backup"); return }
        require(hours in setOf(24L, 168L))
        val request = PeriodicWorkRequestBuilder<AutomaticBackupWorker>(hours, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).setRequiresStorageNotLow(true).build())
            .setInputData(workDataOf("automatic" to true))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES).build()
        work.enqueueUniquePeriodicWork("automatic-study-backup", ExistingPeriodicWorkPolicy.UPDATE, request)
    }
    fun now() {
        val request = OneTimeWorkRequestBuilder<AutomaticBackupWorker>().setInputData(workDataOf("automatic" to false)).build()
        WorkManager.getInstance(context).enqueueUniqueWork("manual-study-backup", ExistingWorkPolicy.KEEP, request)
    }
}
class AutomaticBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val deps = EntryPointAccessors.fromApplication(applicationContext, BackupDependencies::class.java)
        return try {
            deps.billing().restoreOfflineAccess()
            if (!deps.billing().state.value.unlocked) return Result.success()
            deps.backups().run(inputData.getBoolean("automatic", false)); Result.success()
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) {
            val state = deps.control().state.first()
            val granted = state.folder?.let { deps.control().granted(it) } == true
            deps.control().update { it.copy(enabled = it.enabled && granted, lastError = if (granted) "Backup could not finish. Check the folder and available space; previous verified backups are retained." else "Choose a backup folder again to restore access. Previous backup files are retained.") }
            if (granted && runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }
}
