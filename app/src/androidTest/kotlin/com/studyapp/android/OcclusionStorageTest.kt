package com.studyapp.android

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.data.*
import com.studyapp.engine.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(AndroidJUnit4::class) class OcclusionStorageTest {
    private val real = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var root: File
    private fun context(name: String): Context {
        val folder = File(root, name).apply { check(mkdir()) }
        val cache = File(folder, "cache").apply { check(mkdir()) }
        return object: ContextWrapper(real) { override fun getFilesDir() = folder; override fun getCacheDir() = cache }
    }
    @Before fun setup() { root = File(real.cacheDir, "occlusion-test-${newId()}"); check(root.mkdir()) }
    @After fun cleanup() { check(root.canonicalFile.parentFile == real.cacheDir.canonicalFile); root.deleteRecursively() }
    private fun bytes(): ByteArray {
        val image = Bitmap.createBitmap(100, 80, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }
        return try { ByteArrayOutputStream().also { image.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray() } finally { image.recycle() }
    }
    private fun plan(id: String) = ImageOcclusion(id, listOf(OcclusionRegion(1, 2500, 2500, 7500, 7500, "Nucleus"), OcclusionRegion(2, 0, 0, 1000, 1000, "Corner")))
    @Test fun masksCoverExactPixelsKeepOriginalBytesAndReuseUnchangedGeometry() {
        val ctx = context("source"); val images = ImageStorage(ctx); val original = bytes(); val asset = images.importLeased(original.inputStream(), "Diagram.png", "draft")
        val renderer = OcclusionRenderer(images, ctx); val prepared = renderer.prepare(plan(asset.id), "draft")
        val bitmap = BitmapFactory.decodeFile(images.readVerified(prepared.maskedImages.getValue(1))!!.file.path)
        try {
            assertEquals(OcclusionRenderer.MASK_COLOR, bitmap.getPixel(50, 40)); assertEquals(Color.GREEN, bitmap.getPixel(24, 40)); assertEquals(Color.GREEN, bitmap.getPixel(75, 40))
        } finally { bitmap.recycle() }
        assertArrayEquals(original, images.readVerified(asset.id)!!.open().use { it.readBytes() })
        val edited = prepared.copy(regions = prepared.regions.map { it.copy(answer = it.answer + " updated") })
        assertEquals(prepared.maskedImages, renderer.prepare(edited, "draft").maskedImages)
        val changed = prepared.copy(regions = prepared.regions.map { if(it.ordinal == 1) it.copy(left = 1000) else it })
        assertNotEquals(prepared.maskedImages[1], renderer.prepare(changed, "draft").maskedImages[1])
    }
    @Test fun partialNativeGroupsAndHistoryKeepAllRequiredImagesThroughCleanupAndFreshBundleRestore(): Unit = runBlocking {
        val source = context("source"); val images = ImageStorage(source); val asset = images.importLeased(bytes().inputStream(), "Diagram.png", "draft")
        val prepared = OcclusionRenderer(images, source).prepare(plan(asset.id), "draft")
        val cards = NativeCards.generate(NativeCardSource("image", NativeCardMode.IMAGE_OCCLUSION, "Name the covered structure", "", occlusion = prepared))
        val deck = Deck("d", "s", title = "Diagrams", cards = cards.take(1))
        val item = LearningCatalog.items(listOf(deck), emptyList(), emptyList()).single()
        val pack = StudyPack(subjects = listOf(Subject("s", "S")), decks = listOf(deck), learningEvents = listOf(LearningEvent("event", item, rating = Rating.GOOD, at = 100, nextDueAt = null, scheduled = false)))
        images.releaseLease("draft"); images.reclaim(StudyBundle.mediaIds(pack))
        prepared.maskedImages.values.forEach { assertNotNull(images.readVerified(it)) }
        val exported = BundleFiles(source, images).export(pack)
        val destination = context("destination"); val targetImages = ImageStorage(destination); val bundles = BundleFiles(destination, targetImages)
        val db = Room.inMemoryDatabaseBuilder(real, StudyDatabase::class.java).build()
        try {
            exported.inputStream().use { input -> bundles.preview(input).use { candidate ->
                assertEquals(3, candidate.media.size); bundles.publishImages(candidate); val repo = StudyRepository(db); repo.import(candidate.pack); assertEquals(pack, repo.snapshot())
                val mask = prepared.maskedImages.getValue(1); assertArrayEquals(images.readVerified(mask)!!.open().use { it.readBytes() }, targetImages.readVerified(mask)!!.open().use { it.readBytes() })
            } }
            val historyOnly = pack.copy(subjects = emptyList(), decks = emptyList())
            images.reclaim(StudyBundle.mediaIds(historyOnly)); assertNotNull(images.readVerified(asset.id)); assertNotNull(images.readVerified(prepared.maskedImages.getValue(1))); assertNull(images.readVerified(prepared.maskedImages.getValue(2)))
        } finally { db.close(); exported.delete() }
    }
    @Test fun cancellationAndUnsupportedSvgLeaveTheOriginalUntouched() {
        val ctx = context("source"); val images = ImageStorage(ctx); val original = bytes(); val asset = images.importLeased(original.inputStream(), "Diagram.png", "draft")
        val renderer = OcclusionRenderer(images, ctx)
        assertThrows(CancellationException::class.java) { renderer.prepare(plan(asset.id), "draft") { throw CancellationException("cancelled") } }
        assertArrayEquals(original, images.readVerified(asset.id)!!.open().use { it.readBytes() })
        val svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"100\" height=\"80\"><rect width=\"100\" height=\"80\" fill=\"green\"/></svg>"
        val vector = images.importLeased(svg.byteInputStream(), "Diagram.svg", "draft")
        assertThrows(IllegalArgumentException::class.java) { renderer.prepare(plan(vector.id), "draft") }; assertNotNull(images.readVerified(vector.id))
    }
    @Test fun trashedPartialOcclusionKeepsEvenUnusedVariantMasksUntilExplicitPurge():Unit=runBlocking {
        val source=context("trash-source");val images=ImageStorage(source);val asset=images.importLeased(bytes().inputStream(),"Diagram.png","draft")
        val masks=OcclusionRenderer(images,source).prepare(plan(asset.id),"draft")
        val cards=NativeCards.generate(NativeCardSource("occluded",NativeCardMode.IMAGE_OCCLUSION,"Identify","",occlusion=masks)).take(1)
        val deck=Deck("d","s",title="Diagrams",cards=cards)
        val db=Room.inMemoryDatabaseBuilder(real,StudyDatabase::class.java).build();val targetDb=Room.inMemoryDatabaseBuilder(real,StudyDatabase::class.java).build()
        try {
            val repo=StudyRepository(db);repo.save(Subject("s","Science"));ContentRepository(db,repo).save(deck,100);images.releaseLease("draft")
            val ids=setOf(asset.id)+masks.maskedImages.values;val originals=ids.associateWith {images.readVerified(it)!!.file.readBytes()}
            ContentRepository(db,repo).delete(LearningKind.FLASHCARD,"d");assertEquals(0,StorageMaintenance(db,repo,images,com.studyapp.android.features.ai.AiJobStore(source)).clean().media.removed)
            val deleted=repo.snapshot();assertTrue(deleted.decks.isEmpty());assertEquals(ids,StudyBundle.mediaIds(deleted))
            ids.forEach {assertNotNull(images.readVerified(it))}
            val exported=BundleFiles(source,images).export(deleted);val destination=context("trash-destination");val targetImages=ImageStorage(destination);val bundles=BundleFiles(destination,targetImages)
            try {exported.inputStream().use {input->bundles.preview(input).use {candidate->
                assertEquals(3,candidate.media.size);bundles.publishImages(candidate);val targetRepo=StudyRepository(targetDb);targetRepo.import(candidate.pack)
                RecoveryRepository(targetDb,targetRepo).restore(deleted.workspace.trash.single().id,"restore-masks",now=300)
                assertEquals(listOf(deck),targetRepo.snapshot().decks)
                ids.forEach {assertArrayEquals(originals.getValue(it),targetImages.readVerified(it)!!.file.readBytes())}
            }}} finally {exported.delete()}
            RecoveryRepository(db,repo).purge(deleted.workspace.trash.single().id,"purge-masks",400)
            assertEquals(3,StorageMaintenance(db,repo,images,com.studyapp.android.features.ai.AiJobStore(source)).clean().media.removed);ids.forEach {assertNull(images.readVerified(it))}
        }finally{targetDb.close();db.close()}
    }

}
