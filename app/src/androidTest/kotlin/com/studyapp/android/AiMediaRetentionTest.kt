package com.studyapp.android

import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.data.*
import com.studyapp.android.features.ai.*
import com.studyapp.engine.*
import kotlinx.coroutines.*
import kotlinx.serialization.encodeToString
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class) class AiMediaRetentionTest {
    private val app=ApplicationProvider.getApplicationContext<Context>()
    private lateinit var root:File;private lateinit var context:Context;private lateinit var images:ImageStorage
    private lateinit var db:StudyDatabase;private lateinit var repo:StudyRepository;private lateinit var content:ContentRepository;private lateinit var store:AiJobStore
    @Before fun setup()=runBlocking(Dispatchers.IO){
        root=File(app.cacheDir,"ai-media-${newId()}").apply {check(mkdir())}
        context=object:ContextWrapper(app){override fun getFilesDir()=File(root,"files").apply {mkdirs()};override fun getNoBackupFilesDir()=File(root,"private").apply {mkdirs()}}
        images=ImageStorage(context);store=AiJobStore(context,images)
        db=Room.inMemoryDatabaseBuilder(app,StudyDatabase::class.java).build();repo=StudyRepository(db);content=ContentRepository(db,repo);repo.save(Subject("s","Science"))
    }
    @After fun close(){db.close();check(root.canonicalFile.parentFile==app.cacheDir.canonicalFile);root.deleteRecursively()}
    private fun image():MediaAsset {
        val svg="""<svg xmlns="http://www.w3.org/2000/svg" width="10" height="10"><rect width="10" height="10" fill="blue"/></svg>"""
        return images.importLeased(svg.byteInputStream(),"Diagram.svg","temporary-import").also {images.releaseLease("temporary-import")}
    }
    private fun frozen(note:Note)=AiRecord(id="request",subject="s",phase=AiPhase.REVIEW,request=AiRequest("request",AiTask.NOTE,"Explain the selected note",listOf(AiAuthoring.source(StudyPack(subjects=listOf(Subject("s","Science")),notes=listOf(note)),ContentRef(ContentKind.NOTE,note.id))),"s",createdAt=100))
    private fun maintenance(job:AiJobStore=store)=StorageMaintenance(db,repo,images,job)

    @Test fun frozenSourceSurvivesActualTrashPurgeReopenAndCleanupUntilDiscard()=runBlocking(Dispatchers.IO){
        val asset=image();val note=Note("n","s",title="Diagram",markdown="![A cell](media:${asset.id})",updatedAt=100)
        content.save(note,100);store.write(frozen(note))
        val recovery=RecoveryRepository(db,repo);val preview=recovery.preview(ContentRef(ContentKind.NOTE,"n"))
        recovery.delete(ContentRef(ContentKind.NOTE,"n"),preview.definitionVersion(),newId(),200)
        recovery.purge(repo.snapshot().workspace.trash.single().id,newId(),300)
        assertTrue(repo.snapshot().notes.isEmpty());assertTrue(repo.snapshot().workspace.trash.isEmpty())
        val reopened=AiJobStore(context,ImageStorage(context));assertEquals(AiPhase.REVIEW,reopened.read()!!.phase)
        assertEquals(0,maintenance(reopened).clean().media.removed);assertNotNull(images.readVerified(asset.id))
        reopened.discard();assertEquals(1,maintenance(reopened).clean().media.removed);assertNull(images.readVerified(asset.id))
    }
    @Test fun oldJobWithoutPinsIsHydratedBeforeAnyCleanup()=runBlocking(Dispatchers.IO){
        val asset=image();val record=frozen(Note("n","s",title="Removed",markdown="![Old](media:${asset.id})",updatedAt=100))
        File(context.noBackupFilesDir,"ai-workspace-v1.json").writeText(AiAuthoring.json.encodeToString(record))
        assertEquals(0,maintenance().clean().media.removed);assertNotNull(images.readVerified(asset.id));assertEquals(record,AiJobStore(context,images).read())
        store.discard();assertEquals(1,maintenance().clean().media.removed)
    }
    @Test fun unreadableOldWorkspaceFailsClosedBeforeReclaimingOrphans()=runBlocking(Dispatchers.IO){
        val asset=image();val file=File(context.noBackupFilesDir,"ai-workspace-v1.json");file.writeText("{broken")
        try{maintenance().clean();fail("Unreadable private work must block cleanup")}catch(_:Exception){}
        assertNotNull(images.readVerified(asset.id));assertEquals("{broken",file.readText())
        store.discard();assertEquals(1,maintenance().clean().media.removed)
    }
    @Test fun unfinishedEscapedOutputAndUndoLikeEditsRetainImagesUntilExplicitDiscard()=runBlocking(Dispatchers.IO){
        val asset=image();val escaped="m"+"\\u0065"+"dia:"+asset.id
        val record=AiRecord(outputText="{\"text\":\"$escaped\"}")
        store.write(record);store.write(record.copy(outputText=""))
        assertEquals(0,maintenance().clean().media.removed);assertNotNull(images.readVerified(asset.id))
        store.discard();assertEquals(1,maintenance().clean().media.removed)
    }
    @Test fun separatePrivateWorkspacesDoNotReleaseEachOthersLeases()=runBlocking(Dispatchers.IO){
        val asset=image();val record=AiRecord(instruction="Refer to media:${asset.id}")
        val otherContext=object:ContextWrapper(context){override fun getNoBackupFilesDir()=File(root,"other-private").apply {mkdirs()}}
        val other=AiJobStore(otherContext,images);store.write(record);other.write(record)
        store.discard();assertEquals(0,maintenance(other).clean().media.removed)
        other.discard();assertEquals(1,maintenance().clean().media.removed)
    }
}
