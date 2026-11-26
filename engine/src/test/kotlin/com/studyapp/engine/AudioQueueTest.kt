package com.studyapp.engine

import org.junit.Test
import org.junit.Assert.*

class AudioQueueTest {
    private val asset=StudyAttachment("a".repeat(64),"Lecture.wav","audio/wav",100,AttachmentKind.AUDIO,60000)
    private val assets=mapOf(asset.id to asset)
    private val a=AudioNote("one","subject",title="One",assetId=asset.id,resumeMs=5000)
    private val b=a.copy(id="two",title="Two",resumeMs=9000)
    private val tracks=mapOf(a.id to a,b.id to b)
    @Test fun startsAtSavedPositionAndAdvancesWithoutAccidentalRepeating() {
        val state=AudioQueue.start(listOf(a.id,b.id),tracks,assets)
        assertEquals(5000L,state.positionMs)
        val next=AudioQueue.afterEnd(state)!!;assertEquals(1,next.index);assertEquals(0L,next.positionMs);assertNull(AudioQueue.afterEnd(next))
        assertEquals(0,AudioQueue.afterEnd(next.copy(repeat=AudioRepeat.ALL))!!.index)
        assertEquals(1,AudioQueue.afterEnd(next.copy(repeat=AudioRepeat.ONE))!!.index)
    }
    @Test fun seekBoundsAndDeletedTracksAreReconciledByIdentity() {
        val state=AudioQueue.start(listOf(a.id,b.id),tracks,assets,index=1)
        assertEquals(60000L,AudioQueue.seek(state,Long.MAX_VALUE,60000).positionMs)
        val reconciled=AudioQueue.reconcile(state,mapOf(b.id to b),assets)
        assertEquals(b.id,reconciled.trackIds.single());assertEquals(9000L,reconciled.positionMs)
        assertTrue(AudioQueue.reconcile(state,emptyMap(),assets).trackIds.isEmpty())
    }
    @Test fun playlistsRejectMissingDuplicateAndForeignSubjectTracks() {
        val playlist=AudioPlaylist("list","subject",title="Commute",trackIds=listOf(a.id,b.id));playlist.validate(tracks)
        assertEquals(listOf(b.id,a.id),AudioQueue.move(playlist,b.id,-1).trackIds)
        listOf(listOf(a.id,a.id),listOf("missing")).forEach { ids -> try { playlist.copy(trackIds=ids).validate(tracks);fail() } catch (_: IllegalArgumentException) { } }
        try { playlist.copy(subjectId="foreign").validate(tracks);fail() } catch (_: IllegalArgumentException) { }
    }
    @Test fun bookmarksInvalidSpeedsAndAssetMetadataAreValidated() {
        a.copy(bookmarks=listOf(AudioBookmark(positionMs=59999,label="Important"))).validate(assets)
        try { a.copy(bookmarks=listOf(AudioBookmark(positionMs=60001,label="Outside"))).validate(assets);fail() } catch (_: IllegalArgumentException) { }
        val state=AudioQueue.start(listOf(a.id),tracks,assets)
        listOf(Float.NaN,0f,4f).forEach { speed -> try { state.copy(speed=speed).validate(tracks,assets);fail() } catch (_: IllegalArgumentException) { } }
        try { asset.copy(durationMs=0).validate();fail() } catch (_: IllegalArgumentException) { }
    }
}
