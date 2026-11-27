package com.studyapp.engine

import kotlinx.serialization.Serializable

@Serializable enum class AttachmentKind { AUDIO, PDF }
@Serializable data class StudyAttachment(val id: String, val name: String, val mimeType: String, val bytes: Long, val kind: AttachmentKind, val durationMs: Long? = null, val pages: Int? = null) {
    fun hasSameContent(other: StudyAttachment): Boolean = copy(name=other.name)==other
    fun validate() {
        require(validMediaId(id) && name.isNotBlank() && name.length<=255 && name.none { it.code<32 } && bytes in 1..128*1024*1024L)
        when (kind) {
            AttachmentKind.AUDIO -> require(mimeType in setOf("audio/mpeg","audio/mp4","audio/aac","audio/ogg","audio/wav","audio/flac","audio/x-wav","audio/webm") && durationMs!=null && durationMs in 1..24*60*60*1000L && pages==null)
            AttachmentKind.PDF -> require(mimeType=="application/pdf" && pages!=null && pages in 1..10000 && durationMs==null)
        }
    }
}
@Serializable data class AudioBookmark(val id: String = newId(), val positionMs: Long, val label: String) {
    fun validate(duration: Long) { require(validId(id) && positionMs in 0..duration && label.isNotBlank() && label.length<=500) }
}
@Serializable data class AudioNote(val id: String = newId(), val subjectId: String, val unitId: String? = null, val title: String, val assetId: String, val bookmarks: List<AudioBookmark> = emptyList(), val resumeMs: Long = 0, val note: String = "") {
    fun validate(assets: Map<String,StudyAttachment>) {
        validateLocation(id,subjectId,unitId,title);require(!AudioCards.isCue(id)) { "Audio-note identity uses a reserved card-excerpt prefix" };val asset=requireNotNull(assets[assetId]) { "Audio file is missing" };require(asset.kind==AttachmentKind.AUDIO)
        require(bookmarks.size<=1000 && bookmarks.map { it.id }.distinct().size==bookmarks.size && resumeMs in 0..asset.durationMs!! && note.length<=20000)
        bookmarks.forEach { it.validate(asset.durationMs) }
    }
}
@Serializable enum class AudioRepeat { OFF, ONE, ALL }
@Serializable data class AudioPlaylist(val id: String = newId(), val subjectId: String, val unitId: String? = null, val title: String, val trackIds: List<String> = emptyList()) {
    fun validate(tracks: Map<String,AudioNote>) { validateLocation(id,subjectId,unitId,title);require(trackIds.size<=10000 && trackIds.distinct().size==trackIds.size && trackIds.all { tracks[it]?.subjectId==subjectId }) { "Playlist contains missing, duplicate or foreign-subject tracks" } }
}
@Serializable data class AudioPlaybackState(val playlistId: String? = null, val trackIds: List<String> = emptyList(), val index: Int = 0, val positionMs: Long = 0, val speed: Float = 1f, val repeat: AudioRepeat = AudioRepeat.OFF) {
    fun validate(tracks: Map<String,AudioNote>, assets: Map<String,StudyAttachment>) {
        require(playlistId==null || validId(playlistId));require(trackIds.size<=10000 && trackIds.distinct().size==trackIds.size && speed.isFinite() && speed in .5f..3f)
        require(if (trackIds.isEmpty()) index==0 && positionMs==0L else index in trackIds.indices && trackIds.all { it in tracks })
        if (trackIds.isNotEmpty()) require(positionMs in 0..requireNotNull(assets[tracks.getValue(trackIds[index]).assetId]).durationMs!!)
    }
}
object AudioQueue {
    fun start(ids: List<String>, tracks: Map<String,AudioNote>, assets: Map<String,StudyAttachment>, index: Int = 0, playlist: String? = null): AudioPlaybackState {
        require(ids.isNotEmpty());val track=requireNotNull(tracks[ids.getOrNull(index)])
        return AudioPlaybackState(playlist,ids,index,track.resumeMs).also { it.validate(tracks,assets) }
    }
    fun seek(state: AudioPlaybackState, position: Long, duration: Long) = state.copy(positionMs=position.coerceIn(0,duration.coerceAtLeast(0)))
    fun afterEnd(state: AudioPlaybackState): AudioPlaybackState? = when {
        state.trackIds.isEmpty() -> null
        state.repeat==AudioRepeat.ONE -> state.copy(positionMs=0)
        state.index<state.trackIds.lastIndex -> state.copy(index=state.index+1,positionMs=0)
        state.repeat==AudioRepeat.ALL -> state.copy(index=0,positionMs=0)
        else -> null
    }
    fun move(playlist: AudioPlaylist, track: String, delta: Int): AudioPlaylist {
        require(delta in setOf(-1,1));val index=playlist.trackIds.indexOf(track);require(index>=0)
        val target=(index+delta).coerceIn(0,playlist.trackIds.lastIndex);val ids=playlist.trackIds.toMutableList();ids.removeAt(index);ids.add(target,track)
        return playlist.copy(trackIds=ids)
    }
    fun reconcile(state: AudioPlaybackState, tracks: Map<String,AudioNote>, assets: Map<String,StudyAttachment>): AudioPlaybackState {
        val current=state.trackIds.getOrNull(state.index);val ids=state.trackIds.filter { tracks[it]?.assetId in assets }
        if (ids.isEmpty()) return AudioPlaybackState(speed=state.speed,repeat=state.repeat)
        val index=ids.indexOf(current).takeIf { it>=0 } ?: state.index.coerceAtMost(ids.lastIndex)
        val duration=assets.getValue(tracks.getValue(ids[index]).assetId).durationMs!!
        return state.copy(trackIds=ids,index=index,positionMs=if (ids[index]==current) state.positionMs.coerceIn(0,duration) else 0).also { it.validate(tracks,assets) }
    }
}
