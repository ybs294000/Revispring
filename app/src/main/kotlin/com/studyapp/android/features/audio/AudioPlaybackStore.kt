package com.studyapp.android.features.audio

import android.content.Context
import android.util.AtomicFile
import com.studyapp.engine.*
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.encodeToString
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Tiny transport checkpoint; no auto-play is triggered by reading it. */
@Singleton class AudioPlaybackStore @Inject constructor(@ApplicationContext context: Context) {
    private val file=AtomicFile(File(context.filesDir,"audio-playback.json"))
    private var cueOwnsPlayer=false
    @Synchronized fun holdForCue(saved: AudioPlaybackState?) { if(saved!=null)write(saved);cueOwnsPlayer=true }
    @Synchronized fun resumeLibraryWrites() { cueOwnsPlayer=false }
    @Synchronized fun writeTransport(state: AudioPlaybackState) { if(!cueOwnsPlayer)write(state) }
    @Synchronized fun read(): AudioPlaybackState = runCatching {
        Portability.json.decodeFromString<AudioPlaybackState>(file.openRead().use { require(it.channel.size() in 1..2_000_000);it.readBytes().toString(Charsets.UTF_8) }).also {
            require(it.speed.isFinite() && it.speed in .5f..3f && it.trackIds.size<=10000 && it.trackIds.all(::validId) && it.trackIds.distinct().size==it.trackIds.size && it.positionMs>=0 && (it.playlistId?.let(::validId)!=false))
            require(if(it.trackIds.isEmpty())it.index==0 && it.positionMs==0L else it.index in it.trackIds.indices)
        }
    }.getOrDefault(AudioPlaybackState())
    @Synchronized fun write(state: AudioPlaybackState) {
        require(state.trackIds.size<=10000)
        val output=file.startWrite()
        try { output.write(Portability.json.encodeToString(state).toByteArray(Charsets.UTF_8));file.finishWrite(output) }
        catch(error: Exception) { file.failWrite(output);throw error }
    }
}
