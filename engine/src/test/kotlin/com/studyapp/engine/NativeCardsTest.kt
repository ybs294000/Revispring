package com.studyapp.engine

import org.junit.Assert.*
import org.junit.Test

class NativeCardsTest {
    private fun source(mode: NativeCardMode = NativeCardMode.BASIC) = NativeCardSource("native", mode, "Question", "Answer")
    @Test fun reverseVariantsHaveStableIndependentIdentitiesAndAtomicEditing() {
        val source = source(NativeCardMode.REVERSED)
        val pair = NativeCards.generate(source)
        assertEquals(listOf("Question", "Answer"), pair.map { it.front })
        assertEquals(listOf("Answer", "Question"), pair.map { it.back })
        assertNotEquals(pair[0].id, pair[1].id)
        val unrelated = Flashcard("other", "Other", "Unrelated")
        val deck = Deck("deck", "subject", title = "D", cards = pair + unrelated)
        val updated = NativeCards.replace(deck, source.copy(back = "Edited"), pair)
        assertEquals(pair.map { it.id }, updated.cards.take(2).map { it.id })
        assertEquals(unrelated, updated.cards.last())
        assertThrows(IllegalArgumentException::class.java) { NativeCards.replace(updated, source, pair) }
    }
    @Test fun clozeUsesSharedBalancedParserIncludingRepeatedNestedAndMathBraces() {
        val cards = NativeCards.generate(source(NativeCardMode.CLOZE).copy(front = "{{c1::water::liquid}} and {{c1::ice}} with {{c2::${'$'}x^{2}${'$'}}}", back = "Extra context"))
        assertEquals(2, cards.size)
        assertFalse(cards[0].front.contains("water")); assertTrue(cards[0].front.contains("[liquid]"))
        assertTrue(cards[0].back.contains("water")); assertTrue(cards[0].back.endsWith("Extra context"))
        assertTrue(cards[1].front.contains("water")); assertFalse(cards[1].front.contains("x^{2}"))
        val nested = NativeCards.generate(source(NativeCardMode.CLOZE).copy(front = "{{c1::outside {{c2::inside}}}}", back = ""))
        assertEquals(2, nested.size); assertFalse(nested[0].front.contains("inside"))
    }
    @Test fun invalidClozesAndOversizedReverseFacesRejectBeforeReplacing() {
        for(front in listOf("No deletion", "{{c0::bad}}", "{{c1::unfinished")) {
            assertThrows(IllegalArgumentException::class.java) { NativeCards.generate(source(NativeCardMode.CLOZE).copy(front = front)) }
        }
        assertThrows(IllegalArgumentException::class.java) { NativeCards.generate(source(NativeCardMode.REVERSED).copy(back = "a".repeat(20_001))) }
    }
    @Test fun templatesExpandOnlyKnownSlotsOnceAndBoundRenderedSize() {
        val source = source(NativeCardMode.TEMPLATE).copy(front = "Literal {{back}}", template = CardTemplate("**{{front}}**", "{{hint}}\n{{back}}"), hint = "Remember")
        val card = NativeCards.generate(source).single()
        assertEquals("**Literal {{back}}**", card.front)
        assertEquals("Remember\nAnswer", card.back)
        assertThrows(IllegalArgumentException::class.java) { CardTemplate("{{script:front}}", "{{back}}").validate() }
        assertThrows(IllegalArgumentException::class.java) { NativeCards.generate(source.copy(front = "a".repeat(20_000))) }
    }
    @Test fun typedRecallNormalizesUnicodeWhitespaceAndCaseButDoesNotSelectRatings() {
        val policy = TypedRecall(listOf("Café au lait", "coffee"))
        assertTrue(policy.matches("  CAFE\u0301\u00a0au   LAIT "))
        assertFalse(policy.matches("tea")); assertFalse(policy.copy(caseSensitive = true).matches("COFFEE"))
        assertThrows(IllegalArgumentException::class.java) { TypedRecall(listOf("Same", "same")).validate() }
        val card = NativeCards.generate(source().copy(typed = policy)).single()
        val item = LearningCatalog.items(listOf(Deck("d", "s", title = "D", cards = listOf(card))), emptyList(), emptyList()).single()
        assertEquals(policy, item.typed)
        assertFalse(ReviewContent.same(item, item.copy(typed = TypedRecall(listOf("new")))))
    }
    @Test fun portableMetadataAndTypedHistoryRoundTripWithoutChangingOriginalFaces() {
        val deck = Deck("d", "s", title = "D", cards = NativeCards.generate(source().copy(typed = TypedRecall(listOf("Answer")))))
        val item = LearningCatalog.items(listOf(deck), emptyList(), emptyList()).single()
        val event = LearningEvent("event", item, "answer", Rating.GOOD, 100, null, false)
        val pack = StudyPack(subjects = listOf(Subject("s", "S")), decks = listOf(deck), learningEvents = listOf(event))
        assertEquals(pack, Portability.decode(Portability.encode(pack)))
        val edited = NativeCards.replace(deck, source().copy(back = "New answer"), deck.cards)
        assertEquals("Answer", event.snapshot.answer); assertEquals("New answer", edited.cards.single().back)
        assertThrows(IllegalArgumentException::class.java) { Portability.validate(pack.copy(version = 5)) }
        assertThrows(IllegalArgumentException::class.java) { deck.cards.single().copy(front = "Tampered").validate() }
    }
    @Test fun csvV2PreservesSourcesAndTypedPoliciesWhileV1RemainsUnchanged() {
        val legacy = listOf(Flashcard("legacy", "Front,\nquoted \"text\"", "Back"))
        assertTrue(FlashcardCsv.encode(legacy).startsWith("\"studyapp_cards_version\",\"id\",\"front\",\"back\",\"hint\"\r\n\"1\""))
        assertEquals(legacy, FlashcardCsv.decode(FlashcardCsv.encode(legacy)))
        val cards = legacy + NativeCards.generate(source(NativeCardMode.REVERSED))
        assertEquals(cards, FlashcardCsv.decode(FlashcardCsv.encode(cards)))
        assertThrows(IllegalArgumentException::class.java) { FlashcardCsv.decode(FlashcardCsv.encode(cards).replace("card_extras_json", "unknown")) }
    }
    @Test fun selectedBundlesPreserveAuthoringMediaHiddenByTemplateAndSourceMetadata() {
        val media = "a".repeat(64)
        val source = source(NativeCardMode.TEMPLATE).copy(hint = "![diagram](media:$media)")
        val deck = Deck("d", "s", title = "D", cards = NativeCards.generate(source))
        val pack = StudyPack(subjects = listOf(Subject("s", "S")), decks = listOf(deck))
        val selected = SelectedBundle.select(pack, BundleSelection(collectionIds = setOf("d")))
        assertTrue(StudyBundle.mediaIds(selected).contains(media))
        assertEquals(source, selected.decks.single().cards.single().native)
    }
}
