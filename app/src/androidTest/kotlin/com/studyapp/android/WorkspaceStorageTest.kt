package com.studyapp.android

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.data.*
import com.studyapp.engine.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class) class WorkspaceStorageTest {
    private lateinit var db: StudyDatabase;private lateinit var repo: StudyRepository;private lateinit var workspace: WorkspaceRepository
    private val subject=Subject("subject","Science");private val unit=Chapter("unit",subject.id,"Cells")
    @Before fun setup(): Unit = runBlocking {
        db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),StudyDatabase::class.java).build();repo=StudyRepository(db);workspace=WorkspaceRepository(db,repo)
        repo.save(subject);repo.save(unit)
    }
    @After fun cleanup(){db.close()}
    @Test fun extensionFlowAndPortableRestoreKeepExamAudioPlaylistAndOldContent(): Unit = runBlocking {
        val asset=StudyAttachment("a".repeat(64),"a.wav","audio/wav",100,AttachmentKind.AUDIO,1000)
        val track=AudioNote("audio",subject.id,unit.id,"Lecture",asset.id)
        val exam=Examination("exam","Final",subject.id,"2027-01-01",topics=listOf(SyllabusTopic("topic","Cells",unit.id)))
        workspace.saveExam(exam,null);workspace.addAudio(asset,track);workspace.savePlaylist(AudioPlaylist("list",subject.id,title="Commute",trackIds=listOf(track.id)),null)
        val snapshot=repo.snapshot();assertEquals(snapshot.workspace,repo.library.first { it.workspace.audioNotes.isNotEmpty() }.workspace)
        assertEquals(snapshot,Portability.decode(Portability.encode(snapshot)))
        val other=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),StudyDatabase::class.java).build()
        try { val restored=StudyRepository(other);restored.import(snapshot);assertEquals(snapshot,restored.snapshot()) } finally {other.close()}
        try {workspace.saveExam(exam.copy(title="Stale"),null);fail()}catch(_:IllegalArgumentException){}
        assertEquals(snapshot,repo.snapshot())
    }
    @Test fun plansApplyAtomicallyAndSubjectUnitDeletionDoesNotLeaveDanglingReferences(): Unit = runBlocking {
        val today=LocalDate.now();val exam=Examination("exam","Final",subject.id,today.plusDays(4).toString(),topics=listOf(SyllabusTopic("topic","Cells",unit.id,estimatedMinutes=120)))
        workspace.saveExam(exam,null);val proposal=ExaminationPlanner.propose(exam,subject.name,today,60,(1..7).toSet(),emptyList())
        workspace.applyPlan(exam,proposal,emptyList());assertEquals(120,repo.snapshot().plans.sumOf { it.tasks.sumOf { t -> t.minutes } })
        val before=repo.snapshot();try {workspace.applyPlan(exam,proposal,emptyList());fail()}catch(_:IllegalArgumentException){}
        assertEquals(before,repo.snapshot());repo.deleteChapter(unit.id);assertNull(repo.snapshot().workspace.examinations.single().topics.single().unitId)
        repo.deleteSubject(subject.id);assertTrue(repo.snapshot().workspace.examinations.isEmpty());Portability.validate(repo.snapshot())
    }
    @Test fun playbackPositionAndAuthoringEditsDoNotClobberEachOther(): Unit = runBlocking {
        val asset=StudyAttachment("b".repeat(64),"b.wav","audio/wav",100,AttachmentKind.AUDIO,10000)
        val original=AudioNote("audio",subject.id,title="Lecture",assetId=asset.id)
        workspace.addAudio(asset,original);workspace.recordPosition(original.id,6000)
        workspace.saveAudio(original.copy(title="Edited lecture"),original)
        val saved=repo.snapshot().workspace.audioNotes.single();assertEquals(6000,saved.resumeMs);assertEquals("Edited lecture",saved.title)
        try {workspace.saveAudio(original.copy(title="Stale edit"),original);fail()}catch(_:IllegalArgumentException){}
        assertEquals(saved,repo.snapshot().workspace.audioNotes.single())
    }

}
