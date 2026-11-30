package com.studyapp.android

import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.data.*
import com.studyapp.engine.*
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class StorageMaintenanceTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var root: File
    private lateinit var context: Context
    private lateinit var images: ImageStorage
    private lateinit var db: StudyDatabase
    private lateinit var repository: StudyRepository
    private lateinit var content: ContentRepository
    @Before fun setup() {
        root = File(app.cacheDir,"maintenance-test-${newId()}").apply { mkdirs() }
        context = object : ContextWrapper(app) { override fun getFilesDir() = root }
        images = ImageStorage(context)
        db = Room.inMemoryDatabaseBuilder(app,StudyDatabase::class.java).build()
        repository = StudyRepository(db); content = ContentRepository(db,repository)
    }
    @After fun cleanup() { db.close(); root.deleteRecursively() }
    private fun svg(color: String) = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"10\" height=\"10\"><rect width=\"10\" height=\"10\" fill=\"$color\"/></svg>".toByteArray()
    @Test fun historyDraftLeasesAndLegacyImagesSurviveWhileReleasedOrphansAreRemoved() = runBlocking {
        val editor = newId(); val abandoned = newId(); val unused = newId()
        val history = images.importLeased(svg("red").inputStream(),"history.svg",editor)
        val draft = images.importLeased(svg("blue").inputStream(),"draft.svg",abandoned)
        val orphan = images.importLeased(svg("green").inputStream(),"orphan.svg",unused)
        val legacy = images.import(svg("black").inputStream(),"legacy.svg")
        repository.save(Subject("subject","Science"))
        val deck = Deck("deck","subject",title = "Cards",cards = listOf(Flashcard("card","![x](media:${history.id})","Back")))
        content.save(deck,1000); images.releaseLease(editor); images.releaseLease(unused)
        content.rate("card",Rating.GOOD,"",false,null,newId(),Preferences(),2000)
        content.delete(LearningKind.FLASHCARD,"deck")
        val result = StorageMaintenance(db,repository,ImageStorage(context),com.studyapp.android.features.ai.AiJobStore(context)).clean()
        assertEquals(1,result.media.removed)
        assertNotNull(images.readVerified(history.id)); assertNotNull(images.readVerified(draft.id)); assertNotNull(images.readVerified(legacy.id)); assertNull(images.readVerified(orphan.id))
        assertEquals(history.id,RichText.mediaIds(repository.snapshot().learningEvents.single().snapshot.prompt).single())
        images.releaseLease(abandoned)
        assertEquals(1,StorageMaintenance(db,repository,images,com.studyapp.android.features.ai.AiJobStore(context)).clean().media.removed)
        assertNotNull(images.readVerified(history.id))
    }
    @Test fun chunkCleanupAndDelayedCollectorsAlwaysSeeCompletePayloads() = runBlocking {
        repository.save(Subject("subject","Science"))
        val deck = Deck("deck","subject",title = "Large",cards = List(100) { Flashcard("card$it","Front $it " + "x".repeat(2000),"Answer") })
        content.save(deck,1000)
        val old = repository.library.first { it.study.decks.isNotEmpty() }
        content.save(deck.copy(title = "Updated"),2000)
        val before = db.payloadDao().digests().toSet(); assertTrue(before.size >= 2)
        val result = StorageMaintenance(db,repository,images,com.studyapp.android.features.ai.AiJobStore(context)).clean()
        assertTrue(result.chunks >= 1)
        assertEquals("Large",old.study.decks.single().title)
        assertEquals("Updated",repository.library.first { it.study.decks.singleOrNull()?.title == "Updated" }.study.decks.single().title)
        assertEquals(deck.cards,repository.snapshot().decks.single().cards)
        assertEquals(0,StorageMaintenance(db,repository,images,com.studyapp.android.features.ai.AiJobStore(context)).clean().chunks)
    }
    @Test fun stagedImportPinsProtectPublicationBeforeCommitAndReleasedSavedMediaCanBeReclaimed() = runBlocking {
        val source = File(root,"source.svg").apply { writeBytes(svg("purple")) }
        val asset = images.inspect(source,"source.svg")
        val pack = StudyPack(subjects = listOf(Subject("subject","Science")),notes = listOf(Note("note","subject",title = "Imported",markdown = "![x](media:${asset.id})")))
        val bytes = java.io.ByteArrayOutputStream()
        StudyBundle.write(pack,listOf(asset), { source.inputStream() }, bytes)
        val bundles = BundleFiles(context,images); val owner = newId()
        bundles.preview(bytes.toByteArray().inputStream()).use { candidate ->
            bundles.publishImages(candidate,owner)
            assertEquals(0,StorageMaintenance(db,repository,ImageStorage(context),com.studyapp.android.features.ai.AiJobStore(context)).clean().media.removed)
            repository.import(candidate.pack); images.releaseLease(owner)
            assertEquals(0,StorageMaintenance(db,repository,images,com.studyapp.android.features.ai.AiJobStore(context)).clean().media.removed)
        }
        content.delete(LearningKind.NOTE,"note")
        assertEquals(0,StorageMaintenance(db,repository,images,com.studyapp.android.features.ai.AiJobStore(context)).clean().media.removed)
        val deleted=repository.snapshot();assertEquals(1,deleted.workspace.trash.size)
        val exported=BundleFiles(context,images).export(deleted)
        try {exported.inputStream().use {input->BundleFiles(context,images).preview(input).use {candidate->
            assertEquals(deleted,candidate.pack);assertArrayEquals(source.readBytes(),candidate.image(asset.id).readBytes())
        }}} finally {exported.delete()}
        RecoveryRepository(db,repository).purge(deleted.workspace.trash.single().id,"purge-note",3000)
        assertEquals(1,StorageMaintenance(db,repository,images,com.studyapp.android.features.ai.AiJobStore(context)).clean().media.removed)
        assertNull(images.readVerified(asset.id))
    }
    @Test fun separateOwnersProtectTheSameImageAndCorruptJournalFailsClosed() {
        val a = newId(); val b = newId(); val bytes = svg("orange")
        val image = images.importLeased(bytes.inputStream(),"x.svg",a)
        ImageStorage(context).importLeased(bytes.inputStream(),"x.svg",b)
        images.releaseLease(a); assertEquals(0,images.reclaim(emptySet()).removed)
        images.releaseLease(b); assertEquals(1,images.reclaim(emptySet()).removed)
        val other = images.importLeased(svg("pink").inputStream(),"y.svg",newId())
        File(root,"media-leases.json").writeText("broken")
        try { images.reclaim(emptySet()); fail() } catch (_: IllegalArgumentException) { }
        assertNotNull(images.readVerified(other.id))
    }
}
