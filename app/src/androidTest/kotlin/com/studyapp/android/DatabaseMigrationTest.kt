package com.studyapp.android

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.studyapp.android.data.*
import com.studyapp.engine.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class DatabaseMigrationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    @get:Rule val helper = MigrationTestHelper(instrumentation, StudyDatabase::class.java)
    @Test fun versionThreeUpgradeAddsSharedProvenanceWithoutChangingExistingRows() = runBlocking {
        val name = "migration-provenance-${newId()}.db"
        val note = Note("old-note", "subject", title = "Existing note", markdown = "Keep my text")
        val payload = Portability.json.encodeToString(Note.serializer(), note)
        helper.createDatabase(name, 3).apply {
            execSQL("INSERT INTO subjects(id,name,archived) VALUES('subject','Existing',0)")
            execSQL("INSERT INTO notes(id,subjectId,payload) VALUES(?,?,?)", arrayOf(note.id, note.subjectId, payload))
            close()
        }
        helper.runMigrationsAndValidate(name, 4, true, MIGRATION_3_4).apply {
            query("SELECT payload FROM notes").use { assertTrue(it.moveToFirst()); assertEquals(payload, it.getString(0)) }
            query("SELECT COUNT(*) FROM anki_archives").use { assertTrue(it.moveToFirst()); assertEquals(0, it.getInt(0)) }
            close()
        }
        val db = Room.databaseBuilder(instrumentation.targetContext, StudyDatabase::class.java, name).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5).build()
        try { assertEquals(note, StudyRepository(db).snapshot().notes.single()) }
        finally { db.close(); instrumentation.targetContext.deleteDatabase(name) }
    }
    @Test fun versionOneUpgradePreservesQuizAndAttemptBytesAndAddsAllTables() = runBlocking {
        val name = "migration-${newId()}.db"
        val quiz = Quiz(id = "quiz", subjectId = "subject", title = "Existing quiz", questions = listOf(Question(id = "q", prompt = "Q", options = listOf(Option("a","A"),Option("b","B")), correctIds = setOf("a"))))
        val attempt = QuizEngine.finish(QuizEngine.start(quiz, now = 1000), 2000)
        val quizJson = Portability.json.encodeToString(Quiz.serializer(), quiz)
        val attemptJson = Portability.json.encodeToString(Attempt.serializer(), attempt)
        helper.createDatabase(name, 1).apply {
            execSQL("INSERT INTO subjects(id,name,archived) VALUES('subject','Existing',0)")
            execSQL("INSERT INTO chapters(id,subjectId,name) VALUES('chapter','subject','Chapter')")
            execSQL("INSERT INTO quizzes(id,subjectId,payload) VALUES(?,?,?)", arrayOf(quiz.id, quiz.subjectId, quizJson))
            execSQL("INSERT INTO attempts(id,payload) VALUES(?,?)", arrayOf(attempt.id, attemptJson))
            close()
        }
        helper.runMigrationsAndValidate(name, 2, true, MIGRATION_1_2).apply {
            query("SELECT payload FROM quizzes").use { assertTrue(it.moveToFirst()); assertEquals(quizJson, it.getString(0)) }
            query("SELECT payload FROM attempts").use { assertTrue(it.moveToFirst()); assertEquals(attemptJson, it.getString(0)) }
            close()
        }
        val db = Room.databaseBuilder(instrumentation.targetContext, StudyDatabase::class.java, name).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5).build()
        try {
            val pack = StudyRepository(db).snapshot()
            assertEquals(quiz, pack.quizzes.single()); assertEquals(attempt, pack.attempts.single())
            assertTrue(pack.decks.isEmpty() && pack.notes.isEmpty() && pack.sessions.isEmpty())
            ContentRepository(db, StudyRepository(db)).save(Note(subjectId = "subject", title = "New note", markdown = "Body"), 3000)
            assertEquals(1, StudyRepository(db).snapshot().notes.size)
        } finally { db.close(); instrumentation.targetContext.deleteDatabase(name) }
    }
    @Test fun versionFourUpgradePreservesArchivesAndAddsRecallPresetClaimTables() = runBlocking {
        val name = "migration-recall-${newId()}.db"
        val archive = AnkiArchive("archive", "Existing", "0".repeat(64), 0, emptyList(), emptyList(), emptyMap(), emptyMap())
        val payload = Portability.json.encodeToString(AnkiArchive.serializer(), archive)
        helper.createDatabase(name, 4).apply {
            execSQL("INSERT INTO anki_archives(id,payload) VALUES(?,?)", arrayOf(archive.id, payload)); close()
        }
        helper.runMigrationsAndValidate(name, 5, true, MIGRATION_4_5).apply {
            query("SELECT payload FROM anki_archives").use { assertTrue(it.moveToFirst()); assertEquals(payload, it.getString(0)) }
            for (table in listOf("recall_policies", "exam_presets", "recall_claims")) query("SELECT COUNT(*) FROM $table").use { assertTrue(it.moveToFirst()); assertEquals(0, it.getInt(0)) }
            close()
        }
        val db = Room.databaseBuilder(instrumentation.targetContext, StudyDatabase::class.java, name).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5).build()
        try { assertEquals(listOf(archive), StudyRepository(db).snapshot().ankiArchives) }
        finally { db.close(); instrumentation.targetContext.deleteDatabase(name) }
    }
}
