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

@RunWith(AndroidJUnit4::class) class NativeCardStorageTest {
    private lateinit var db: StudyDatabase
    private lateinit var repo: StudyRepository
    private lateinit var content: ContentRepository
    @Before fun setup() { db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), StudyDatabase::class.java).build(); repo = StudyRepository(db); content = ContentRepository(db, repo) }
    @After fun close() { db.close() }
    private suspend fun seed(cards: List<Flashcard> = emptyList()) { repo.save(Subject("s", "Science")); content.save(Deck("d", "s", title = "Cards", cards = cards), 1000) }
    @Test fun groupedEditsPreserveUnrelatedEditsAndRejectStaleAuthoring() = runBlocking {
        val source = NativeCardSource("pair", NativeCardMode.REVERSED, "Q", "A")
        val pair = NativeCards.generate(source); seed(pair)
        content.saveCard("d", Flashcard("unrelated", "Other", "Answer"), null, 2000)
        content.saveCards("d", source.copy(back = "Changed"), pair, 3000)
        val saved = repo.snapshot(); assertEquals(3, saved.decks.single().cards.size)
        assertEquals("Other", saved.decks.single().cards.last().front)
        try { content.saveCards("d", source, pair, 4000); fail("Stale write") } catch(_: IllegalArgumentException) {}
        assertEquals(saved, repo.snapshot())
    }
    @Test fun survivingClozeOrdinalsKeepTheirSchedulesAndRemovedOnesKeepHistory() = runBlocking {
        val source = NativeCardSource("cloze", NativeCardMode.CLOZE, "{{c1::One}} and {{c2::Two}}", "")
        val cards = NativeCards.generate(source); seed(cards)
        val event = content.rate(cards[1].id, Rating.GOOD, "", true, 1000, "review", Preferences(), 2000)
        content.saveCards("d", source.copy(front = "{{c1::One}} and Two"), cards, 3000)
        val pack = repo.snapshot(); assertEquals(listOf(cards[0].id), pack.learningStates.map { it.itemId })
        assertEquals(event, pack.learningEvents.single()); assertTrue(event.snapshot.answer.contains("Two"))
        val backup = Portability.decode(Portability.encode(pack)); db.clearAllTables(); repo.import(backup)
        assertEquals(pack, repo.snapshot())
    }
    @Test fun typedPolicyChangesResetSchedulesAndDoNotRewriteOldResponseComparison() = runBlocking {
        val source = NativeCardSource("typed", NativeCardMode.BASIC, "Capital?", "Paris", typed = TypedRecall(listOf("Paris")))
        val card = NativeCards.generate(source).single(); seed(listOf(card))
        val snapshot = LearningCatalog.items(repo.snapshot().decks, emptyList(), emptyList()).single()
        content.rate(card.id, Rating.GOOD, "PARIS", true, 1000, "review", Preferences(), 2000, expectedItem = snapshot)
        content.saveCards("d", source.copy(typed = TypedRecall(listOf("Paris"), true)), listOf(card), 3000)
        val pack = repo.snapshot(); assertEquals(3000L, pack.learningStates.single().dueAt)
        assertTrue(pack.learningEvents.single().snapshot.typed!!.matches("PARIS"))
        try { content.rate(card.id, Rating.EASY, "PARIS", false, null, "stale", Preferences(), 4000, expectedItem = snapshot); fail("Stale policy") } catch(_: IllegalArgumentException) {}
        assertEquals(1, repo.snapshot().learningEvents.size)
    }
}
