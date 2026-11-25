package com.studyapp.engine

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CancellationException
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.*
import org.junit.Assert.*

class SafeZipTest {
    private lateinit var parent: File
    @Before fun setup() { parent = Files.createTempDirectory("safe-zip-test").toFile() }
    @After fun cleanup() { parent.deleteRecursively() }
    private fun zip(vararg entries: Pair<String, ByteArray>, stored: Boolean = false): ByteArray = ByteArrayOutputStream().use { bytes ->
        ZipOutputStream(bytes).use { zip -> entries.forEach { (name, data) ->
            val entry = ZipEntry(name)
            if (stored) { entry.method = ZipEntry.STORED; entry.size = data.size.toLong(); entry.compressedSize = data.size.toLong(); entry.crc = CRC32().apply { update(data) }.value }
            zip.putNextEntry(entry); zip.write(data); zip.closeEntry()
        } }; bytes.toByteArray()
    }
    private fun reject(bytes: ByteArray, limits: ArchiveLimits = ArchiveLimits()) {
        try { SafeZip.stage(bytes.inputStream(), parent, limits).close(); fail("Unsafe archive accepted") }
        catch (_: IllegalArgumentException) {} catch (_: java.io.IOException) {}
        assertTrue("Staging was leaked", parent.list()!!.isEmpty())
    }
    @Test fun preservesRelativeNamesBytesAndUnicodeThenCleansStaging() {
        val text = "![diagram](assets/diagram%20100%25.png)\n# Biology".toByteArray()
        val image = byteArrayOf(0, 3, 9, 127, -1)
        SafeZip.stage(zip("Notes/" to byteArrayOf(), "Notes/细胞.md" to text, "Notes/assets/diagram 100%.png" to image).inputStream(), parent).use { staged ->
            assertEquals(setOf("Notes/细胞.md", "Notes/assets/diagram 100%.png"), staged.files.keys)
            assertArrayEquals(text, staged.files.getValue("Notes/细胞.md").readBytes())
            assertArrayEquals(image, staged.files.getValue("Notes/assets/diagram 100%.png").readBytes())
            assertEquals((text.size + image.size).toLong(), staged.expandedBytes)
        }
        assertTrue(parent.list()!!.isEmpty())
    }
    @Test fun rejectsTraversalAbsoluteDriveBackslashAndAmbiguousNames() {
        listOf("../outside.md", "/outside.md", "C:/outside.md", "a/../../b", "a\\b.md", "a//b.md", "./a.md").forEach { reject(zip(it to byteArrayOf(1))) }
        reject(zip("A.md" to byteArrayOf(1), "a.md" to byteArrayOf(2)))
        reject(zip("é.md" to byteArrayOf(1), "e\u0301.md" to byteArrayOf(2)))
        reject(zip("Folder/one.md" to byteArrayOf(1), "folder/two.md" to byteArrayOf(2)))
        reject(zip("a" to byteArrayOf(1), "a/b" to byteArrayOf(2)))
    }
    @Test fun enforcesActualInputEntryTotalCountAndExpansionBounds() {
        val data = zip("one.md" to ByteArray(1000), "two.md" to ByteArray(1000))
        reject(data, ArchiveLimits(compressedBytes = 10))
        reject(data, ArchiveLimits(entryBytes = 900))
        reject(data, ArchiveLimits(expandedBytes = 1500))
        reject(data, ArchiveLimits(entries = 1))
        reject(data, ArchiveLimits(expansionRatio = 2))
    }
    @Test fun rejectsTruncationAndBadCrcEvenForStoredEntries() {
        val data = zip("one.md" to "UniquePayloadContent".toByteArray(), stored = true)
        reject(data.copyOf(data.size - 15))
        val corrupt = data.clone()
        val start = 30 + "one.md".length
        corrupt[start] = (corrupt[start].toInt() xor 1).toByte()
        reject(corrupt)
    }
    @Test fun cancellationCleansStagingWithoutClosingCallerStreamOrDeletingOtherData() {
        val sentinel = File(parent, "keep").apply { writeText("existing") }
        var closed = false
        val stream = object : java.io.ByteArrayInputStream(zip("one" to ByteArray(50_000))) { override fun close() { closed = true; super.close() } }
        var checks = 0
        try { SafeZip.stage(stream, parent) { if (++checks == 4) throw CancellationException() }; fail("Cancellation swallowed") }
        catch (_: CancellationException) {}
        assertFalse(closed)
        assertEquals(listOf("keep"), parent.list()!!.toList())
        assertEquals("existing", sentinel.readText())
    }
}
