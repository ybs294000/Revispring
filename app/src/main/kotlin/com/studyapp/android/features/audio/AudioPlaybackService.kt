package com.studyapp.android.features.audio

import android.app.PendingIntent
import android.content.Intent
import android.os.Process
import androidx.core.net.toUri
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.*
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.studyapp.android.MainActivity
import com.studyapp.android.data.*
import com.studyapp.engine.*
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.channels.Channel
import javax.inject.Inject

/** A controller's URI is never trusted: only stored audio IDs resolve to private files. */
@androidx.annotation.OptIn(markerClass=[UnstableApi::class]) @AndroidEntryPoint class AudioPlaybackService: MediaSessionService() {
    @Inject lateinit var repository: StudyRepository
    @Inject lateinit var workspace: WorkspaceRepository
    @Inject lateinit var resolver: AudioMediaResolver
    @Inject lateinit var checkpoint: AudioPlaybackStore
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private val saves=Channel<Unit>(Channel.CONFLATED)
    private val pendingPositions=linkedMapOf<String,Long>()
    private var latest: AudioPlaybackState?=null
    private lateinit var player: ExoPlayer
    private var session: MediaSession?=null
    override fun onCreate() {
        super.onCreate()
        player=ExoPlayer.Builder(this)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(),true)
            .setHandleAudioBecomingNoisy(true).setWakeMode(C.WAKE_MODE_LOCAL).build()
        val activity=PendingIntent.getActivity(this,41,Intent(this,MainActivity::class.java).putExtra("open_audio",true),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        session=MediaSession.Builder(this,player).setSessionActivity(activity).setCallback(object: MediaSession.Callback {
            override fun onConnect(session: MediaSession,controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
                if(!allowed(controller)) return MediaSession.ConnectionResult.reject()
                val commands=Player.Commands.Builder().addAllCommands().apply {
                    if(controller.uid!=Process.myUid()) remove(Player.COMMAND_CHANGE_MEDIA_ITEMS)
                }.build()
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session,controller).setAvailablePlayerCommands(commands).build()
            }
            override fun onAddMediaItems(session: MediaSession,controller: MediaSession.ControllerInfo,mediaItems: List<MediaItem>): ListenableFuture<List<MediaItem>> {
                val result=SettableFuture.create<List<MediaItem>>()
                scope.launch {
                    try {
                        require(controller.uid==Process.myUid()) { "Only this app can change the audio queue" }
                        val resolved=withContext(Dispatchers.IO) { resolver.resolve(mediaItems) };result.set(resolved)
                    } catch(cancelled: CancellationException) {result.cancel(false);throw cancelled}
                    catch(error: Exception) {result.setException(error)}
                }
                return result
            }
        }).build()
        scope.launch {
            for(ignored in saves) {
                val value=latest ?: continue
                val positions=pendingPositions.toMap();pendingPositions.clear()
                withContext(Dispatchers.IO) {
                    runCatching {checkpoint.writeTransport(value);workspace.recordPositions(positions)}
                        .onFailure {android.util.Log.e("StudyAudio","Could not save audio position",it)}
                }
            }
        }
        player.addListener(object: Player.Listener {
            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo,newPosition: Player.PositionInfo,reason: Int) {
                val id=oldPosition.mediaItem?.mediaId ?: return
                if(oldPosition.mediaItem?.mediaId!=newPosition.mediaItem?.mediaId || reason==Player.DISCONTINUITY_REASON_AUTO_TRANSITION) {
                    pendingPositions[id]=if(reason==Player.DISCONTINUITY_REASON_AUTO_TRANSITION)0 else oldPosition.positionMs.coerceAtLeast(0)
                    save(true)
                }
            }
            override fun onEvents(player: Player,events: Player.Events) {
                if(events.containsAny(Player.EVENT_IS_PLAYING_CHANGED,Player.EVENT_MEDIA_ITEM_TRANSITION,Player.EVENT_PLAYBACK_STATE_CHANGED,Player.EVENT_POSITION_DISCONTINUITY,Player.EVENT_PLAYBACK_PARAMETERS_CHANGED,Player.EVENT_REPEAT_MODE_CHANGED)) save(events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION,Player.EVENT_POSITION_DISCONTINUITY) || !player.isPlaying)
            }
        })
        // Database invalidation also reaches a background service when no activity is open.
        scope.launch {
            repository.library.map {library->library.workspace.audioNotes.map {it.id}.toSet() to AudioCards.cues(library.asPack()).keys}
                .distinctUntilChanged().flowOn(Dispatchers.Default).collect {hint->
                    fun queue()=(0 until player.mediaItemCount).map {player.getMediaItemAt(it).mediaId}
                    fun missing(id:String,tracks:Set<String>,cues:Set<String>)=if(AudioCards.isCue(id))id !in cues else id !in tracks
                    val observed=queue()
                    if(observed.none {missing(it,hint.first,hint.second)})return@collect
                    // Recheck current storage, rather than act on a delayed Flow snapshot.
                    val valid=withContext(Dispatchers.IO){val pack=repository.snapshot();pack.workspace.audioNotes.map {it.id}.toSet() to AudioCards.cues(pack).keys}
                    if(queue()!=observed)return@collect // A newer explicit play request owns the queue.
                    val removed=observed.indices.filter {missing(observed[it],valid.first,valid.second)}
                    if(removed.isEmpty())return@collect
                    val wasCue=AudioCards.isCue(player.currentMediaItem?.mediaId)
                    if(player.currentMediaItemIndex in removed)player.pause()
                    removed.asReversed().forEach(player::removeMediaItem)
                    if(!wasCue){latest=capture() ?: AudioPlaybackState();saves.trySend(Unit)}
                }
        }
        scope.launch { while(isActive) {delay(5000);if(player.mediaItemCount>0)save()} }
    }
    private fun allowed(controller: MediaSession.ControllerInfo)=controller.uid==Process.myUid() || controller.isTrusted
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession?=if(allowed(controllerInfo))session else null
    private fun capture(): AudioPlaybackState? {
        if(!::player.isInitialized || player.mediaItemCount==0 || AudioCards.isCue(player.currentMediaItem?.mediaId))return null
        return AudioPlaybackState(trackIds=(0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId },index=player.currentMediaItemIndex.coerceAtLeast(0),positionMs=player.currentPosition.coerceAtLeast(0),speed=player.playbackParameters.speed,
            repeat=when(player.repeatMode){Player.REPEAT_MODE_ONE->AudioRepeat.ONE;Player.REPEAT_MODE_ALL->AudioRepeat.ALL;else->AudioRepeat.OFF})
    }
    private fun save(persistNotes: Boolean=false) {capture()?.let {value ->
        latest=value;if(persistNotes)value.trackIds.getOrNull(value.index)?.let {pendingPositions[it]=value.positionMs};saves.trySend(Unit)
    }}
    override fun onTaskRemoved(rootIntent: Intent?) {
        save(true);if(!isPlaybackOngoing)stopSelf()
    }
    override fun onDestroy() {
        capture()?.let { runCatching { checkpoint.writeTransport(it) } }
        session?.release();session=null
        if(::player.isInitialized)player.release()
        saves.close();scope.cancel();super.onDestroy()
    }
}
