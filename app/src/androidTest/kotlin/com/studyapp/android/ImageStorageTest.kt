package com.studyapp.android

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.data.ImageStorage
import com.studyapp.engine.Portability
import kotlinx.serialization.encodeToString
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.UUID
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class ImageStorageTest {
    private lateinit var root: File
    private lateinit var storage: ImageStorage
    @Before fun setup() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        root = File(app.cacheDir, "image-test-${UUID.randomUUID()}").apply { mkdirs() }
        storage = ImageStorage(object : ContextWrapper(app) { override fun getFilesDir(): File = root })
    }
    @After fun cleanup() { root.deleteRecursively() }
    private fun png(): ByteArray {
        val bitmap = Bitmap.createBitmap(40, 24, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.BLUE)
        return ByteArrayOutputStream().use { output -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, output); bitmap.recycle(); output.toByteArray() }
    }
    private fun reject(block: () -> Unit) { try { block(); fail("Invalid image accepted") } catch (_: IllegalArgumentException) {} }
    @Test fun safeSvgKeepsExactBytesDimensionsAndRepairableIdentity() {
        val bytes = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 100 60\"><rect width=\"100\" height=\"60\" fill=\"#123456\"/></svg>".toByteArray()
        val asset = storage.import(bytes.inputStream(), "diagram.svg")
        assertEquals("image/svg+xml", asset.mimeType); assertEquals(100, asset.width); assertEquals(60, asset.height)
        val content = storage.readVerified(asset.id)!!.file
        assertArrayEquals(bytes, content.readBytes())
        val output = ByteArrayOutputStream(); storage.export(asset.id, output); assertArrayEquals(bytes, output.toByteArray())
        content.writeText("bad")
        assertNull(storage.readVerified(asset.id)); assertEquals(asset.id, storage.import(bytes.inputStream(), "diagram.svg").id)
        assertArrayEquals(bytes, storage.readVerified(asset.id)!!.file.readBytes())
    }
    @Test fun svgScriptsExternalEntitiesResourcesAndCyclesNeverPublish() {
        listOf("<script>alert(1)</script>", "<use href=\"https://invalid.example/x\"/>", "<use id=\"self\" href=\"#self\"/>", "<rect onload=\"alert(1)\"/>").forEach { body ->
            reject { storage.import("<svg xmlns=\"http://www.w3.org/2000/svg\">$body</svg>".toByteArray().inputStream(), "unsafe.svg") }
        }
        reject { storage.import("<!DOCTYPE svg SYSTEM \"file:///etc/passwd\"><svg xmlns=\"http://www.w3.org/2000/svg\"/>".toByteArray().inputStream(), "external.svg") }
        assertTrue(File(root, "study-media").list()!!.isEmpty())
    }
    @Test fun deduplicatesExactBytesAndRoundTripsWithoutUsingNameAsPath() {
        val data = png()
        val first = storage.import(data.inputStream(), "../../lecture.png")
        val second = storage.import(data.inputStream(), "Renamed.jpg")
        assertEquals(first.id, second.id)
        assertEquals("image/png", second.mimeType)
        assertEquals(40, second.width); assertEquals(24, second.height)
        val output = ByteArrayOutputStream(); storage.export(first.id, output)
        assertArrayEquals(data, output.toByteArray())
        assertEquals(listOf(first.id), File(root, "study-media").list()!!.toList())
        assertNull(storage.readVerified("../../lecture.png"))
        assertEquals("../../lecture.png", storage.readVerified(first.id)!!.asset.name)
    }
    @Test fun rejectsSpoofedEmptyBrokenAndHugeInputsWithoutPublishingFiles() {
        reject { storage.import(byteArrayOf().inputStream(), "empty.png") }
        reject { storage.import("<svg onload='alert(1)'></svg>".byteInputStream(), "looks-like.png") }
        reject { storage.import(png().take(25).toByteArray().inputStream(), "broken.png") }
        val huge = object : InputStream() {
            private var remaining = 21 * 1024 * 1024
            override fun read(): Int = if (remaining-- > 0) 0 else -1
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (remaining <= 0) return -1
                val n = minOf(remaining, len); b.fill(0, off, off + n); remaining -= n; return n
            }
        }
        reject { storage.import(huge, "huge.png") }
        assertTrue(File(root, "study-media").list()!!.isEmpty())
    }
    @Test fun cancellationLeavesNoPartialObjectAndCallerRetainsStreamOwnership() {
        var closed = false
        val stream = object : ByteArrayInputStream(png()) { override fun close() { closed = true; super.close() } }
        try { storage.import(stream, "test.png") { throw java.util.concurrent.CancellationException() }; fail("Cancellation swallowed") }
        catch (_: java.util.concurrent.CancellationException) {}
        assertFalse(closed)
        assertTrue(File(root, "study-media").list()!!.isEmpty())
        stream.close()
    }
    @Test fun corruptionIsDetectedAndMatchingValidatedBytesRepairTheSameIdentity() {
        val data = png(); val image = storage.import(data.inputStream(), "test.png")
        val file = storage.readVerified(image.id)!!.file
        file.writeBytes(data.clone().apply { this[lastIndex] = (this[lastIndex].toInt() xor 1).toByte() })
        assertNull(storage.readVerified(image.id))
        reject { storage.export(image.id, ByteArrayOutputStream()) }
        val repaired = storage.import(data.inputStream(), "test.png")
        assertEquals(image.id, repaired.id)
        assertArrayEquals(data, storage.readVerified(image.id)!!.open().use { it.readBytes() })
    }
    @Test fun incorrectMetadataAndMissingContentAreRepairableWithoutDeletingTheObjectFolder() {
        val data = png(); val image = storage.import(data.inputStream(), "test.png")
        val content = storage.readVerified(image.id)!!.file
        val metadata = File(content.parentFile, "metadata.json")
        metadata.writeText(Portability.json.encodeToString(image.copy(width = image.width + 1)), Charsets.UTF_8)
        assertNull(storage.readVerified(image.id))
        storage.import(data.inputStream(), "test.png")
        assertEquals(image, storage.readVerified(image.id)!!.asset)
        assertTrue(content.delete())
        assertNull(storage.readVerified(image.id))
        storage.import(data.inputStream(), "test.png")
        assertArrayEquals(data, storage.readVerified(image.id)!!.open().use { it.readBytes() })
    }
    @Test fun printPinsPreventCleanupUntilTheWholeAdapterLifetimeEnds() {
        val image=storage.importLeased(png().inputStream(),"Figure.png","draft")
        storage.pinForPrint("print-session",setOf(image.id));storage.releaseLease("draft")
        assertEquals(0,storage.reclaim(emptySet()).removed);assertNotNull(storage.readVerified(image.id))
        storage.releaseLease("print-session");assertEquals(1,storage.reclaim(emptySet()).removed)
    }
    @Test fun missingOrExcessivePrintImagesCannotLeaveAPartialPin() {
        val image=storage.importLeased(png().inputStream(),"Figure.png","draft")
        reject {storage.pinForPrint("print-session",setOf(image.id,"f".repeat(64)))}
        reject {storage.pinForPrint("print-session",(1..201).map {it.toString(16).padStart(64,'0')}.toSet())}
        storage.releaseLease("draft");assertEquals(1,storage.reclaim(emptySet()).removed)
    }
    @Test fun interruptedProcessPrintPinsAreReleasedWithoutRemovingLivePrintsOrDrafts() {
        val image=storage.importLeased(png().inputStream(),"Figure.png","draft")
        val live="print-${UUID.randomUUID()}";val interrupted="print-${UUID.randomUUID()}"
        val journal=com.studyapp.android.data.MediaLeases(root)
        journal.acquire(interrupted,image.id) // Persisted fixture from an earlier process.
        storage.pinForPrint(live,setOf(image.id));storage.recoverInterruptedPrintPins()
        assertFalse(journal.read().owners.containsKey(interrupted));assertTrue(journal.read().owners.containsKey(live));assertTrue(journal.read().owners.containsKey("draft"))
        storage.releaseLease("draft");assertEquals(0,storage.reclaim(emptySet()).removed)
        storage.releaseLease(live);assertEquals(1,storage.reclaim(emptySet()).removed)
    }

}
