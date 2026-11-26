package com.studyapp.android.features.audio

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.studyapp.android.data.*
import com.studyapp.engine.*
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Serializable data class AudioCaptureDraft(val id: String=newId(),val subjectId: String,val unitId: String?=null,val title: String,val startedAt: Long=System.currentTimeMillis()) {
    fun validate() {require(validId(id) && validId(subjectId) && (unitId==null || validId(unitId)) && title.isNotBlank() && title.length<=300 && validTime(startedAt))}
}
data class AudioRecordingState(val active: Boolean=false,val busy: Boolean=false,val elapsedMs: Long=0,val error: String?=null,val drafts: List<AudioCaptureDraft> = emptyList(),val lastCreated: String?=null)
/** Finished files remain recoverable until database commit succeeds. A crash never clears saved notes. */
@Singleton class AudioRecorder @Inject constructor(@ApplicationContext private val context: Context,private val storage: AttachmentStorage,private val workspace: WorkspaceRepository,private val repository: StudyRepository) {
    val state=MutableStateFlow(AudioRecordingState())
    private val root=File(context.filesDir,"audio-capture")
    private fun folder(id: String): File {require(validId(id));return File(root,id).also {require(it.canonicalFile.parentFile==root.canonicalFile)}}
    internal fun stage(draft: AudioCaptureDraft): File {
        draft.validate();require(root.isDirectory || root.mkdirs());val folder=folder(draft.id);require(folder.mkdir())
        File(folder,"draft.json").outputStream().use {it.write(Portability.json.encodeToString(draft).toByteArray(Charsets.UTF_8));it.fd.sync()}
        return File(folder,"recording.m4a")
    }
    private fun metadata(id: String): AudioCaptureDraft {
        val file=File(folder(id),"draft.json");require(file.isFile && file.length() in 1..4096)
        return Portability.json.decodeFromString<AudioCaptureDraft>(file.readText(Charsets.UTF_8)).also {it.validate();require(it.id==id)}
    }
    fun start(subject: String,unit: String?) {
        if(state.value.active || state.value.busy)return
        if(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED) {state.update {it.copy(error="Microphone access is needed only for recording. You can still import and play audio.")};return}
        val draft=AudioCaptureDraft(subjectId=subject,unitId=unit,title="Recording ${java.time.LocalDateTime.now().withNano(0)}")
        state.update {it.copy(busy=true,error=null)}
        try {ContextCompat.startForegroundService(context,Intent(context,AudioRecordingService::class.java).putExtra("draft",Portability.json.encodeToString(draft)))}
        catch(_: Exception) {state.update {it.copy(active=false,busy=false,error="Recording could not start. Open the app and check microphone access.")}}
    }
    fun stop() {context.startService(Intent(context,AudioRecordingService::class.java).setAction(AudioRecordingService.STOP))}
    internal fun recording(elapsed: Long) {state.update {it.copy(active=true,busy=false,elapsedMs=elapsed,error=null)}}
    internal fun saving() {state.update {it.copy(active=false,busy=true)}}
    internal fun failed(message: String) {state.update {it.copy(active=false,busy=false,error=message)}}
    internal fun saved(id: String) {state.update {it.copy(active=false,busy=false,error=null,lastCreated=id)}}
    suspend fun refreshDrafts()=withContext(Dispatchers.IO) {
        val found=root.listFiles().orEmpty().filter {it.isDirectory && validId(it.name)}.mapNotNull {runCatching {metadata(it.name)}.getOrNull()}.sortedBy {it.startedAt}
        state.update {it.copy(drafts=found)}
    }
    internal suspend fun commit(id: String,subject: String?=null,unit: String?=null): String=withContext(Dispatchers.IO) {
        val draft=metadata(id);val file=File(folder(id),"recording.m4a");val job=currentCoroutineContext()
        require(file.isFile) {"No completed audio was found. Very short or interrupted recordings may be unrecoverable."}
        val asset=file.inputStream().use {storage.import(it,"${draft.title}.m4a",AttachmentKind.AUDIO){job.ensureActive()}}
        val old=repository.snapshot().workspace.audioNotes.find {it.id==draft.id}
        if(old!=null) require(old.assetId==asset.id) {"A different recording has the same identifier"}
        else workspace.addAudio(asset,AudioNote(draft.id,subject ?: draft.subjectId,if(subject==null)draft.unitId else unit,draft.title,asset.id))
        removeDraft(id);draft.id
    }
    suspend fun recover(id: String,subject: String,unit: String?) {
        check(!state.value.active && !state.value.busy);state.update {it.copy(busy=true,error=null)}
        try {saved(commit(id,subject,unit))}
        catch(cancelled: CancellationException){throw cancelled}
        catch(_: Exception){failed("This recording could not be recovered. It may not have finished writing audio. The draft has been kept.")}
        finally {state.update {it.copy(busy=false)};refreshDrafts()}
    }
    suspend fun discard(id: String) {
        check(!state.value.active && !state.value.busy) {"Wait until recording or recovery has finished"};removeDraft(id)
    }
    private suspend fun removeDraft(id: String)=withContext(Dispatchers.IO) {
        val target=folder(id);require(target.canonicalFile.parentFile==root.canonicalFile);require(!target.exists() || target.deleteRecursively())
        refreshDrafts()
    }
}
