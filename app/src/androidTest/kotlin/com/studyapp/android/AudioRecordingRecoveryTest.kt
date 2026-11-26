package com.studyapp.android

import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.data.*
import com.studyapp.android.features.audio.*
import com.studyapp.engine.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class) class AudioRecordingRecoveryTest {
    private val real=ApplicationProvider.getApplicationContext<Context>()
    private lateinit var folder: File;private lateinit var db: StudyDatabase;private lateinit var repo: StudyRepository;private lateinit var recorder: AudioRecorder
    @Before fun setup(): Unit = runBlocking {
        folder=File(real.cacheDir,"record-test-${newId()}");require(folder.mkdir())
        val context=object: ContextWrapper(real){override fun getFilesDir()=folder;override fun checkSelfPermission(permission: String)=PackageManager.PERMISSION_DENIED}
        db=Room.inMemoryDatabaseBuilder(real,StudyDatabase::class.java).build();repo=StudyRepository(db);repo.save(Subject("subject","Science"))
        recorder=AudioRecorder(context,AttachmentStorage(context),WorkspaceRepository(db,repo),repo)
    }
    @After fun cleanup(){db.close();require(folder.canonicalFile.parentFile==real.cacheDir.canonicalFile);folder.deleteRecursively()}
    @Test fun deniedMicrophoneDoesNotStartCaptureOrBlockStoredStudyData(): Unit = runBlocking {
        recorder.start("subject",null);assertFalse(recorder.state.value.active);assertFalse(recorder.state.value.busy);assertNotNull(recorder.state.value.error)
        assertEquals(1,repo.snapshot().subjects.size);assertFalse(File(folder,"audio-capture").exists())
    }
    @Test fun finalizedDraftRecoversOnceEvenAfterCommitWasAlreadyRecorded(): Unit = runBlocking {
        val draft=AudioCaptureDraft(subjectId="subject",title="Recovered lecture");val bytes=AudioFixture.wav()
        recorder.stage(draft).writeBytes(bytes);recorder.refreshDrafts();assertEquals(draft,recorder.state.value.drafts.single())
        recorder.recover(draft.id,"subject",null);assertNull(recorder.state.value.error);assertEquals(draft.id,repo.snapshot().workspace.audioNotes.single().id)
        // Simulate process death between the Room commit and removal of the capture directory.
        recorder.stage(draft).writeBytes(bytes);recorder.recover(draft.id,"subject",null)
        assertNull(recorder.state.value.error);assertEquals(1,repo.snapshot().workspace.audioNotes.size);assertTrue(recorder.state.value.drafts.isEmpty())
    }
    @Test fun unfinalizedOrInvalidDestinationDraftIsKeptUntilExplicitDiscard(): Unit = runBlocking {
        val broken=AudioCaptureDraft(subjectId="subject",title="Interrupted")
        recorder.stage(broken).writeBytes(byteArrayOf(1,2,3));recorder.recover(broken.id,"subject",null)
        assertNotNull(recorder.state.value.error);assertEquals(broken,recorder.state.value.drafts.single());assertTrue(repo.snapshot().workspace.audioNotes.isEmpty())
        recorder.discard(broken.id);assertTrue(recorder.state.value.drafts.isEmpty());assertEquals(1,repo.snapshot().subjects.size)
        val wrong=AudioCaptureDraft(subjectId="subject",title="Valid but wrong location");recorder.stage(wrong).writeBytes(AudioFixture.wav())
        recorder.recover(wrong.id,"missing",null);assertTrue(repo.snapshot().workspace.audioNotes.isEmpty());assertEquals(wrong,recorder.state.value.drafts.single())
    }
}
