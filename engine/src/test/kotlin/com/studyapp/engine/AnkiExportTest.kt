package com.studyapp.engine

import org.junit.Assert.*
import org.junit.Test
import java.security.MessageDigest
import java.time.ZoneId

class AnkiExportTest {
    private val now = 1795600000000L
    private fun hash(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
    private val subject = Subject("subject", "Biology")
    @Test fun nativeMathImagesAndStableIdentitiesExportWithoutRemoteOrActiveContent() {
        val media = MediaAsset("a".repeat(64), "cell.png", "image/png", 10, 2, 2)
        val card = Flashcard("card", "Compute \\(\\frac12\\) ![Cell](media:${media.id})<script>bad()</script>", "**ATP**")
        val pack = StudyPack(subjects = listOf(subject), decks = listOf(Deck("deck", subject.id, title = "Cells", cards = listOf(card))))
        val a = AnkiExport.plan(pack, setOf("deck"), mapOf(media.id to media), false, now)
        val b = AnkiExport.plan(pack, setOf("deck"), mapOf(media.id to media), false, now + 1000)
        assertEquals(a.notes, b.notes); assertEquals(a.cards, b.cards)
        assertEquals(1, a.notes.size); assertEquals(1, a.cards.size)
        val field = a.notes.single().fields.first()
        assertTrue(field.contains("\\(\\frac12\\)")); assertTrue(field.contains("revispring-${media.id}.png"))
        assertFalse(field.contains("script")); assertFalse(field.contains("appassets")); assertFalse(field.contains("data-tex"))
        assertEquals(setOf(media), a.media.values.toSet()); assertTrue(a.decks.values.contains("Biology::Cells"))
        assertEquals(0, a.cards.single().type)
        try { AnkiExport.plan(pack, setOf("deck"), emptyMap(), false, now); fail() } catch (_: IllegalArgumentException) { }
    }
    @Test fun unchangedClozeKeepsGuidAndOrdinalsButEditedCardBecomesIndependentBasic() {
        val model = AnkiModel("10", "Cloze", true, listOf("Text", "Extra"), listOf(AnkiTemplate("Cloze", "{{cloze:Text}}", "{{cloze:Text}}<br>{{Extra}}")))
        val note = AnkiNote("20", model.id, "original-guid", listOf("{{c1::Cell}} makes {{c2::ATP}}", "More"))
        fun card(id: String, ordinal: Int) = Flashcard(id, "Front $ordinal", "Back $ordinal", ankiOrigin = AnkiCardOrigin(note.id, 0, ordinal + 1, hash("Front $ordinal"), hash("Back $ordinal")))
        val first = card("one", 0); val second = card("two", 1)
        val records = listOf(first, second).mapIndexed { i, c -> c.id to AnkiCardRecord((30 + i).toString(), note.id, "40", i, 0, 0, i + 1L, 0, 0, 0, 0, 0, 0) }.toMap()
        val archive = AnkiArchive("archive", "source", "0".repeat(64), now / 1000, listOf(model), listOf(note), records, mapOf("40" to "Science::Cloze"))
        val deck = Deck("deck", subject.id, title = "Cloze", cards = listOf(first, second), ankiArchiveId = archive.id)
        val pack = StudyPack(subjects = listOf(subject), decks = listOf(deck), ankiArchives = listOf(archive))
        val a = AnkiExport.plan(pack, setOf(deck.id), emptyMap(), false, now)
        assertEquals(1, a.notes.size); assertEquals("original-guid", a.notes.single().guid)
        assertEquals(setOf(0, 1), a.cards.map { it.ordinal }.toSet()); assertTrue(a.models.single().model.cloze)
        assertEquals(note.fields, a.notes.single().fields)
        assertEquals(model.templates, a.models.single().model.templates)
        val edited = AnkiExport.plan(pack.copy(decks = listOf(deck.copy(cards = listOf(first, second.copy(back = "Edited"))))), setOf(deck.id), emptyMap(), false, now)
        assertEquals(2, edited.notes.size); assertEquals(2, edited.models.size)
        assertTrue(edited.warnings.any { it.contains("Edited imported") })
        assertTrue(edited.notes.any { it.guid == "original-guid" }); assertTrue(edited.notes.any { it.fields.last().contains("Edited") })
    }
    @Test fun progressIsExplicitAndCalendarBasedAndCancellationPropagates() {
        val deck = Deck("deck", subject.id, title = "Cells", cards = listOf(Flashcard("card", "Front", "Back")))
        val state = LearningState("card", deck.id, LearningKind.FLASHCARD, now + 86400000L, 8, 2400, 5, 1, now - 1000)
        val pack = StudyPack(subjects = listOf(subject), decks = listOf(deck), learningStates = listOf(state))
        val fresh = AnkiExport.plan(pack, setOf(deck.id), emptyMap(), false, now)
        assertEquals(0, fresh.cards.single().repetitions)
        val reviewed = AnkiExport.plan(pack, setOf(deck.id), emptyMap(), true, now, ZoneId.of("UTC"))
        assertEquals(2, reviewed.cards.single().queue); assertEquals(1L, reviewed.cards.single().due)
        assertEquals(5, reviewed.cards.single().repetitions); assertEquals(2400, reviewed.cards.single().factor)
        try { AnkiExport.plan(pack, setOf(deck.id), emptyMap(), false, now, checkActive = { throw java.util.concurrent.CancellationException() }); fail() } catch (_: java.util.concurrent.CancellationException) { }
    }
    @Test fun progressExportCarriesAnExplicitPauseWhileFreshExportStartsUnsuspended() {
        val deck = Deck("deck", subject.id, title = "Cells", cards = listOf(Flashcard("card", "Front", "Back")))
        val policy = RecallPolicy(RecallScope(RecallScopeKind.CARD, "card"), paused = true)
        val pack = StudyPack(subjects = listOf(subject), decks = listOf(deck), recallPolicies = listOf(policy))
        assertEquals(-1, AnkiExport.plan(pack, setOf(deck.id), emptyMap(), true, now).cards.single().queue)
        assertEquals(0, AnkiExport.plan(pack, setOf(deck.id), emptyMap(), false, now).cards.single().queue)
    }
    @Test fun nativeCardTagsExportAndUnrepresentableTagsRejectWithPortableAlternative(){
        val deck=Deck("deck",subject.id,title="Cells",cards=listOf(Flashcard("card","Front","Back")))
        val pack=StudyPack(subjects=listOf(subject),decks=listOf(deck),workspace=StudyWorkspace(knowledge=KnowledgeState(tags=listOf(ContentTags(ContentRef(ContentKind.CARD,"card"),listOf("Local exam"))))))
        assertThrows(IllegalArgumentException::class.java){AnkiExport.plan(pack,setOf(deck.id),emptyMap(),false,now)}
        val repaired=KnowledgeEdits.tags(pack,ContentRef(ContentKind.CARD,"card"),listOf("Local exam"),listOf("Local_exam"),now)
        val plan=AnkiExport.plan(repaired,setOf(deck.id),emptyMap(),false,now)
        assertEquals(listOf("Local_exam"),plan.notes.single().tags)
        assertEquals(1,plan.cards.size);assertTrue(plan.notes.single().fields.first().contains("Front"))
    }

}
