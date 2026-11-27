package com.studyapp.engine

import org.junit.Assert.*
import org.junit.Test

class ImageOcclusionTest {
    private val region = OcclusionRegion(1, 2500, 2000, 7500, 8000, "Nucleus")
    private fun plan() = ImageOcclusion("a".repeat(64), listOf(region)).let { it.copy(maskedImages = mapOf(1 to "b".repeat(64)), renderedFor = it.geometryKey()) }
    private fun source() = NativeCardSource("image", NativeCardMode.IMAGE_OCCLUSION, "Name the covered structure", "Extra context", occlusion = plan())
    @Test fun normalizedBoundsMapToCompletePixelsIncludingTinyAndEdgeRegions() {
        assertEquals(listOf(25, 16, 75, 64), region.pixels(100, 80))
        assertEquals(listOf(0, 0, 1, 1), region.copy(left = 0, top = 0, right = 1, bottom = 1).pixels(1, 1))
        assertEquals(listOf(9, 9, 10, 10), region.copy(left = 9999, top = 9999, right = 10000, bottom = 10000).pixels(10, 10))
    }
    @Test fun invalidBoundsAnswersDuplicatesAndEmptyGroupsReject() {
        for(r in listOf(region.copy(left = -1), region.copy(right = region.left), region.copy(bottom = 10001), region.copy(answer = ""))) {
            assertThrows(IllegalArgumentException::class.java) { r.validate() }
        }
        assertThrows(IllegalArgumentException::class.java) { plan().copy(regions = listOf(region, region)).validate() }
        assertThrows(IllegalArgumentException::class.java) { NativeCards.generate(source().copy(occlusion = plan().copy(regions = emptyList()))) }
        assertThrows(IllegalArgumentException::class.java) { plan().copy(regions = (1..21).map { region.copy(ordinal = it) }).validate(false) }
    }
    @Test fun geometryChangesRequireRegenerationButAnswerEditsReuseTheMask() {
        val image = plan(); image.validate()
        image.copy(regions = listOf(region.copy(answer = "New answer"))).validate()
        assertThrows(IllegalArgumentException::class.java) { image.copy(regions = listOf(region.copy(left = 1000))).validate() }
        assertThrows(IllegalArgumentException::class.java) { image.copy(imageId = "c".repeat(64)).validate() }
        assertThrows(IllegalArgumentException::class.java) { image.copy(maskedImages = emptyMap()).validate() }
    }
    @Test fun renderedFacesHaveNoHiddenAnswerInFrontAndPreserveOriginalMediaInHistory() {
        val card = NativeCards.generate(source()).single()
        assertFalse(card.front.contains("Nucleus")); assertTrue(card.back.contains("Nucleus")); assertTrue(card.back.contains("Extra context"))
        assertEquals(setOf("a".repeat(64), "b".repeat(64)), StudyBundle.mediaIds(StudyPack(decks = listOf(Deck("d", "s", title = "D", cards = listOf(card))))))
        val item = LearningCatalog.items(listOf(Deck("d", "s", title = "D", cards = listOf(card))), emptyList(), emptyList()).single()
        val pack = StudyPack(learningEvents = listOf(LearningEvent("event", item, rating = Rating.GOOD, at = 100, nextDueAt = null, scheduled = false)))
        assertEquals(setOf("a".repeat(64), "b".repeat(64)), StudyBundle.mediaIds(pack)); Portability.validate(pack)
    }
    @Test fun survivingRegionIdsStayStableAndPortableMetadataRoundTrips() {
        val source = source(); val first = NativeCards.generate(source).single()
        val nextPlan = source.occlusion!!.copy(regions = listOf(region, region.copy(ordinal = 2, answer = "Membrane"))).let { it.copy(maskedImages = mapOf(1 to "b".repeat(64), 2 to "c".repeat(64)), renderedFor = it.geometryKey()) }
        val cards = NativeCards.generate(source.copy(occlusion = nextPlan))
        assertEquals(first.id, cards.first().id); assertNotEquals(cards[0].id, cards[1].id)
        assertEquals(cards, FlashcardCsv.decode(FlashcardCsv.encode(cards)))
        val pack = StudyPack(subjects = listOf(Subject("s", "S")), decks = listOf(Deck("d", "s", title = "D", cards = cards)))
        assertEquals(pack, Portability.decode(Portability.encode(pack)))
    }
    @Test fun groupVersionsAreOrderIndependentAndRejectStaleWritesIncludingLegacyEdits() {
        val cards = NativeCards.generate(source())
        assertEquals(64, NativeCards.version(cards).length); assertEquals(NativeCards.version(cards + Flashcard("other", "Q", "A")), NativeCards.version((cards + Flashcard("other", "Q", "A")).reversed()))
        val deck = Deck("d", "s", title = "D", cards = cards)
        assertEquals(cards, NativeCards.replace(deck, source(), NativeCards.version(cards)).cards)
        assertThrows(IllegalArgumentException::class.java) { NativeCards.replace(deck, source(), NativeCards.version(emptyList())) }
        val plain = Flashcard("plain", "Old", "Answer")
        val legacy = deck.copy(cards = listOf(plain))
        val changed = NativeCards.replace(legacy, NativeCardSource("plain", NativeCardMode.BASIC, "New", "Answer"), NativeCards.version(listOf(plain)), true)
        assertNull(changed.cards.single().native); assertEquals("New", changed.cards.single().front)
    }
    @Test fun concurrentClozeSourcesStayIsolatedUnderRepeatedAlternatingRendering() {
        val pool=java.util.concurrent.Executors.newFixedThreadPool(4)
        try {
            val jobs=(1..100).map { i -> pool.submit<Boolean> {
                val source="{{c1::Term$i}} {{c2::Other$i}}"
                AnkiTemplates.clozeOrdinals(source)==setOf(1,2) && !AnkiTemplates.nativeCloze(source,1,false).contains("Term$i") && AnkiTemplates.nativeCloze(source,1,false).contains("Other$i") && AnkiTemplates.nativeCloze(source,1,true).contains("Term$i")
            } }
            assertTrue(jobs.all {it.get(10,java.util.concurrent.TimeUnit.SECONDS)})
        } finally {pool.shutdownNow()}
    }
    @Test fun ankiExportCarriesBothStaticFacesAndReportsFlattening() {
        val cards = NativeCards.generate(source()); val pack = StudyPack(subjects = listOf(Subject("s", "S")), decks = listOf(Deck("d", "s", title = "D", cards = cards)))
        val assets = listOf("a".repeat(64), "b".repeat(64)).associateWith { MediaAsset(it, "Diagram.png", "image/png", 100, 100, 80) }
        val exported = AnkiExport.plan(pack, setOf("d"), assets, false, 1700000000000)
        assertEquals(2, exported.media.size); assertTrue(exported.warnings.any { it.contains("image-occlusion") }); assertEquals(1, exported.cards.size)
    }
}
