package com.studyapp.engine
import org.junit.Test
import org.junit.Assert.*

class BulkCollectionsTest {
    private val a = Subject("a", "Biology")
    private val b = Subject("b", "Chemistry")
    private val unit = Chapter("unit", b.id, "Cells")
    private val deck = Deck("deck", a.id, title = "Cards", cards = listOf(Flashcard("card", "Front", "Back")))
    private val note = Note("note", a.id, title = "Note", markdown = "Keep")
    private val state = LearningState("card", deck.id, LearningKind.FLASHCARD, 1000, 8, repetitions = 3)
    private val event = LearningEvent("event", LearningSnapshot("card", deck.id, a.id, LearningKind.FLASHCARD, deck.title, "Front", "Back"), rating = Rating.GOOD, at = 500, nextDueAt = null, scheduled = false)
    private fun pack() = StudyPack(subjects = listOf(a,b), chapters = listOf(unit), decks = listOf(deck), notes = listOf(note), learningStates = listOf(state), learningEvents = listOf(event), recallPolicies = listOf(RecallPolicy(RecallScope(RecallScopeKind.CARD, "card"), paused = true)))
    private val keys = setOf(CollectionKey(CollectionKind.DECK, deck.id), CollectionKey(CollectionKind.NOTE, note.id))
    @Test fun movingMixedCollectionsPreservesIdsProgressHistoryAndLocalOverrides() {
        val before = pack(); val expected = BulkCollections.versions(before, keys)
        val after = BulkCollections.apply(before, expected, CollectionDestination(b.id, unit.id), false)
        assertEquals(before.learningStates, after.learningStates); assertEquals(before.learningEvents, after.learningEvents)
        assertEquals(before.recallPolicies, after.recallPolicies)
        assertEquals(deck.copy(subjectId = b.id, chapterId = unit.id), after.decks.single())
        assertEquals(note.copy(subjectId = b.id, chapterId = unit.id), after.notes.single())
        assertEquals(after, Portability.decode(Portability.encode(after)))
    }
    @Test fun staleChangesInvalidDestinationsAndMissingSelectionsFailBeforeMutation() {
        val before = pack(); val expected = BulkCollections.versions(before, keys)
        val changed = before.copy(decks = listOf(deck.copy(title = "Changed")))
        try { BulkCollections.apply(changed, expected, CollectionDestination(b.id), false); fail() } catch (_: IllegalArgumentException) { }
        try { BulkCollections.apply(before, expected, CollectionDestination(a.id, unit.id), false); fail() } catch (_: IllegalArgumentException) { }
        try { BulkCollections.versions(before, setOf(CollectionKey(CollectionKind.DECK, "missing"))); fail() } catch (_: IllegalArgumentException) { }
        assertEquals(listOf(deck), before.decks)
    }
    @Test fun deletionRemovesCurrentSchedulesAndOverridesWhileKeepingHistoricalSnapshots() {
        val before = pack(); val after = BulkCollections.apply(before, BulkCollections.versions(before, keys), null, true)
        assertTrue(after.decks.isEmpty() && after.notes.isEmpty() && after.learningStates.isEmpty() && after.recallPolicies.isEmpty())
        assertEquals(listOf(event), after.learningEvents); assertEquals(before.subjects, after.subjects)
        Portability.validate(after)
    }
}
