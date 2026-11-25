package com.studyapp.engine

import org.junit.Test
import org.junit.Assert.*

class AnkiProvenanceTest {
    private val model = AnkiModel("100", "Basic", fields = listOf("Front", "Back"), templates = listOf(AnkiTemplate("Card", "{{Front}}", "{{Back}}")))
    private val note = AnkiNote("200", "100", "original-guid", listOf("Front", "Back"))
    private val original = AnkiCardRecord("300", "200", "400", 0, 2, 2, 10, 7, 2500, 4, 1, 0, 0)
    private val archive = AnkiArchive("archive", "deck.apkg", "a".repeat(64), 1000, listOf(model), listOf(note), mapOf("card" to original), mapOf("400" to "Science::Cells"), mapOf("hidden.svg" to "b".repeat(64)))
    private val origin = AnkiCardOrigin("200", 0, frontHash = "c".repeat(64), backHash = "d".repeat(64))
    private val deck = Deck("deck", "subject", title = "Cells", cards = listOf(Flashcard("card", "Front", "Back", ankiOrigin = origin)), ankiArchiveId = archive.id)
    private val pack = StudyPack(subjects = listOf(Subject("subject", "Science")), decks = listOf(deck), ankiArchives = listOf(archive))
    private fun reject(block: () -> Unit) { try { block(); fail("Invalid provenance accepted") } catch (_: IllegalArgumentException) {} }
    @Test fun fullVersionFourRoundTripRetainsOriginalModelsNotesStableIdsAndSchedulerFields() {
        assertEquals(pack, Portability.decode(Portability.encode(pack)))
        assertEquals(setOf("b".repeat(64)), StudyBundle.mediaIds(pack))
        reject { Portability.validate(pack.copy(version = 3)) }
        for (version in 1..3) {
            val old = StudyPack(version = version, subjects = pack.subjects)
            assertEquals(5, Portability.decode(Portability.encode(old)).version)
        }
    }
    @Test fun absentDisconnectedAndDuplicateOriginalRecordsReject() {
        reject { Portability.validate(pack.copy(ankiArchives = emptyList())) }
        reject { Portability.validate(pack.copy(decks = listOf(deck.copy(ankiArchiveId = null)))) }
        reject { archive.copy(notes = emptyList()).validate() }
        reject { archive.copy(cards = mapOf("card" to original.copy(noteId = "999"))).validate() }
        reject { archive.copy(cards = mapOf("card" to original, "other-card" to original)).validate() }
        reject { archive.copy(mediaNames = mapOf("../bad" to "b".repeat(64))).validate() }
        val wrongOrdinal = deck.cards.single().copy(ankiOrigin = origin.copy(templateOrdinal = 1))
        reject { Portability.validate(pack.copy(decks = listOf(deck.copy(cards = listOf(wrongOrdinal))))) }
    }
    @Test fun ordinaryEditsKeepProvenanceForSafeExportComparisonAndSharingOmitsHiddenOriginalFields() {
        val changed = pack.copy(decks = listOf(deck.copy(cards = listOf(deck.cards.single().copy(front = "Edited native front")))))
        Portability.validate(changed)
        val shared = SelectedBundle.select(changed, BundleSelection(collectionIds = setOf(deck.id)), true)
        assertTrue(shared.ankiArchives.isEmpty()); assertNull(shared.decks.single().ankiArchiveId)
        assertNull(shared.decks.single().cards.single().ankiOrigin)
        assertEquals("Edited native front", shared.decks.single().cards.single().front)
        assertEquals("card", shared.decks.single().cards.single().id)
        assertTrue(StudyBundle.mediaIds(shared).isEmpty())
        assertEquals(archive, changed.ankiArchives.single())
    }
    @Test fun originalAnkiTextIsNotInterpretedAsNativeMarkdownDuringBackupEnumeration() {
        val raw = note.copy(fields = listOf("Example: ![literal](media:not-a-native-image)", "Back"))
        val p = pack.copy(ankiArchives = listOf(archive.copy(notes = listOf(raw))))
        Portability.validate(p)
        assertEquals(setOf("b".repeat(64)), StudyBundle.mediaIds(p))
    }
}
