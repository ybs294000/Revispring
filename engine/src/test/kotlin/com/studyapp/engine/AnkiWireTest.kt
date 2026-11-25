package com.studyapp.engine

import org.junit.Assert.*
import org.junit.Test

class AnkiWireTest {
    private fun fixture(name: String) = javaClass.getResourceAsStream("/anki/$name")!!.use { it.readBytes() }
    private fun rejects(block: () -> Unit) { try { block(); fail("Expected rejection") } catch (_: IllegalArgumentException) {} }
    @Test fun readsIndependentAnkiPackageMetadata() {
        assertEquals(3, AnkiWire.packageVersion(fixture("modern-meta.bin")))
        assertEquals(2, AnkiWire.packageVersion(fixture("legacy-meta.bin")))
        rejects { AnkiWire.packageVersion(byteArrayOf(8, 4)) }
        rejects { AnkiWire.packageVersion(byteArrayOf(8, 3, 8, 3)) }
    }
    @Test fun readsAndReencodesIndependentAnkiMediaIndex() {
        val bytes = fixture("modern-media.bin")
        val media = AnkiWire.mediaIndex(bytes)
        assertEquals(setOf("diagram 100%.png", "diagram.svg", "pronunciation.wav"), media.map { it.name }.toSet())
        assertTrue(media.all { it.sha1.size == 20 && it.size > 0 })
        assertArrayEquals(bytes, AnkiWire.encodeMediaIndex(media))
    }
    @Test fun safelySkipsUnknownOrdinaryFields() {
        val fields = AnkiWire.fields(byteArrayOf(8, 3, 17, 0, 0, 0, 0, 0, 0, 0, 0, 29, 0, 0, 0, 0, 34, 1, 42))
        assertEquals(2, fields.size)
        assertEquals(3L, fields.first().integer)
        assertArrayEquals(byteArrayOf(42), fields.last().bytes)
    }
    @Test fun fixedWidthKnownPropertiesCannotDisappearIntoOptionalDefaults() {
        rejects { AnkiWire.packageVersion(byteArrayOf(8, 3, 9) + ByteArray(8)) }
        rejects { AnkiWire.packageVersion(byteArrayOf(9) + ByteArray(8)) }
        val fields = AnkiWire.fields(byteArrayOf(9) + ByteArray(8), includeFixedFields = true)
        assertEquals(1, fields.single().number); assertNull(fields.single().integer); assertNull(fields.single().bytes)
        // Valid length-delimited media name/hash, but size is incorrectly fixed64.
        val entry = byteArrayOf(10, 1, 120, 17) + ByteArray(8) + byteArrayOf(26, 20) + ByteArray(20)
        rejects { AnkiWire.mediaIndex(byteArrayOf(10, entry.size.toByte()) + entry) }
    }
    @Test fun rejectsMalformedLengthsKeysVarintsGroupsAndTruncation() {
        listOf(byteArrayOf(0), byteArrayOf(8), byteArrayOf(10, 127), byteArrayOf(11), byteArrayOf(9, 0), byteArrayOf(13, 0), byteArrayOf(8) + ByteArray(10) { 255.toByte() }).forEach { bytes -> rejects { AnkiWire.fields(bytes) } }
        rejects { AnkiWire.fields(byteArrayOf(8, 1, 8, 2), 1) }
        rejects { AnkiWire.fields(ByteArray(AnkiWire.MAX_INDEX_BYTES + 1)) }
    }
    @Test fun rejectsMediaTraversalDuplicatesAndInvalidHashes() {
        val valid = AnkiMediaEntry("x.png", 50, ByteArray(20))
        rejects { AnkiWire.encodeMediaIndex(listOf(valid.copy(name = "../x.png"))) }
        rejects { AnkiWire.encodeMediaIndex(listOf(valid.copy(name = "x\\y"))) }
        rejects { AnkiWire.encodeMediaIndex(listOf(valid.copy(sha1 = ByteArray(19)))) }
        rejects { AnkiWire.encodeMediaIndex(listOf(valid, valid)) }
        rejects { AnkiWire.encodeMediaIndex(listOf(valid.copy(size = -1))) }
    }
}
