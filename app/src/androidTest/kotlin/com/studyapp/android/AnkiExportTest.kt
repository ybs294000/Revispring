package com.studyapp.android

import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import kotlinx.coroutines.runBlocking
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.studyapp.android.data.*
import com.studyapp.engine.*
import java.io.File
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class AnkiExportTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var root: File
    private lateinit var context: Context
    private lateinit var images: ImageStorage
    @Before fun setup() {
        root = File(instrumentation.targetContext.cacheDir, "anki-export-test-${newId()}").apply { mkdirs() }
        context = object : ContextWrapper(instrumentation.targetContext) {
            override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }
            override fun getCacheDir(): File = File(root, "cache").apply { mkdirs() }
        }
        images = ImageStorage(context)
    }
    @After fun cleanup() { root.deleteRecursively() }
    private fun imported(): StudyPack {
        val reader = AnkiFiles(context, images)
        instrumentation.context.assets.open("anki/modern-content.apkg").use { input ->
            reader.preview(input, Subject("source", "Science"), StudyPack(), null, false, now = 1795600000000L).use { candidate ->
                candidate.media.forEach { asset -> candidate.image(asset.id).inputStream().use { assertEquals(asset, images.import(it, asset.name)) } }
                return candidate.pack
            }
        }
    }
    @Test fun nativeLegacyAndCurrentWriterRoundTripsEveryCommonNoteAndExactPngSvg() {
        val pack = imported()
        val adapter = AnkiExporter(context, images)
        val outputs = File(instrumentation.targetContext.filesDir, "compat-outputs").apply { mkdirs() }
        listOf(false, true).forEach { modern ->
            val exported = adapter.export(pack, pack.decks.map { it.id }.toSet(), modern, false)
            try {
                assertTrue(exported.file.length() > 100)
                exported.file.inputStream().use { input ->
                    AnkiFiles(context, images).preview(input, Subject("roundtrip", "Round trip"), StudyPack(), null, false, now = 1795600000000L).use { result ->
                        assertEquals(13, result.pack.decks.sumOf { it.cards.size })
                        assertEquals(8, result.pack.ankiArchives.single().notes.size)
                        assertEquals(pack.ankiArchives.single().notes.map { it.guid }.toSet(), result.pack.ankiArchives.single().notes.map { it.guid }.toSet())
                        assertEquals(pack.ankiArchives.single().mediaNames.values.toSet(), result.media.map { it.id }.toSet())
                        result.media.forEach { asset -> assertArrayEquals(images.readVerified(asset.id)!!.file.readBytes(), result.image(asset.id).readBytes()) }
                    }
                }
                // Retain actual Android output for independent Anki import, never a user profile.
                exported.file.copyTo(File(outputs, if (modern) "modern.apkg" else "legacy.apkg"), overwrite = true)
                androidx.test.platform.io.PlatformTestStorageRegistry.getInstance().openOutputFile(if (modern) "anki-modern.apkg" else "anki-legacy.apkg").use { output -> exported.file.inputStream().use { it.copyTo(output) } }
            } finally { exported.file.delete() }
        }
        val first = pack.decks.first { it.cards.isNotEmpty() }
        val reviewed = LearningState(first.cards.first().id, first.id, LearningKind.FLASHCARD, System.currentTimeMillis() + 9 * 86400000L, 9, 2300, 6, 1, System.currentTimeMillis() - 1000)
        val progress = adapter.export(pack.copy(learningStates = listOf(reviewed), recallPolicies = listOf(RecallPolicy(RecallScope(RecallScopeKind.CARD, reviewed.itemId), paused = true))), pack.decks.map { it.id }.toSet(), true, true)
        try {
            progress.file.copyTo(File(outputs, "progress.apkg"), overwrite = true)
            androidx.test.platform.io.PlatformTestStorageRegistry.getInstance().openOutputFile("anki-progress.apkg").use { output -> progress.file.inputStream().use { it.copyTo(output) } }
            progress.file.inputStream().use { input -> AnkiFiles(context, images).preview(input, Subject("progress-copy", "Progress"), StudyPack(), null, true).use { candidate ->
                assertTrue(candidate.pack.recallPolicies.single().paused)
                val retained = candidate.pack.learningStates.single { it.repetitions == 6 }
                assertEquals(9, retained.intervalDays); assertEquals(2300, retained.easePermille)
            } }
        } finally { progress.file.delete() }
        assertTrue(context.cacheDir.listFiles()!!.isEmpty())
    }
    @Test fun cancellationAndMissingMediaLeaveNoPartialExport() {
        val pack = imported()
        val exporter = AnkiExporter(context, images)
        try { exporter.export(pack, pack.decks.map { it.id }.toSet(), true, false) { throw java.util.concurrent.CancellationException() }; fail() } catch (_: java.util.concurrent.CancellationException) { }
        assertTrue(context.cacheDir.listFiles()!!.isEmpty())
        val privateImage = images.readVerified(pack.ankiArchives.single().mediaNames.values.first())!!.file
        assertTrue(privateImage.delete())
        try { exporter.export(pack, pack.decks.map { it.id }.toSet(), false, false); fail() } catch (_: IllegalArgumentException) { }
        assertTrue(context.cacheDir.listFiles()!!.isEmpty())
    }
    @Test fun trashedOriginalAnkiArchivesSurviveCleanupFreshBundleRestoreAndModernExport():Unit=runBlocking {
        val pack=imported();val db=Room.inMemoryDatabaseBuilder(instrumentation.targetContext,StudyDatabase::class.java).build()
        val targetRoot=File(root,"restore").apply {check(mkdir())}
        val targetContext=object:ContextWrapper(instrumentation.targetContext){override fun getFilesDir()=File(targetRoot,"files").apply {mkdirs()};override fun getCacheDir()=File(targetRoot,"cache").apply {mkdirs()}}
        val targetDb=Room.inMemoryDatabaseBuilder(instrumentation.targetContext,StudyDatabase::class.java).build()
        try {
            val repo=StudyRepository(db);repo.import(pack);repo.deleteSubject(pack.subjects.single().id)
            assertEquals(0,StorageMaintenance(db,repo,images,com.studyapp.android.features.ai.AiJobStore(context)).clean().archives)
            val deleted=repo.snapshot();assertEquals(pack.ankiArchives,deleted.ankiArchives);assertTrue(deleted.decks.isEmpty())
            val targetImages=ImageStorage(targetContext);val bundles=BundleFiles(targetContext,targetImages);val backup=BundleFiles(context,images).export(deleted)
            try {backup.inputStream().use {input->bundles.preview(input).use {candidate->
                assertEquals(pack.ankiArchives,candidate.pack.ankiArchives)
                bundles.publishImages(candidate);val restoredRepo=StudyRepository(targetDb);restoredRepo.import(candidate.pack)
                assertEquals(0,StorageMaintenance(targetDb,restoredRepo,targetImages,com.studyapp.android.features.ai.AiJobStore(targetContext)).clean().archives)
                RecoveryRepository(targetDb,restoredRepo).restore(deleted.workspace.trash.single().id,"restore-anki",now=300)
                val restored=restoredRepo.snapshot();assertEquals(pack.decks.associateBy {it.id},restored.decks.associateBy {it.id});assertEquals(pack.ankiArchives,restored.ankiArchives)
                pack.ankiArchives.single().mediaNames.values.forEach {id->assertArrayEquals(images.readVerified(id)!!.file.readBytes(),targetImages.readVerified(id)!!.file.readBytes())}
                val exported=AnkiExporter(targetContext,targetImages).export(restored,restored.decks.map {it.id}.toSet(),true,false)
                try {exported.file.inputStream().use {source->AnkiFiles(targetContext,targetImages).preview(source,Subject("again","Again"),StudyPack(),null,false).use {result->
                    assertEquals(13,result.pack.decks.sumOf {it.cards.size});assertEquals(pack.ankiArchives.single().notes.map {it.guid}.toSet(),result.pack.ankiArchives.single().notes.map {it.guid}.toSet())
                }}} finally {exported.file.delete()}
            }}} finally {backup.delete()}
            RecoveryRepository(db,repo).purge(deleted.workspace.trash.single().id,"purge-anki",400)
            assertEquals(1,StorageMaintenance(db,repo,images,com.studyapp.android.features.ai.AiJobStore(context)).clean().archives);assertTrue(repo.snapshot().ankiArchives.isEmpty())
        }finally{targetDb.close();db.close()}
    }

}
