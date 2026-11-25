package com.studyapp.engine

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.junit.*
import org.junit.Assert.*

class StudyBundleTest {
    private lateinit var parent: File
    private val bytes = "Synthetic image fixture bytes".toByteArray()
    private val id = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    private val image get() = MediaAsset(id, "diagram.png", "image/png", bytes.size.toLong(), 30, 20)
    private val pack get() = StudyPack(subjects = listOf(Subject("subject", "Biology")), notes = listOf(Note("note", "subject", title = "Cells", markdown = "![Cell](media:$id)\n\\(x^2\\)")), preferences = Preferences())
    @Before fun setup() { parent = Files.createTempDirectory("bundle-test-").toFile() }
    @After fun cleanup() { parent.deleteRecursively() }
    private fun encoded(p: StudyPack = pack): ByteArray = ByteArrayOutputStream().use { output -> StudyBundle.write(p, listOf(image), { bytes.inputStream() }, output); output.toByteArray() }
    private fun changed(input: ByteArray, transform: (MutableMap<String, ByteArray>) -> Unit): ByteArray {
        val files = linkedMapOf<String, ByteArray>()
        ZipInputStream(input.inputStream()).use { zip -> while (true) { val entry = zip.nextEntry ?: break; files[entry.name] = zip.readBytes() } }
        transform(files)
        return ByteArrayOutputStream().use { output -> ZipOutputStream(output).use { zip -> files.forEach { (name, data) -> zip.putNextEntry(ZipEntry(name)); zip.write(data); zip.closeEntry() } }; output.toByteArray() }
    }
    private fun reject(input: ByteArray) {
        try { StudyBundle.read(input.inputStream(), parent).close(); fail("Invalid bundle accepted") }
        catch (_: IllegalArgumentException) {} catch (_: java.io.IOException) {}
        assertTrue(parent.list()!!.isEmpty())
    }
    @Test fun fullContentPreferencesAndExactMediaRoundTrip() {
        StudyBundle.read(encoded().inputStream(), parent).use { candidate ->
            assertEquals(pack, candidate.pack); assertEquals(listOf(image), candidate.media)
            assertArrayEquals(bytes, candidate.image(id).readBytes())
        }
        assertTrue(parent.list()!!.isEmpty())
    }
    @Test fun mediaInDeletedSourceHistoricalSnapshotsIsStillRequired() {
        val snapshot = LearningSnapshot("old-card", "deleted-deck", "deleted-subject", LearningKind.FLASHCARD, "Old deck", "![Old](media:$id)", "answer")
        val history = StudyPack(learningEvents = listOf(LearningEvent(snapshot = snapshot, rating = Rating.GOOD, at = 1000, nextDueAt = null, scheduled = false)))
        assertEquals(setOf(id), StudyBundle.mediaIds(history))
        StudyBundle.read(encoded(history).inputStream(), parent).use { assertEquals(history, it.pack) }
    }
    @Test fun rejectsChangedLibraryMediaMissingFilesAndUnexpectedPayloads() {
        val data = encoded()
        reject(changed(data) { it["library.json"] = "{}".toByteArray() })
        reject(changed(data) { it["media/$id"] = ByteArray(bytes.size) })
        reject(changed(data) { it.remove("media/$id") })
        reject(changed(data) { it["extra.js"] = "alert(1)".toByteArray() })
        reject(changed(data) { it["manifest.json"] = it.getValue("manifest.json").toString(Charsets.UTF_8).replace("\"version\": 1", "\"version\": 999").toByteArray() })
    }
    @Test fun exportRequiresCompleteReferencesAndMatchingBytesAndKeepsCallerOutputOpen() {
        try { StudyBundle.write(pack, emptyList(), { error("Not called") }, ByteArrayOutputStream()); fail("Missing image accepted") } catch (_: IllegalArgumentException) {}
        try { StudyBundle.write(pack, listOf(image), { ByteArray(bytes.size).inputStream() }, ByteArrayOutputStream()); fail("Corrupt image accepted") } catch (_: IllegalArgumentException) {}
        var closed = false
        val output = object : ByteArrayOutputStream() { override fun close() { closed = true; super.close() } }
        StudyBundle.write(pack, listOf(image), { bytes.inputStream() }, output)
        assertFalse(closed)
        StudyBundle.read(output.toByteArray().inputStream(), parent).close()
    }
    @Test fun codeExamplesAreNotAttachmentsAndCancellationPropagates() {
        assertTrue(StudyBundle.mediaIds(pack.copy(notes = listOf(pack.notes.single().copy(markdown = "`![Example](media:$id)`")))).isEmpty())
        try { StudyBundle.read(encoded().inputStream(), parent) { throw java.util.concurrent.CancellationException() }; fail("Cancellation swallowed") }
        catch (_: java.util.concurrent.CancellationException) {}
        assertTrue(parent.list()!!.isEmpty())
    }
}
