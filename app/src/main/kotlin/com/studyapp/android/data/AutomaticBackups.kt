package com.studyapp.android.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.studyapp.engine.*
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Stage, write, independently read back, then prune only journalled app-owned backups. */
@Singleton class AutomaticBackups @Inject constructor(private val documents: BackupDocuments, private val control: BackupControl, private val repository: StudyRepository, private val settings: SettingsRepository, private val bundles: BundleFiles, private val checkpoint: com.studyapp.android.features.audio.AudioPlaybackStore?=null, private val workspace: WorkspaceRepository?=null) {
    private val mutex = Mutex()
    suspend fun run(automatic: Boolean): Boolean = mutex.withLock {
        val configuration = control.state.first()
        if (automatic && !configuration.enabled) return@withLock false
        val folder = requireNotNull(configuration.folder) { "Choose a backup folder first" }
        require(control.granted(folder)) { "Backup folder access was removed; choose it again" }
        val job = currentCoroutineContext()
        // These are exact URIs created by a previous interrupted run, never folder enumeration.
        configuration.pending.filter { it.folder == folder }.forEach { pending ->
            job.ensureActive()
            if (runCatching { documents.delete(Uri.parse(pending.uri)) }.getOrDefault(false)) control.update { it.copy(pending = it.pending.filterNot { item -> item.uri == pending.uri }) }
        }
        checkpoint?.read()?.let {state->state.trackIds.getOrNull(state.index)?.let {workspace?.recordPosition(it,state.positionMs)}}
        val pack = repository.snapshot(settings.preferences.first())
        val stage = bundles.export(pack) { job.ensureActive() }
        var document: Uri? = null; var verified = false
        try {
            val name = "Revispring-auto-${java.time.LocalDate.now()}-${UUID.randomUUID()}.study.zip"
            document = documents.create(folder, name)
            val uri = document.toString()
            control.update { it.copy(pending = it.pending + PendingBackup(folder, uri)) }
            documents.write(document).use { output -> stage.inputStream().use { input ->
                val buffer = ByteArray(32768)
                while (true) { job.ensureActive(); val n = input.read(buffer); if (n < 0) break; output.write(buffer, 0, n) }
            } }
            job.ensureActive()
            documents.read(document).use { input -> bundles.preview(input) { job.ensureActive() }.use { candidate ->
                require(candidate.pack == pack) { "Backup read-back differs from saved data" }
            } }
            job.ensureActive()
            val completed = ManagedBackup(folder, uri, System.currentTimeMillis())
            var prune = emptyList<String>()
            control.update { latest ->
                val all = latest.verified.filterNot { it.uri == uri } + completed
                if (latest.folder == folder) {
                    val old = latest.verified.filter { it.folder == folder }.map { VerifiedBackup(it.uri, it.at) }
                    prune = BackupRetention.afterVerified(old, VerifiedBackup(uri, completed.at), latest.keep).prune.map { it.uri }
                }
                latest.copy(verified = all, pending = latest.pending.filterNot { it.uri == uri }, lastSuccessAt = completed.at, lastFolder = folder, lastError = null)
            }
            verified = true
            var pendingPruning = false
            prune.forEach { old ->
                job.ensureActive()
                if (runCatching { documents.delete(Uri.parse(old)) }.getOrDefault(false)) control.update { it.copy(verified = it.verified.filterNot { record -> record.uri == old }) }
                else pendingPruning = true
            }
            if (pendingPruning) control.update { it.copy(lastError = "The new backup is verified; some older managed backups could not be removed.") }
            true
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) {
            control.update { it.copy(lastError = "Backup could not finish. Check folder access and available space; previous verified backups are retained.") }
            throw error
        } finally {
            stage.delete()
            if (!verified && document != null) {
                val uri = document
                withContext(NonCancellable) {
                    if (runCatching { documents.delete(uri) }.getOrDefault(false)) control.update { it.copy(pending = it.pending.filterNot { pending -> pending.uri == uri.toString() }) }
                }
            }
        }
    }
}
