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
        val db = Room.databaseBuilder(instrumentation.targetContext, StudyDatabase::class.java, name).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6).build()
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
        val db = Room.databaseBuilder(instrumentation.targetContext, StudyDatabase::class.java, name).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6).build()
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
        val db = Room.databaseBuilder(instrumentation.targetContext, StudyDatabase::class.java, name).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6).build()
        try { assertEquals(listOf(archive), StudyRepository(db).snapshot().ankiArchives) }
        finally { db.close(); instrumentation.targetContext.deleteDatabase(name) }
    }
    @Test fun oldSuspendedChunkedAnkiSourceGetsPauseWithoutChangingOriginalsOrExistingNativeProgress() = runBlocking {
        val name = "migration-anki-pause-${newId()}.db"
        val model = AnkiModel("10", "Basic", fields = listOf("Front", "Back"), templates = listOf(AnkiTemplate("Card", "{{Front}}", "{{Back}}")))
        val notes = listOf(AnkiNote("20", "10", "guid-one", listOf("😀".repeat(40000), "Back")), AnkiNote("21", "10", "guid-two", listOf("😀".repeat(40000), "Back")))
        val records = listOf("one", "two").mapIndexed { index, id -> id to AnkiCardRecord((30 + index).toString(), (20 + index).toString(), "40", 0, 2, -1, 7, 7, 2500, 4, 1, 0, 0) }.toMap()
        val archive = AnkiArchive("archive", "Original", "0".repeat(64), 1000, listOf(model), notes, records, mapOf("40" to "Cells"))
        val deck = Deck("deck", "subject", title = "Cells", cards = listOf(Flashcard("one", "First", "Answer"), Flashcard("two", "Second", "Answer")), ankiArchiveId = archive.id)
        val progress = LearningState("two", deck.id, LearningKind.FLASHCARD, 5000, 2, repetitions = 3)
        val payload = Portability.json.encodeToString(AnkiArchive.serializer(), archive)
        val digest = PayloadStorage.hash(payload)
        helper.createDatabase(name, 4).apply {
            execSQL("INSERT INTO subjects(id,name,archived) VALUES('subject','Cells',0)")
            execSQL("INSERT INTO decks(id,subjectId,payload) VALUES(?,?,?)", arrayOf<Any>(deck.id, deck.subjectId, Portability.json.encodeToString(Deck.serializer(), deck)))
            var at = 0; var ordinal = 0
            while (at < payload.length) {
                var end = minOf(at + PayloadStorage.CHUNK_CHARS, payload.length)
                if (end < payload.length && payload[end - 1].isHighSurrogate()) end--
                execSQL("INSERT INTO payload_parts(digest,ordinal,text) VALUES(?,?,?)", arrayOf<Any>(digest, ordinal++, payload.substring(at, end))); at = end
            }
            execSQL("INSERT INTO anki_archives(id,payload) VALUES(?,?)", arrayOf<Any>(archive.id, PayloadStorage.PREFIX + digest))
            execSQL("INSERT INTO learning_states(itemId,sourceId,payload) VALUES(?,?,?)", arrayOf<Any>(progress.itemId, progress.sourceId, Portability.json.encodeToString(LearningState.serializer(), progress)))
            close()
        }
        helper.runMigrationsAndValidate(name, 5, true, MIGRATION_4_5).close()
        val db = Room.databaseBuilder(instrumentation.targetContext, StudyDatabase::class.java, name).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6).build()
        try {
            val repository = StudyRepository(db); val pack = repository.snapshot(); Portability.validate(pack)
            assertEquals(archive, pack.ankiArchives.single()); assertEquals(listOf(progress), pack.learningStates)
            val pause = pack.recallPolicies.single(); assertEquals("one", pause.scope.id); assertTrue(pause.paused)
            FeatureSettingsRepository(db, repository).savePolicy(pause.copy(paused = false), pause, Preferences(), 10000)
            val resumed = repository.snapshot(); assertEquals(progress, resumed.learningStates.single { it.itemId == "two" })
            assertEquals(10000L, resumed.learningStates.single { it.itemId == "one" }.dueAt)
            assertEquals(archive, resumed.ankiArchives.single())
        } finally { db.close(); instrumentation.targetContext.deleteDatabase(name) }
    }
    @Test fun versionFiveUpgradePreservesDataAndAddsEmptyWorkspace(): Unit = runBlocking {
        val name="migration-workspace-${newId()}.db"
        helper.createDatabase(name,5).apply {
            execSQL("INSERT INTO subjects(id,name,archived) VALUES('old','Existing',0)");close()
        }
        helper.runMigrationsAndValidate(name,6,true,MIGRATION_5_6).apply {
            query("SELECT COUNT(*) FROM workspace_state").use { assertTrue(it.moveToFirst());assertEquals(0,it.getInt(0)) };close()
        }
        val db=Room.databaseBuilder(instrumentation.targetContext,StudyDatabase::class.java,name).addMigrations(MIGRATION_5_6).build()
        try { val pack=StudyRepository(db).snapshot();assertEquals("Existing",pack.subjects.single().name);assertEquals(StudyWorkspace(),pack.workspace) }
        finally {db.close();instrumentation.targetContext.deleteDatabase(name)}
    }

}
