package com.studyapp.android

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.studyapp.android.data.*
import com.studyapp.engine.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class AnkiProvenanceStorageTest {
    @Test fun provenanceSurvivesReopenNativePackExportConflictsAndSourceDeletion() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "anki-provenance-${newId()}.db"
        fun open() = Room.databaseBuilder(context, StudyDatabase::class.java, name).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6).build()
        var db = open()
        try {
            val model = AnkiModel("100", "Basic", fields = listOf("Front", "Back"), templates = listOf(AnkiTemplate("Card", "{{Front}}", "{{Back}}")))
            val original = AnkiCardRecord("300", "200", "400", 0, 2, 2, 10, 7, 2500, 4, 1, 0, 0)
            val archive = AnkiArchive("archive", "source.apkg", "a".repeat(64), 1000, listOf(model), listOf(AnkiNote("200", "100", "guid", listOf("Front", "Back"))), mapOf("card" to original), mapOf("400" to "Science"))
            val card = Flashcard("card", "Front", "Back", ankiOrigin = AnkiCardOrigin("200", 0, frontHash = "b".repeat(64), backHash = "c".repeat(64)))
            val deck = Deck("deck", "subject", title = "Science", cards = listOf(card), ankiArchiveId = archive.id)
            val pack = StudyPack(subjects = listOf(Subject("subject", "Science")), decks = listOf(deck), ankiArchives = listOf(archive))
            val repository = StudyRepository(db)
            repository.checkImport(pack); repository.import(pack); repository.import(pack)
            assertEquals(archive, repository.library.first().study.ankiArchives.single())
            assertEquals(pack, repository.snapshot())
            try { repository.import(pack.copy(ankiArchives = listOf(archive.copy(sourceName = "Conflicting source")))); fail("Conflicting source overwritten") }
            catch (_: IllegalArgumentException) {}
            assertEquals(pack, repository.snapshot())
            db.close(); db = open()
            assertEquals(pack, StudyRepository(db).snapshot())
            assertEquals(pack, Portability.decode(Portability.encode(StudyRepository(db).snapshot())))
            val content = ContentRepository(db, StudyRepository(db))
            content.rate(card.id, Rating.GOOD, "My response", false, null, "review", Preferences(), 2000)
            content.delete(LearningKind.FLASHCARD, deck.id)
            val after = StudyRepository(db).snapshot()
            assertTrue(after.decks.isEmpty()); assertEquals(archive, after.ankiArchives.single())
            assertEquals("Front", after.learningEvents.single().snapshot.prompt)
        } finally { db.close(); context.deleteDatabase(name) }
    }
}
