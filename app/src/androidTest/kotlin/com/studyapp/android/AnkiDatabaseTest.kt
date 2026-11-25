package com.studyapp.android

import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.github.luben.zstd.ZstdInputStream
import com.studyapp.android.data.AnkiDatabase
import com.studyapp.android.data.AnkiSqlite
import com.studyapp.engine.*
import java.io.File
import kotlinx.coroutines.CancellationException
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class AnkiDatabaseTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val files = mutableListOf<File>()
    private fun file(): File = File.createTempFile("anki-reader-test-", ".sqlite", instrumentation.targetContext.cacheDir).also { files += it }
    @After fun cleanup() { files.forEach { it.delete() } }
    private fun fixture(name: String): File = file().also { target ->
        instrumentation.context.assets.open("anki/$name").use { source -> ZstdInputStream(source).use { input ->
            target.outputStream().use { output ->
                val buffer = ByteArray(32 * 1024); var total = 0
                while (true) { val count = input.read(buffer); if (count == -1) break; total += count; require(total <= 32 * 1024 * 1024); output.write(buffer, 0, count) }
            }
        } }
    }
    private fun rejects(block: () -> Unit) { try { block(); fail("Invalid Anki input accepted") } catch (_: IllegalArgumentException) {} }
    @Test fun independentLegacyAndModernDatabasesHaveIdenticalModelsNotesCardsAndDeckPaths() {
        val legacy = AnkiDatabase.read(fixture("legacy-collection.zst"))
        val modern = AnkiDatabase.read(fixture("modern-collection.zst"))
        assertEquals(8, modern.notes.size); assertEquals(13, modern.cards.size)
        assertEquals(legacy, modern)
        assertTrue(modern.decks.values.contains("Science::Biology"))
        modern.cards.forEach { card ->
            val note = modern.notes.getValue(card.noteId); val model = modern.models.getValue(note.modelId)
            val rendered = AnkiTemplates.render(model, note, if (model.cloze) 0 else card.ordinal, if (model.cloze) card.ordinal + 1 else null, modern.decks.getValue(card.deckId))
            assertTrue(rendered.front.isNotBlank()); assertTrue(rendered.back.isNotBlank())
        }
    }
    @Test fun largeUnicodeTextReadsExactlyWithoutCursorWindowOverflowAndCancellationPropagates() {
        val target = file(); val source = "🧠हिंदी".repeat(150_000)
        SQLiteDatabase.openOrCreateDatabase(target, null).use { db ->
            db.execSQL("CREATE TABLE notes(id INTEGER PRIMARY KEY,flds TEXT)")
            db.execSQL("INSERT INTO notes(id,flds) VALUES(?,?)", arrayOf<Any>(1, source))
        }
        AnkiSqlite(target).use { db ->
            assertEquals(source, db.text("notes", "flds", mapOf("id" to 1L), 2_000_000))
            rejects { db.text("notes", "flds", mapOf("id" to 1L), 100) }
            var calls = 0
            try { db.text("notes", "flds", mapOf("id" to 1L), 2_000_000) { if (++calls == 3) throw CancellationException("Stop") }; fail("Cancellation swallowed") }
            catch (_: CancellationException) {}
        }
    }
    @Test fun embeddedNulWrongTypesDuplicateRowsAndViewsCannotMasqueradeAsValidValues() {
        val target = file()
        SQLiteDatabase.openOrCreateDatabase(target, null).use { db ->
            db.execSQL("CREATE TABLE notes(id INTEGER,flds)")
            db.execSQL("INSERT INTO notes VALUES(1,?)", arrayOf("before\u0000after"))
            db.execSQL("INSERT INTO notes VALUES(2,?)", arrayOf(byteArrayOf(1, 2)))
            db.execSQL("INSERT INTO notes VALUES(3,'duplicate'),(3,'duplicate')")
            db.execSQL("CREATE VIEW cards AS SELECT id FROM notes")
        }
        AnkiSqlite(target).use { db ->
            for (id in 1L..3L) rejects { db.text("notes", "flds", mapOf("id" to id), 100) }
            rejects { db.scan("cards", "id").close() }
            rejects { db.text("notes", "flds`", mapOf("id" to 1), 100) }
            rejects { db.text("notes", "flds", mapOf("id OR 1" to 1), 100) }
        }
    }
    @Test fun malformedCollectionReferencesAndUnknownSchemaFailBeforeAnyImport() {
        val target = fixture("modern-collection.zst")
        SQLiteDatabase.openDatabase(target.path, null, SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.NO_LOCALIZED_COLLATORS).use { db -> db.execSQL("UPDATE cards SET nid=999999999999") }
        rejects { AnkiDatabase.read(target) }
        val other = fixture("legacy-collection.zst")
        SQLiteDatabase.openDatabase(other.path, null, SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.NO_LOCALIZED_COLLATORS).use { db -> db.execSQL("UPDATE col SET ver=999") }
        rejects { AnkiDatabase.read(other) }
    }
}
