package com.studyapp.engine

import org.junit.Assert.*
import org.junit.Test

class AudioCardsTest {
    private val asset = StudyAttachment("a".repeat(64), "Voice.wav", "audio/wav", 100, AttachmentKind.AUDIO, durationMs = 10000)
    private val cue = CardAudio(asset.id, 1000, 3000, "Recall excerpt")
    private val source = NativeCardSource("card", NativeCardMode.BASIC, "Listen", "Explanation", frontAudio = cue)
    private fun pack() = StudyPack(subjects = listOf(Subject("s", "S")), decks = listOf(Deck("d", "s", title = "D", cards = NativeCards.generate(source))), workspace = StudyWorkspace(attachments = listOf(asset)))
    @Test fun immutableCueIdentityIncludesBoundsAndRejectsMissingWrongKindOrOverflow() {
        assertEquals(cue.mediaId, cue.copy().mediaId); assertNotEquals(cue.mediaId, cue.copy(startMs = 1100).mediaId)
        cue.validateAsset(mapOf(asset.id to asset))
        for(invalid in listOf(cue.copy(startMs = -1), cue.copy(endMs = 1000), cue.copy(endMs = 10001), cue.copy(endMs = Long.MAX_VALUE))) {
            assertThrows(IllegalArgumentException::class.java) { invalid.validateAsset(mapOf(asset.id to asset)) }
        }
        assertThrows(IllegalArgumentException::class.java) { cue.validateAsset(emptyMap()) }
        assertThrows(IllegalArgumentException::class.java) { cue.validateAsset(mapOf(asset.id to asset.copy(kind = AttachmentKind.PDF, durationMs = null, pages = 1))) }
    }
    @Test fun nativeReverseSwapsQuestionAndAnswerAudioAndSourcesRemainConsistent() {
        val second = cue.copy(startMs = 4000, endMs = 5000, label = "Response excerpt")
        val cards = NativeCards.generate(source.copy(mode = NativeCardMode.REVERSED, backAudio = second))
        assertEquals(cue, cards[0].frontAudio); assertEquals(second, cards[1].frontAudio); assertEquals(cue, cards[1].backAudio)
        assertThrows(IllegalArgumentException::class.java) { cards[0].copy(frontAudio = second).validate() }
    }
    @Test fun selectedDeckBundlesIncludeOriginalFilesWithoutNeedingAnAudioNote() {
        val pack = pack(); Portability.validate(pack)
        val selected = SelectedBundle.select(pack, BundleSelection(collectionIds = setOf("d")))
        assertTrue(selected.workspace.audioNotes.isEmpty()); assertEquals(listOf(asset), selected.workspace.attachments)
        assertEquals(pack, Portability.decode(Portability.encode(pack)))
        assertEquals(pack.decks.single().cards, FlashcardCsv.decode(FlashcardCsv.encode(pack.decks.single().cards)))
        assertThrows(IllegalArgumentException::class.java) { Portability.validate(pack.copy(workspace = StudyWorkspace())) }
    }
    @Test fun historyRetainsDeletedOrEditedAudioCuesAndSelectedHistoryIncludesTheirAssets() {
        val pack = pack(); val item = LearningCatalog.items(pack.decks, emptyList(), emptyList()).single()
        val event = LearningEvent("event", item, rating = Rating.GOOD, at = 100, nextDueAt = null, scheduled = false)
        val edited = pack.copy(decks = listOf(pack.decks.single().copy(cards = NativeCards.generate(source.copy(frontAudio = null)))), learningEvents = listOf(event))
        Portability.validate(edited)
        assertEquals(cue, AudioCards.cues(edited).getValue(cue.mediaId))
        assertTrue(SelectedBundle.select(edited, BundleSelection(collectionIds = setOf("d")), false).workspace.attachments.isEmpty())
        assertEquals(listOf(asset), SelectedBundle.select(edited, BundleSelection(collectionIds = setOf("d")), true).workspace.attachments)
        assertFalse(ReviewContent.same(item, item.copy(frontAudio = null)))
        Portability.validate(edited.copy(subjects = emptyList(), decks = emptyList()))
    }
}
