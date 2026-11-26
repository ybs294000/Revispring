package com.studyapp.android

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.data.*
import com.studyapp.engine.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class ConvenienceStorageTest {
    private lateinit var db: StudyDatabase
    private lateinit var repository: StudyRepository
    private lateinit var content: ContentRepository
    private lateinit var features: FeatureSettingsRepository
    private val one = Subject("one","Biology"); private val two = Subject("two","Chemistry")
    private val unit = Chapter("unit",two.id,"Cells")
    private val deck = Deck("deck",one.id,title = "Cards",cards = listOf(Flashcard("card","Front","Back")))
    private val note = Note("note",one.id,title = "Notes",markdown = "Keep")
    private val keys = setOf(CollectionKey(CollectionKind.DECK,deck.id),CollectionKey(CollectionKind.NOTE,note.id))
    @Before fun prepare() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),StudyDatabase::class.java).build()
        repository = StudyRepository(db); content = ContentRepository(db,repository); features = FeatureSettingsRepository(db,repository)
        repository.save(one); repository.save(two); repository.save(unit); content.save(deck,1000); content.save(note,1000)
        content.rate("card",Rating.GOOD,"Kept",false,null,newId(),Preferences(),2000)
        Unit
    }
    @After fun clean() { db.close() }
    @Test fun atomicMoveAndDeleteKeepHistoricalSnapshotsAndUnchangedProgress() = runBlocking {
        val before = repository.snapshot()
        val expected = BulkCollections.versions(before,keys)
        features.bulk(expected,CollectionDestination(two.id,unit.id),false)
        val moved = repository.snapshot(); assertEquals(before.learningStates,moved.learningStates); assertEquals(before.learningEvents,moved.learningEvents)
        assertEquals(two.id,moved.decks.single().subjectId); assertEquals(unit.id,moved.notes.single().chapterId)
        features.bulk(BulkCollections.versions(moved,keys),null,true)
        val removed = repository.snapshot(); assertTrue(removed.decks.isEmpty() && removed.notes.isEmpty() && removed.learningStates.isEmpty())
        assertEquals(before.learningEvents,removed.learningEvents); Portability.validate(removed)
    }
    @Test fun staleSelectionAndWrongDestinationRollBackTheWholeBatch() = runBlocking {
        val expected = BulkCollections.versions(repository.snapshot(),keys)
        content.save(deck.copy(title = "Changed"),3000)
        val changed = repository.snapshot()
        try { features.bulk(expected,CollectionDestination(two.id,unit.id),false); fail() } catch (_: IllegalArgumentException) { }
        assertEquals(changed,repository.snapshot())
        try { features.bulk(BulkCollections.versions(changed,keys),CollectionDestination(one.id,unit.id),false); fail() } catch (_: IllegalArgumentException) { }
        assertEquals(changed,repository.snapshot())
    }
    @Test fun presetEditsDoNotRewriteAttemptsAndStaleEditorCannotOverwrite() = runBlocking {
        val question = Question("question",prompt = "Q?",options = listOf(Option("a","A"),Option("b","B")),correctIds = setOf("a"))
        val quiz = Quiz("quiz",one.id,title = "Exam",questions = listOf(question))
        repository.save(quiz)
        val preset = ExamPreset("preset","Exam",QuizConfig(totalSeconds = 900,marking = Marking(4000,-1000,500)))
        features.savePreset(preset,null)
        val attempt = repository.start(quiz,preset.config,10000)
        features.savePreset(preset.copy(config = QuizConfig()),preset)
        assertEquals(preset.config,repository.snapshot().attempts.single { it.id == attempt.id }.config)
        try { features.savePreset(preset,preset); fail() } catch (_: IllegalArgumentException) { }
        val copy = Portability.decode(Portability.encode(repository.snapshot()))
        assertEquals(preset.config,copy.attempts.single().config); assertEquals(QuizConfig(),copy.examPresets.single().config)
    }
}
