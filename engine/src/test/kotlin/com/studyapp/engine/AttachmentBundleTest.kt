package com.studyapp.engine

import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.security.MessageDigest
import org.junit.Test
import org.junit.Assert.*

class AttachmentBundleTest {
    private val bytes="synthetic audio bytes; native adapter validates the real codec separately".toByteArray()
    private val id=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    private val asset=StudyAttachment(id,"Lecture.wav","audio/wav",bytes.size.toLong(),AttachmentKind.AUDIO,10000)
    private val track=AudioNote("audio","subject",unitId="unit",title="Lecture",assetId=id,resumeMs=2000)
    private val playlist=AudioPlaylist("playlist","subject",title="Commute",trackIds=listOf(track.id))
    private val pack=StudyPack(subjects=listOf(Subject("subject","Science")),chapters=listOf(Chapter("unit","subject","Cells")),workspace=StudyWorkspace(attachments=listOf(asset),audioNotes=listOf(track),audioPlaylists=listOf(playlist)))
    @Test fun versionTwoBundleKeepsEveryAttachmentByteAndDescriptor() {
        val output=ByteArrayOutputStream();StudyBundle.writeWithAttachments(pack,emptyList(),{error("No images")},listOf(asset),{bytes.inputStream()},output)
        val folder=Files.createTempDirectory("attachment-bundle-").toFile()
        try { StudyBundle.read(output.toByteArray().inputStream(),folder).use { candidate -> assertEquals(pack,candidate.pack);assertEquals(listOf(asset),candidate.attachments);assertArrayEquals(bytes,candidate.attachment(id).readBytes()) } }
        finally { folder.deleteRecursively() }
    }
    @Test fun oldWriterCannotSilentlyDropNewMediaAndChangedBytesReject() {
        try { StudyBundle.write(pack,emptyList(),{error("No images")},ByteArrayOutputStream());fail() } catch (_: IllegalArgumentException) { }
        try { StudyBundle.writeWithAttachments(pack,emptyList(),{error("No images")},listOf(asset),{ByteArray(bytes.size).inputStream()},ByteArrayOutputStream());fail() } catch (_: IllegalArgumentException) { }
    }
    @Test fun selectedPlaylistIncludesTrackParentUnitAndFileButDropsResumeHistory() {
        val selected=SelectedBundle.select(pack,BundleSelection(collectionIds=setOf(playlist.id)))
        assertEquals(listOf(asset),selected.workspace.attachments);assertEquals(0L,selected.workspace.audioNotes.single().resumeMs);assertEquals("unit",selected.chapters.single().id)
        assertEquals(2000L,SelectedBundle.select(pack,BundleSelection(subjectIds=setOf("subject")),true).workspace.audioNotes.single().resumeMs)
    }
}
