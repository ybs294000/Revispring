package com.studyapp.android.features.audio

import android.content.ComponentName
import android.content.Context
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.*
import androidx.core.content.ContextCompat
import com.google.common.util.concurrent.ListenableFuture
import com.studyapp.engine.*
import com.studyapp.android.data.*
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal suspend fun <T> ListenableFuture<T>.awaitResult(context: Context): T=suspendCancellableCoroutine { continuation ->
    addListener({ try {val result=get();if(continuation.isActive)continuation.resume(result)}catch(error: Exception){if(continuation.isActive)continuation.resumeWithException(error.cause ?: error)} },ContextCompat.getMainExecutor(context))
    continuation.invokeOnCancellation {cancel(false)}
}
data class AudioTransport(val connected: Boolean=false,val title: String="",val trackId: String?=null,val position: Long=0,val duration: Long=0,val playing: Boolean=false,val speed: Float=1f,val repeat: Int=Player.REPEAT_MODE_OFF,val canPrevious: Boolean=false,val canNext: Boolean=false,val error: String?=null)
@androidx.annotation.OptIn(markerClass=[UnstableApi::class]) @Singleton class AudioPlayback @Inject constructor(@ApplicationContext private val context: Context,private val repository: StudyRepository,private val checkpoint: AudioPlaybackStore,private val resolver: AudioMediaResolver,private val workspace: WorkspaceRepository) {
    val state=MutableStateFlow(AudioTransport())
    private val mutex=Mutex();private var controller: MediaController?=null
    private var polling: Job?=null
    suspend fun connect(): MediaController=withContext(Dispatchers.Main.immediate) { mutex.withLock {
        controller?.takeIf { it.isConnected } ?: MediaController.Builder(context,SessionToken(context,ComponentName(context,AudioPlaybackService::class.java))).buildAsync().awaitResult(context).also { client ->
            controller=client;polling?.cancel();polling=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate).launch {
                while(isActive && client.isConnected) { refresh(client);delay(500) }
            }
        }
    } }
    private fun refresh(client: MediaController) {
        state.value=AudioTransport(true,client.currentMediaItem?.mediaMetadata?.title?.toString().orEmpty(),client.currentMediaItem?.mediaId,client.currentPosition.coerceAtLeast(0),client.duration.takeIf {it!=C.TIME_UNSET}?.coerceAtLeast(0) ?: 0,client.isPlaying,client.playbackParameters.speed,client.repeatMode,client.hasPreviousMediaItem(),client.hasNextMediaItem(),client.playerError?.let {"Audio could not play (${it.errorCodeName}). Restore the original file or try another recording."})
    }
    suspend fun play(ids: List<String>,index: Int=0,playlist: String?=null) = withContext(Dispatchers.Main.immediate) {
        val client=connect();val queue=withContext(Dispatchers.IO) {
            val pack=repository.snapshot();val tracks=pack.workspace.audioNotes.associateBy { it.id };val assets=pack.workspace.attachments.associateBy { it.id }
            val saved=AudioQueue.reconcile(checkpoint.read(),tracks,assets)
            if(saved.trackIds==ids && saved.index==index) saved else AudioQueue.start(ids,tracks,assets,index,playlist).copy(speed=saved.speed,repeat=saved.repeat)
        }
        withContext(Dispatchers.IO) {resolver.resolve(queue.trackIds.map {MediaItem.Builder().setMediaId(it).build()})}
        checkpoint.resumeLibraryWrites()
        client.setMediaItems(queue.trackIds.map {MediaItem.Builder().setMediaId(it).build()},queue.index,queue.positionMs)
        client.setPlaybackSpeed(queue.speed);client.repeatMode=when(queue.repeat){AudioRepeat.ONE->Player.REPEAT_MODE_ONE;AudioRepeat.ALL->Player.REPEAT_MODE_ALL;else->Player.REPEAT_MODE_OFF}
        client.prepare();client.play()
    }
    /** Excerpts do not replace the resumable library queue; both URI and clip resolve from saved content. */
    suspend fun playCue(cueId: String) = withContext(Dispatchers.Main.immediate) {
        require(AudioCards.isCue(cueId))
        val client=connect()
        withContext(Dispatchers.IO) {resolver.resolve(listOf(MediaItem.Builder().setMediaId(cueId).build()))}
        if(client.mediaItemCount>0 && !AudioCards.isCue(client.currentMediaItem?.mediaId)) {
            val saved=AudioPlaybackState(trackIds=(0 until client.mediaItemCount).map {client.getMediaItemAt(it).mediaId},index=client.currentMediaItemIndex.coerceAtLeast(0),positionMs=client.currentPosition.coerceAtLeast(0),speed=client.playbackParameters.speed,repeat=when(client.repeatMode){Player.REPEAT_MODE_ONE->AudioRepeat.ONE;Player.REPEAT_MODE_ALL->AudioRepeat.ALL;else->AudioRepeat.OFF})
            withContext(Dispatchers.IO) {checkpoint.holdForCue(saved);saved.trackIds.getOrNull(saved.index)?.let {workspace.recordPosition(it,saved.positionMs)}}
        } else withContext(Dispatchers.IO) {checkpoint.holdForCue(null)}
        client.pause();client.setMediaItem(MediaItem.Builder().setMediaId(cueId).build());client.repeatMode=Player.REPEAT_MODE_OFF;client.setPlaybackSpeed(1f);client.prepare();client.play()
    }
    fun stopCue(cueId: String) {controller?.takeIf {it.currentMediaItem?.mediaId==cueId}?.pause()}
    suspend fun resumeLibrary() = withContext(Dispatchers.Main.immediate) {
        val saved=withContext(Dispatchers.IO){val pack=repository.snapshot();AudioQueue.reconcile(checkpoint.read(),pack.workspace.audioNotes.associateBy {it.id},pack.workspace.attachments.associateBy {it.id})}
        require(saved.trackIds.isNotEmpty()) {"Choose an audio note or playlist first"};play(saved.trackIds,saved.index,saved.playlistId)
    }
    fun pause() {controller?.pause()}
    suspend fun toggle() = withContext(Dispatchers.Main.immediate) {
        val client=connect()
        if(client.mediaItemCount==0 || AudioCards.isCue(client.currentMediaItem?.mediaId)) {
            val saved=withContext(Dispatchers.IO){val pack=repository.snapshot();AudioQueue.reconcile(checkpoint.read(),pack.workspace.audioNotes.associateBy {it.id},pack.workspace.attachments.associateBy {it.id})}
            require(saved.trackIds.isNotEmpty()) {"Choose an audio note to play"};play(saved.trackIds,saved.index,saved.playlistId)
        } else if(client.isPlaying)client.pause() else {if(client.playbackState==Player.STATE_ENDED)client.seekTo(0);if(client.playbackState==Player.STATE_IDLE)client.prepare();client.play()}
    }
    fun seek(position: Long) {controller?.let {it.seekTo(position.coerceIn(0,state.value.duration))}}
    fun skip(delta: Int) {controller?.let {if(delta<0)it.seekToPreviousMediaItem() else it.seekToNextMediaItem()}}
    fun speed(value: Float) {require(value in .5f..3f);controller?.setPlaybackSpeed(value)}
    fun repeat(mode: Int) {require(mode in 0..2);controller?.repeatMode=mode}
    /** Capture current transport once at a backup boundary, without starting a service. */
    suspend fun flushForExport() {
        val current=withContext(Dispatchers.Main.immediate){controller?.takeIf {it.isConnected && it.mediaItemCount>0 && !AudioCards.isCue(it.currentMediaItem?.mediaId)}?.let {it.currentMediaItem?.mediaId?.let {id->id to it.currentPosition.coerceAtLeast(0)}}}
        withContext(Dispatchers.IO) {
            val saved=if(current!=null)current else checkpoint.read().let {state->state.trackIds.getOrNull(state.index)?.let {it to state.positionMs}}
            saved?.let {workspace.recordPosition(it.first,it.second)}
        }
    }
    fun disconnect() {polling?.cancel();polling=null;controller?.release();controller=null;state.value=state.value.copy(connected=false,playing=false)}
}
