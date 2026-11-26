package com.studyapp.engine

import java.time.ZoneId
import org.junit.Test
import org.junit.Assert.*

class LargeLibraryTest {
    @Test fun tenThousandCardJsonAndCsvRoundTripsKeepEveryIdentifierAndDueItem() {
        val cards = List(10_000) { Flashcard("card$it","Recall topic $it: " + "medical learning ".repeat(5),"Explanation $it " + "structured answer ".repeat(10)) }
        val deck = Deck("deck","subject",title = "Large study deck",cards = cards)
        val states = cards.map { LearningState(it.id,deck.id,LearningKind.FLASHCARD,1000) }
        val pack = StudyPack(subjects = listOf(Subject("subject","Medicine")),decks = listOf(deck),learningStates = states)
        val start = System.nanoTime()
        val encoded = Portability.encode(pack)
        assertEquals(pack,Portability.decode(encoded))
        val csv = FlashcardCsv.encode(cards); assertEquals(cards,FlashcardCsv.decode(csv))
        val items = LearningCatalog.items(listOf(deck),emptyList(),emptyList())
        val queue = LearningPlanner.queue(pack.subjects,items,states,emptyList(),emptyList(),Preferences(),1000,ZoneId.of("UTC"))
        assertEquals(10_000,queue.due.size); assertEquals(cards.map { it.id }.toSet(),queue.due.map { it.itemId }.toSet())
        println("LARGE_LIBRARY jsonBytes=${encoded.toByteArray().size} cards=${cards.size} roundTripCsvQueueMs=${(System.nanoTime()-start)/1000000}")
        try { deck.copy(cards = cards + Flashcard("extra","Q","A")).validate(); fail() } catch (_: IllegalArgumentException) { }
    }
}
