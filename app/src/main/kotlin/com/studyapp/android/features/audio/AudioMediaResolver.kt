package com.studyapp.android.features.audio

import androidx.core.net.toUri
import androidx.media3.common.*
import com.studyapp.android.data.*
import com.studyapp.engine.*
import kotlinx.coroutines.*
import javax.inject.Inject
import javax.inject.Singleton

/** Ignores supplied URI/metadata and derives both from fully verified local content. */
@Singleton class AudioMediaResolver @Inject constructor(private val repository: StudyRepository,private val storage: AttachmentStorage) {
    suspend fun resolve(items: List<MediaItem>): List<MediaItem> {
        require(items.isNotEmpty() && items.size<=10000 && items.map {it.mediaId}.distinct().size==items.size)
        val pack=repository.snapshot();val tracks=pack.workspace.audioNotes.associateBy {it.id};val assets=pack.workspace.attachments.associateBy {it.id};val cues=AudioCards.cues(pack)
        return items.map {item ->
            currentCoroutineContext().ensureActive()
            val cue=cues[item.mediaId]
            val track=tracks[item.mediaId]
            require(cue!=null || track!=null) {"Audio note or card excerpt is no longer available"}
            cue?.validateAsset(assets)
            val asset=requireNotNull(assets[cue?.assetId ?: track!!.assetId]);val stored=requireNotNull(storage.readVerified(asset.id)) {"Audio file is missing or damaged. Restore its bundle."}
            require(stored.first.hasSameContent(asset) && asset.kind==AttachmentKind.AUDIO)
            MediaItem.Builder().setMediaId(item.mediaId).setUri(stored.second.toUri()).setMimeType(asset.mimeType)
                .apply {if(cue!=null)setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs(cue.startMs).setEndPositionMs(cue.endMs).build())}
                .setMediaMetadata(MediaMetadata.Builder().setTitle(cue?.label ?: track!!.title).setArtist("Revispring · local audio").build()).build()
        }
    }
}
