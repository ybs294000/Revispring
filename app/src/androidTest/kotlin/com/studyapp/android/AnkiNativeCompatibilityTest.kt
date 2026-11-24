package com.studyapp.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.github.luben.zstd.ZstdInputStream
import com.studyapp.engine.AnkiWire
import com.studyapp.engine.newId
import com.studyapp.android.data.AnkiSqlite
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class AnkiNativeCompatibilityTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private fun decompress(name: String): ByteArray = instrumentation.context.assets.open("anki/$name").use { source ->
        ZstdInputStream(source).use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(32 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                check(output.size().toLong() + count <= 32 * 1024 * 1024) { "Oversized test archive" }
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        }
    }
    @Test fun independentlyGeneratedModernIndexDecompressesWithoutAdvertisedFrameSize() {
        val entries = AnkiWire.mediaIndex(decompress("modern-media.zst"))
        assertEquals(setOf("diagram 100%.png", "diagram.svg", "pronunciation.wav"), entries.map { it.name }.toSet())
        assertTrue(entries.all { it.sha1.size == 20 })
    }
    @Test fun independentlyGeneratedModernDatabaseIsReadableByAndroidSqlite() {
        val bytes = decompress("modern-collection.zst")
        assertEquals("SQLite format 3\u0000", String(bytes.copyOfRange(0, 16), Charsets.US_ASCII))
        val file = File(instrumentation.targetContext.cacheDir, "anki-test-${newId()}.db")
        try {
            file.writeBytes(bytes)
            val db = AnkiSqlite(file)
            try {
                db.scan("notes", "id").use { assertEquals(8, it.count) }
                db.scan("cards", "id").use { assertEquals(13, it.count) }
                db.scan("decks", "name").use { cursor ->
                    val names = mutableListOf<String>()
                    while (cursor.moveToNext()) names += cursor.getString(0)
                    assertTrue(names.any { it.contains("Science") && it.contains("Biology") })
                }
            } finally { db.close() }
        } finally { file.delete() }
    }
}
