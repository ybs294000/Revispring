package com.studyapp.android

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.github.luben.zstd.Zstd
import com.github.luben.zstd.ZstdInputStream
import com.studyapp.android.data.AnkiFiles
import com.studyapp.android.data.ImageStorage
import com.studyapp.engine.*
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class AnkiFilesTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var root: File
    private lateinit var context: Context
    private lateinit var images: ImageStorage
    private lateinit var adapter: AnkiFiles
    private val subject = Subject("anki-target", "Imported study")
    @Before fun setup() {
        root = File(instrumentation.targetContext.cacheDir, "anki-package-test-${newId()}").apply { mkdirs() }
        context = object : ContextWrapper(instrumentation.targetContext) {
            override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }
            override fun getCacheDir(): File = File(root, "cache").apply { mkdirs() }
        }
        images = ImageStorage(context); adapter = AnkiFiles(context, images)
    }
    @After fun cleanup() { root.deleteRecursively() }
    private fun fixture(name: String) = instrumentation.context.assets.open("anki/$name").use { it.readBytes() }
    private fun preview(bytes: ByteArray, keep: Boolean = false, existing: StudyPack = StudyPack()) =
        adapter.preview(bytes.inputStream(), subject, existing, null, keep, now = 1_795_600_000_000)
    private fun mutate(bytes: ByteArray, edit: (MutableMap<String, ByteArray>) -> Unit): ByteArray {
        val entries = linkedMapOf<String, ByteArray>()
        ZipInputStream(bytes.inputStream()).use { zip -> while (true) { val entry = zip.nextEntry ?: break; entries[entry.name] = zip.readBytes() } }
        edit(entries)
        return ByteArrayOutputStream().use { out -> ZipOutputStream(out).use { zip -> entries.forEach { (name, data) -> zip.putNextEntry(ZipEntry(name)); zip.write(data); zip.closeEntry() } }; out.toByteArray() }
    }
    private fun reject(bytes: ByteArray) {
        try { preview(bytes).close(); fail("Invalid APKG accepted") } catch (_: IllegalArgumentException) {} catch (_: java.io.IOException) {}
        assertTrue(context.cacheDir.list()!!.isEmpty())
        assertFalse(File(context.filesDir, "study-media").exists())
    }
    @Test fun allIndependentPackagesPreviewIdenticalCardsWithExactPngSvgAndExplicitCompatibilityWarnings() {
        var ids: Set<String>? = null
        val archiveIds = mutableMapOf<String, MutableSet<String>>()
        for (kind in listOf("legacy", "modern")) for (schedule in listOf("content", "scheduled")) {
            preview(fixture("$kind-$schedule.apkg"), true).use { candidate ->
                assertEquals(13, candidate.pack.decks.sumOf { it.cards.size })
                assertEquals(8, candidate.pack.ankiArchives.single().notes.size)
                val current = candidate.pack.decks.flatMap { it.cards }.map { it.id }.toSet()
                if (ids == null) ids = current else assertEquals(ids, current)
                archiveIds.getOrPut(schedule) { mutableSetOf() } += candidate.pack.ankiArchives.single().id
                assertEquals(setOf("image/png", "image/svg+xml"), candidate.media.map { it.mimeType }.toSet())
                assertTrue(candidate.warnings.any { it.contains("pronunciation.wav") })
                assertTrue(candidate.warnings.any { it.contains("Active") || it.contains("Executable") })
                candidate.media.forEach { asset ->
                    assertEquals(asset, images.inspect(candidate.image(asset.id), asset.name))
                    assertNull(images.readVerified(asset.id)) // previews never publish
                }
            }
            assertTrue(context.cacheDir.list()!!.isEmpty())
        }
        assertTrue(archiveIds.values.all { it.size == 1 })
    }
    @Test fun corruptedOrMissingLegacyMediaAndUnsafeMetadataNamesRejectBeforePublication() {
        val bytes = fixture("legacy-content.apkg")
        fun imageKey(entries: Map<String, ByteArray>) = Portability.json.parseToJsonElement(String(entries.getValue("media"), Charsets.UTF_8)).jsonObject.entries.first { it.value.jsonPrimitive.content.endsWith(".png") }.key
        reject(mutate(bytes) { it[imageKey(it)] = byteArrayOf(1, 2, 3) })
        reject(mutate(bytes) { it.remove(imageKey(it)) })
        reject(mutate(bytes) { entries ->
            val index = Portability.json.parseToJsonElement(String(entries.getValue("media"), Charsets.UTF_8)).jsonObject
            entries["media"] = JsonObject(index + (imageKey(entries) to JsonPrimitive("../outside.png"))).toString().toByteArray()
        })
    }
    @Test fun currentTransportChecksUncompressedMediaChecksumInsteadOfTrustingZipCrcAlone() {
        val bytes = fixture("modern-content.apkg")
        reject(mutate(bytes) { entries ->
            val index = ZstdInputStream(entries.getValue("media").inputStream()).use { AnkiWire.mediaIndex(it.readBytes()) }
            val ordinal = index.indexOfFirst { it.name.endsWith(".png") }.toString()
            val decoded = ZstdInputStream(entries.getValue(ordinal).inputStream()).use { it.readBytes() }
            decoded[decoded.lastIndex] = (decoded.last().toInt() xor 1).toByte()
            entries[ordinal] = Zstd.compress(decoded)
        })
    }
    @Test fun cancellationCleansAllPrivateStagingAndCallerRetainsStreamOwnership() {
        var closed = false; var checks = 0
        val stream = object : ByteArrayInputStream(fixture("modern-content.apkg")) { override fun close() { closed = true; super.close() } }
        try {
            adapter.preview(stream, subject, StudyPack(), null, false) { if (++checks == 5) throw java.util.concurrent.CancellationException() }
            fail("Cancellation swallowed")
        } catch (_: java.util.concurrent.CancellationException) {}
        assertFalse(closed); stream.close()
        assertTrue(context.cacheDir.list()!!.isEmpty())
    }
}
