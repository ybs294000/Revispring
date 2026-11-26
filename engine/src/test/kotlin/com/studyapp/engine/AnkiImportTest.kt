package com.studyapp.engine

import java.time.Instant
import java.time.ZoneId
import org.junit.Test
import org.junit.Assert.*

class AnkiImportTest {
    private val subject = Subject("subject", "Science")
    private val model = AnkiModel("100", "Basic", fields = listOf("Front", "Back"), templates = listOf(AnkiTemplate("Card", "{{Front}}", "{{Back}}")))
    private val note = AnkiNote("200", model.id, "stable-guid", listOf("Front \\(x&lt;y\\)", "Back"))
    private val card = AnkiCardRecord("300", note.id, "400", 0, 2, 2, 7, 7, 2500, 4, 1, 0, 0)
    private val data = AnkiCollection(Instant.parse("2026-11-01T04:00:00Z").epochSecond, mapOf("400" to "Root::Cells"), mapOf(model.id to model), mapOf(note.id to note), listOf(card))
    private val now = Instant.parse("2026-11-25T12:00:00Z").toEpochMilli()
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun plan(d: AnkiCollection = data, existing: StudyPack = StudyPack(), keep: Boolean = false, unit: String? = null, name: String = "original.apkg", sha: String = "a".repeat(64)) =
        AnkiImport.plan(subject, d, name, sha, emptyMap(), existing, unit, keep, now, zone)
    private fun reject(block: () -> Unit) { try { block(); fail("Invalid Anki import accepted") } catch (_: IllegalArgumentException) {} }
    @Test fun nestedDecksBecomeStableNativeDecksAndUnitPathsWithSeparateOrigins() {
        val imported = plan()
        assertEquals("Cells", imported.pack.decks.single().title)
        assertEquals("Root", imported.pack.chapters.single().name)
        assertEquals(imported.pack.chapters.single().id, imported.pack.decks.single().chapterId)
        assertEquals(now, imported.pack.learningStates.single().dueAt)
        assertEquals(0, imported.pack.learningStates.single().repetitions)
        assertEquals(card, imported.pack.ankiArchives.single().cards.values.single())
        assertEquals(note.guid, imported.pack.ankiArchives.single().notes.single().guid)
        assertEquals(1, RichText.render(imported.pack.decks.single().cards.single().front).mathCount)
    }
    @Test fun transportNameImportTimeAndMapOrderDoNotChangeSourceOrNativeIdentities() {
        val first = plan()
        val again = plan(name = "renamed.apkg", sha = "b".repeat(64), existing = first.pack)
        assertEquals(first.pack.decks, again.pack.decks)
        assertEquals(first.pack.ankiArchives, again.pack.ankiArchives)
        assertTrue(again.pack.learningStates.isEmpty())
        val later = AnkiImport.plan(subject, data, "original.apkg", "a".repeat(64), emptyMap(), now = now + 1000, zone = zone)
        assertEquals(first.pack.decks, later.pack.decks)
    }
    @Test fun chosenUnitOverridesHierarchyAndAmbiguousExistingNamesReject() {
        val units = listOf(Chapter("unit", subject.id, "Chosen"))
        val selected = plan(existing = StudyPack(subjects = listOf(subject), chapters = units), unit = "unit")
        assertEquals("Root::Cells", selected.pack.decks.single().title)
        assertEquals("unit", selected.pack.decks.single().chapterId)
        reject { plan(unit = "missing") }
        reject { plan(existing = StudyPack(chapters = listOf(Chapter("one", subject.id, "Root"), Chapter("two", subject.id, "ROOT")))) }
    }
    @Test fun retainedDueDatesAreMappedExplicitlyWhileSuspendedCardsStayOutOfTheAutomaticQueue() {
        val kept = plan(keep = true)
        assertEquals(Instant.ofEpochSecond(data.createdSeconds).atZone(zone).plusDays(7).toInstant().toEpochMilli(), kept.pack.learningStates.single().dueAt)
        assertEquals(7, kept.pack.learningStates.single().intervalDays); assertEquals(4, kept.pack.learningStates.single().repetitions)
        val suspended = plan(data.copy(cards = listOf(card.copy(queue = -1))), keep = true)
        assertEquals(1, suspended.pack.learningStates.size); assertEquals(1, suspended.pack.decks.single().cards.size)
        assertTrue(suspended.pack.recallPolicies.single().paused)
        val item = LearningCatalog.items(suspended.pack.decks, emptyList(), emptyList()).single()
        assertFalse(RecallContext.from(suspended.pack).resolve(RecallContext.from(suspended.pack).target(item), Preferences()).included)
        val old = suspended.pack.copy(version = 4, recallPolicies = emptyList(), learningStates = emptyList())
        val upgraded = Portability.decode(Portability.json.encodeToString(StudyPack.serializer(), old))
        assertTrue(upgraded.recallPolicies.single().paused)
        assertTrue(suspended.warnings.any { it.contains("suspended") })
        reject { plan(data.copy(cards = listOf(card.copy(due = Long.MAX_VALUE))), keep = true) }
    }
    @Test fun nativeSchedulingMappingUsesCalendarDaysAcrossDst() {
        val dst = data.copy(createdSeconds = Instant.parse("2026-03-07T09:00:00Z").epochSecond, cards = listOf(card.copy(due = 2)))
        val localZone = ZoneId.of("America/New_York")
        val result = AnkiImport.plan(subject, dst, "dst.apkg", "a".repeat(64), emptyMap(), keepSchedule = true, now = now, zone = localZone)
        assertEquals(Instant.parse("2026-03-09T08:00:00Z").toEpochMilli(), result.pack.learningStates.single().dueAt)
    }
    @Test fun identityCollisionsAndMissingReferencesRejectRatherThanDroppingCards() {
        reject { plan(data.copy(cards = listOf(card, card.copy(id = "301")))) }
        reject { plan(data.copy(cards = listOf(card.copy(noteId = "999")))) }
        reject { plan(data.copy(cards = emptyList())) }
        try { AnkiImport.plan(subject, data, "source", "a".repeat(64), emptyMap(), now = now, zone = zone) { throw java.util.concurrent.CancellationException() }; fail("Cancellation swallowed") }
        catch (_: java.util.concurrent.CancellationException) {}
    }
}
