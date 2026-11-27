package com.studyapp.android

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.core.ReminderDependencies
import com.studyapp.android.data.*
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class AutomaticBackupsTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var testContext: Context
    private lateinit var testSettings: SettingsRepository
    private lateinit var root: File
    private lateinit var db: StudyDatabase
    private lateinit var repository: StudyRepository
    private lateinit var control: BackupControl
    private lateinit var backups: AutomaticBackups
    private lateinit var documents: FakeDocuments
    private lateinit var bundles: BundleFiles
    private lateinit var storeScope: CoroutineScope
    private val folder = Uri.parse("content://backup.test/tree/root")
    private class FakeDocuments : BackupDocuments {
        val files = linkedMapOf<String, ByteArray>()
        val deleted = mutableListOf<String>()
        var access = true; var corrupt = false; var deletions = true
        override fun retain(folder: Uri) { }
        override fun granted(folder: String) = access
        override fun create(folder: String, name: String): Uri = Uri.parse("$folder/document/${newId()}").also { files[it.toString()] = byteArrayOf() }
        override fun read(uri: Uri) = files.getValue(uri.toString()).inputStream()
        override fun write(uri: Uri) = object : ByteArrayOutputStream() { override fun close() {
            super.close(); val bytes = toByteArray(); if (corrupt && bytes.isNotEmpty()) bytes[0] = 0
            files[uri.toString()] = bytes
        } }
        override fun delete(uri: Uri): Boolean {
            if (!deletions) return false
            deleted += uri.toString(); return files.remove(uri.toString()) != null
        }
    }
    @Before fun prepare() = runBlocking {
        root = File(app.cacheDir,"automatic-backup-test-${newId()}").apply { mkdirs() }
        val context = object : ContextWrapper(app) {
            override fun getFilesDir() = File(root,"files").apply { mkdirs() }
            override fun getCacheDir() = File(root,"cache").apply { mkdirs() }
        }
        testContext=context
        storeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val store = PreferenceDataStoreFactory.create(scope = storeScope) { File(root,"control.preferences_pb") }
        documents = FakeDocuments(); control = BackupControl(documents,store)
        db = Room.inMemoryDatabaseBuilder(app,StudyDatabase::class.java).build(); repository = StudyRepository(db)
        val images = ImageStorage(context); bundles = BundleFiles(context,images)
        val settings = EntryPointAccessors.fromApplication(app,ReminderDependencies::class.java).settings()
        testSettings=settings
        backups = AutomaticBackups(documents,control,repository,settings,bundles)
        val bitmap = Bitmap.createBitmap(3,3,Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        val bytes = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }.toByteArray(); bitmap.recycle()
        val image = images.import(bytes.inputStream(),"Blue cell.png")
        repository.save(Subject("subject","Cells"))
        ContentRepository(db,repository).save(Note("note","subject",title = "Cells",markdown = "![Blue cell](media:${image.id})"),1000)
        control.choose(folder); control.update { it.copy(keep = 3) }
    }
    @After fun clean() { db.close(); storeScope.cancel(); root.deleteRecursively() }
    @Test fun newBackupsAreReadBackWithImagesBeforeOnlyManagedOldFilesArePruned() = runBlocking {
        val unrelated = "$folder/document/unrelated"; documents.files[unrelated] = "keep".toByteArray()
        repeat(4) { assertTrue(backups.run(false)) }
        val state = control.state.first(); assertEquals(3,state.verified.size)
        assertTrue(state.pending.isEmpty()); assertNotNull(state.lastSuccessAt)
        assertEquals(1,documents.deleted.size); assertArrayEquals("keep".toByteArray(),documents.files.getValue(unrelated))
        state.verified.forEach { record ->
            bundles.preview(documents.read(Uri.parse(record.uri))).use { candidate ->
                assertEquals(1,candidate.pack.notes.size); assertEquals(1,candidate.media.size)
                assertEquals(repository.snapshot().notes,candidate.pack.notes)
            }
        }
    }
    @Test fun corruptReadBackRetainsAllPreviousVerifiedBackupsAndDeletesOnlyTheNewIncompleteFile() = runBlocking {
        repeat(3) { backups.run(false) }
        val before = control.state.first().verified
        documents.corrupt = true
        try { backups.run(false); fail() } catch (_: Exception) { }
        assertEquals(before,control.state.first().verified)
        assertTrue(before.all { it.uri in documents.files }); assertTrue(control.state.first().pending.isEmpty())
        assertNotNull(control.state.first().lastError)
    }
    @Test fun retentionFailureKeepsOwnershipForRetryAndChangingFolderNeverPrunesPreviousFolder() = runBlocking {
        repeat(3) { backups.run(false) }
        documents.deletions = false; backups.run(false)
        assertEquals(4,control.state.first().verified.size); assertNotNull(control.state.first().lastError)
        documents.deletions = true; backups.run(false)
        assertEquals(3,control.state.first().verified.size)
        val previous = control.state.first().verified.map { it.uri }.toSet()
        control.choose(Uri.parse("content://backup.test/tree/second")); backups.run(false)
        assertTrue(previous.all { it in documents.files })
        assertEquals(4,control.state.first().verified.size)
    }
    @Test fun disabledAutomaticAndRevokedAccessDoNotCreateOrDeleteFiles() = runBlocking {
        assertFalse(backups.run(true)); assertTrue(documents.files.isEmpty())
        documents.access = false
        try { backups.run(false); fail() } catch (_: IllegalArgumentException) { }
        assertTrue(documents.files.isEmpty()); assertTrue(documents.deleted.isEmpty())
    }
    @Test fun activeTransportCheckpointAndOriginalAudioAreIncludedBeforeBackupReadBack(): Unit = runBlocking {
        val files=AttachmentStorage(testContext);val bytes=AudioFixture.wav()
        val asset=files.import(bytes.inputStream(),"Lecture.wav",AttachmentKind.AUDIO)
        val workspace=WorkspaceRepository(db,repository);workspace.addAudio(asset,AudioNote("track","subject",title="Lecture",assetId=asset.id))
        val checkpoint=com.studyapp.android.features.audio.AudioPlaybackStore(testContext)
        checkpoint.write(AudioPlaybackState(trackIds=listOf("track"),positionMs=1500))
        val actual=AutomaticBackups(documents,control,repository,testSettings,bundles,checkpoint,workspace)
        assertTrue(actual.run(false))
        val saved=control.state.first().verified.single()
        bundles.preview(documents.read(Uri.parse(saved.uri))).use {candidate->
            assertEquals(1500L,candidate.pack.workspace.audioNotes.single().resumeMs)
            assertArrayEquals(bytes,candidate.attachment(asset.id).readBytes());assertEquals(1,candidate.media.size)
        }
    }

}
