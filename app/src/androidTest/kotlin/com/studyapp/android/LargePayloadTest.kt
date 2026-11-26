package com.studyapp.android

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.studyapp.android.data.*
import com.studyapp.engine.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class LargePayloadTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    @get:Rule val helper = MigrationTestHelper(instrumentation, StudyDatabase::class.java)
    private fun largeDeck() = Deck(id = "large-deck", subjectId = "subject", title = "Large collection", cards = (0 until 80).map {
        Flashcard(id = "card-$it", front = "Question $it " + "α🧬".repeat(5000), back = "Answer $it " + "β🧠".repeat(10000))
    })
    private fun open(name: String) = Room.databaseBuilder(context, StudyDatabase::class.java, name).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6).build()

    @Test fun largeDeckSurvivesReopenFlowAndUpdate() = runBlocking {
        val name = "large-${newId()}.db"
        var db = open(name)
        try {
            val deck = largeDeck()
            StudyRepository(db).save(Subject("subject", "Subject"))
            ContentRepository(db, StudyRepository(db)).save(deck, 1000)
            assertEquals(deck, StudyRepository(db).library.first().study.decks.single())
            db.contentDao().getDeck(deck.id)!!.payload.also { assertTrue(it.startsWith("@payload:")); assertTrue(it.length < 100) }
            db.close(); db = open(name)
            assertEquals(deck, StudyRepository(db).snapshot().decks.single())
            val changed = deck.copy(title = "Edited large collection", cards = deck.cards.dropLast(1))
            ContentRepository(db, StudyRepository(db)).save(changed, 2000)
            assertEquals(changed, StudyRepository(db).snapshot().decks.single())
            assertTrue(db.payloadDao().parts(db.contentDao().getDeck(deck.id)!!.payload.removePrefix("@payload:")).all { it.text.length <= 128 * 1024 })
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun migrationSplitsExistingMultiMegabyteRowsBeforeCursorReads() = runBlocking {
        val name = "large-migration-${newId()}.db"
        val deck = largeDeck()
        val payload = Portability.json.encodeToString(deck)
        assertTrue(payload.toByteArray().size > 4 * 1024 * 1024)
        helper.createDatabase(name, 2).apply {
            execSQL("INSERT INTO subjects(id,name,archived) VALUES('subject','Subject',0)")
            execSQL("INSERT INTO decks(id,subjectId,payload) VALUES(?,?,?)", arrayOf(deck.id, deck.subjectId, payload))
            close()
        }
        helper.runMigrationsAndValidate(name, 3, true, MIGRATION_2_3).close()
        val db = open(name)
        try {
            val repository = StudyRepository(db)
            assertEquals(deck, repository.snapshot().decks.single())
            // Re-saving the identical digest must reuse the migration's Unicode chunk layout.
            ContentRepository(db, repository).save(deck, 2000)
            assertEquals(deck, repository.snapshot().decks.single())
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun missingOrCorruptChunksFailInsteadOfReturningPartialContent() = runBlocking {
        val name = "large-corrupt-${newId()}.db"
        val db = open(name)
        try {
            val repository = StudyRepository(db)
            repository.save(Subject("subject", "Subject"))
            ContentRepository(db, repository).save(largeDeck(), 1000)
            val digest = db.contentDao().allDeck().single().payload.removePrefix("@payload:")
            db.openHelper.writableDatabase.execSQL("UPDATE payload_parts SET text = 'corrupt' WHERE digest = ? AND ordinal = 0", arrayOf(digest))
            try { repository.snapshot(); fail("Corruption must be detected") } catch (expected: IllegalArgumentException) { assertTrue(expected.message!!.contains("checksum")) }
            db.openHelper.writableDatabase.execSQL("DELETE FROM payload_parts WHERE digest = ? AND ordinal = 1", arrayOf(digest))
            try { repository.snapshot(); fail("Missing chunk must be detected") } catch (expected: IllegalArgumentException) { assertTrue(expected.message!!.contains("sequence")) }
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun transactionRollbackPreservesOriginalRowAndChunks() = runBlocking {
        val name = "large-rollback-${newId()}.db"
        val db = open(name)
        try {
            val repository = StudyRepository(db)
            repository.save(Subject("subject", "Subject"))
            val deck = largeDeck()
            ContentRepository(db, repository).save(deck, 1000)
            try {
                db.withTransaction {
                    ContentRepository(db, repository).save(deck.copy(title = "Rolled back"), 2000)
                    error("Simulated interruption")
                }
                fail("Transaction should fail")
            } catch (_: IllegalStateException) {}
            assertEquals(deck, repository.snapshot().decks.single())
        } finally { db.close(); context.deleteDatabase(name) }
    }
}
