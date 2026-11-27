package com.studyapp.engine

import org.junit.Test
import org.junit.Assert.*

class StudyWorkspaceTest {
    private val subject=Subject("subject","Science")
    private val unit=Chapter("unit",subject.id,"Biology")
    private val asset=StudyAttachment("a".repeat(64),"Lecture.wav","audio/wav",100,AttachmentKind.AUDIO,60000)
    private val audio=AudioNote("audio",subject.id,unit.id,"Lecture",asset.id)
    private val exam=Examination("exam","Test",subject.id,"2027-01-01",topics=listOf(SyllabusTopic("topic","Cells",unit.id)))
    private val workspace=StudyWorkspace(listOf(exam),listOf(asset),listOf(audio),listOf(AudioPlaylist("list",subject.id,unit.id,"Commute",listOf(audio.id))))
    @Test fun formatSixRoundTripKeepsWorkspaceAndOldFormatsStayEmpty() {
        val pack=StudyPack(subjects=listOf(subject),chapters=listOf(unit),workspace=workspace)
        assertEquals(pack,Portability.decode(Portability.encode(pack)))
        assertEquals(6,Portability.decode("""{"format":"studyapp","version":5}""").version)
        assertEquals(StudyWorkspace(),Portability.decode("""{"format":"studyapp","version":5}""").workspace)
        try { Portability.validate(pack.copy(version=5));fail() } catch (_: IllegalArgumentException) { }
    }
    @Test fun mergeDoesNotReplaceChangedRecordsAndDuplicateIdentifiersReject() {
        assertEquals(workspace,workspace.merge(workspace))
        try { workspace.merge(workspace.copy(audioNotes=listOf(audio.copy(title="Changed"))));fail() } catch (_: IllegalArgumentException) { }
        try { workspace.copy(audioNotes=listOf(audio,audio)).validate(listOf(subject),listOf(unit));fail() } catch (_: IllegalArgumentException) { }
    }
    @Test fun missingFilesForeignUnitsAndCrossSubjectPlaylistReferencesReject() {
        try { workspace.copy(attachments=emptyList()).validate(listOf(subject),listOf(unit));fail() } catch (_: IllegalArgumentException) { }
        try { workspace.validate(listOf(subject),listOf(unit.copy(subjectId="other")));fail() } catch (_: IllegalArgumentException) { }
        val other=Subject("other","Other")
        try { workspace.copy(audioPlaylists=workspace.audioPlaylists.map { it.copy(subjectId=other.id,unitId=null) }).validate(listOf(subject,other),listOf(unit));fail() } catch (_: IllegalArgumentException) { }
    }
    @Test fun deletingSubjectAndDetachingUnitKeepGraphCoherent() {
        val detached=workspace.detachUnit(unit.id);detached.validate(listOf(subject),emptyList())
        assertNull(detached.audioNotes.single().unitId);assertNull(detached.examinations.single().topics.single().unitId)
        workspace.withoutSubject(subject.id).validate(emptyList(),emptyList())
    }
    @org.junit.Test fun collectionIdsCannotAliasExistingOrOtherWorkspaceContent() {
        val subject=Subject("subject","Science")
        val exam=Examination("same","Final",subject.id,"2027-01-01")
        val playlist=AudioPlaylist("same",subject.id,title="Audio")
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) { Portability.validate(StudyPack(subjects=listOf(subject),notes=listOf(Note("same",subject.id,title="Note",markdown="Text")),workspace=StudyWorkspace(examinations=listOf(exam)))) }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) { StudyWorkspace(examinations=listOf(exam),audioPlaylists=listOf(playlist)).validate(listOf(subject),emptyList()) }
    }

    @Test fun immutableAttachmentIdentityDoesNotDependOnDisplayName() {
        val renamed=workspace.copy(attachments=listOf(asset.copy(name="Copied lecture.wav")))
        assertEquals(workspace,workspace.merge(renamed));assertTrue(asset.hasSameContent(renamed.attachments.single()))
        assertThrows(IllegalArgumentException::class.java){workspace.merge(renamed.copy(attachments=listOf(asset.copy(bytes=200))))}
    }

}
