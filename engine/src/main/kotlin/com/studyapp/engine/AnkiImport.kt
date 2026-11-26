package com.studyapp.engine

import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import java.util.UUID
import kotlinx.serialization.encodeToString

data class AnkiCollection(
    val createdSeconds: Long, val decks: Map<String, String>, val models: Map<String, AnkiModel>,
    val notes: Map<String, AnkiNote>, val cards: List<AnkiCardRecord>,
)
data class AnkiImportPlan(val pack: StudyPack, val media: List<MediaAsset>, val locations: List<ImportLocation>, val warnings: List<String>)

/** Subject/unit placement, deterministic identities and native scheduling stay outside Android/UI. */
object AnkiImport {
    fun plan(
        subject: Subject, collection: AnkiCollection, sourceName: String, sourceSha256: String,
        images: Map<String, MediaAsset>, existing: StudyPack = StudyPack(), selectedUnit: String? = null,
        keepSchedule: Boolean = false, now: Long, zone: ZoneId, checkActive: () -> Unit = {},
    ): AnkiImportPlan {
        require(validId(subject.id) && subject.name.isNotBlank() && validTime(now))
        require(images.size <= 19_998); images.values.forEach { it.validate() }
        require(collection.cards.isNotEmpty()) { "The Anki package contains no cards" }
        val warnings = linkedSetOf<String>()
        warnings += if (keepSchedule) "Anki due dates/intervals are mapped to native scheduling. Native review uses Revispring's algorithm, not Anki FSRS; original common fields are retained separately."
            else "Cards start with a fresh native schedule. Original common Anki fields are retained for compatibility; Anki review logs are not imported."
        val archiveCards = linkedMapOf<String, AnkiCardRecord>()
        val grouped = linkedMapOf<String, MutableList<Flashcard>>()
        val rawDeckIds = mutableSetOf<String>()
        collection.cards.sortedBy { it.id.toLongOrNull() }.forEach { raw ->
            checkActive(); raw.validate()
            val note = requireNotNull(collection.notes[raw.noteId]) { "Missing Anki note" }
            val model = requireNotNull(collection.models[note.modelId]) { "Missing Anki model" }
            val path = requireNotNull(collection.decks[raw.deckId]) { "Missing Anki deck" }
            val id = stable("card", "${subject.id}|${note.guid}|${note.modelId}|${raw.ordinal}")
            require(archiveCards.put(id, raw) == null) { "Anki notes produce conflicting stable card identities" }
            val template = if (model.cloze) 0 else raw.ordinal
            val cloze = if (model.cloze) raw.ordinal + 1 else null
            val rendered = AnkiTemplates.render(model, note, template, cloze, path)
            val front = AnkiHtml.convert(rendered.front, images); val back = AnkiHtml.convert(rendered.back, images)
            warnings += rendered.notices.map { "${model.name}: $it" }; warnings += front.warnings; warnings += back.warnings
            require(warnings.size <= 50_000) { "Anki package has too many compatibility warnings" }
            val origin = AnkiCardOrigin(note.id, template, cloze, hash(front.source), hash(back.source))
            val card = Flashcard(id, front.source, back.source, ankiOrigin = origin)
            card.validate()
            grouped.getOrPut(raw.deckId) { mutableListOf() } += card; rawDeckIds += raw.deckId
        }
        val original = AnkiArchive("pending", sourceName, sourceSha256, collection.createdSeconds,
            collection.models.values.sortedBy { it.id }, collection.notes.values.sortedBy { it.id }, archiveCards.toSortedMap(),
            collection.decks.toSortedMap(), images.mapValues { it.value.id }.toSortedMap())
        original.validate()
        // File names, ZIP transport/compression and import clock are not source identity.
        val canonical = original.copy(sourceName = "Anki source", sourceSha256 = "0".repeat(64))
        val archiveId = "anki-archive-" + hash(Portability.json.encodeToString(canonical)).take(48)
        val previous = existing.ankiArchives.find { it.id == archiveId }
        val archive = if (previous == null) original.copy(id = archiveId) else {
            require(previous.copy(id = "pending", sourceName = canonical.sourceName, sourceSha256 = canonical.sourceSha256) == canonical) { "Anki source identity conflict" }
            previous
        }
        val units = existing.chapters.filter { it.subjectId == subject.id }
        val chosenUnit = selectedUnit?.let { id -> requireNotNull(units.find { it.id == id }) { "Selected unit is unavailable" } }
        val requiredUnits = linkedMapOf<String, Chapter>()
        val locations = mutableListOf<ImportLocation>()
        val decks = rawDeckIds.sortedBy { collection.decks.getValue(it) }.map { rawId ->
            checkActive()
            val path = collection.decks.getValue(rawId)
            val parent = path.substringBeforeLast("::", "").takeIf { it.isNotBlank() }
            val unit = chosenUnit ?: parent?.let { name ->
                val matches = units.filter { it.name.lowercase(Locale.ROOT) == name.lowercase(Locale.ROOT) }
                require(matches.size <= 1) { "Multiple units match $name; select a unit explicitly" }
                matches.singleOrNull() ?: Chapter(stable("unit", "${subject.id}|$name"), subject.id, name)
            }
            unit?.let { requiredUnits[it.id] = it }
            val deckId = stable("deck", "${subject.id}|$rawId")
            locations += ImportLocation(path, deckId, unit?.name)
            Deck(deckId, subject.id, unit?.id, if (chosenUnit == null) path.substringAfterLast("::") else path,
                grouped.getValue(rawId), archive.id).also { it.validate() }
        }
        val oldIds = existing.decks.flatMap { it.cards }.map { it.id }.toSet()
        val rawByNative = archive.cards
        val states = decks.flatMap { deck -> deck.cards.mapNotNull { card ->
            if (card.id in oldIds) return@mapNotNull null // never reset studied/paused existing cards
            val raw = rawByNative.getValue(card.id)
            if (raw.queue < 0) warnings += "Buried/suspended Anki cards are paused in Recall settings. Resume them explicitly; free practice stays available."
            val mapped = if (raw.queue < 0) raw.copy(queue = if (raw.type == 2) 2 else if (raw.type == 1 || raw.type == 3) 1 else 0) else raw
            if (keepSchedule) schedule(mapped, card.id, deck.id, collection.createdSeconds, now, zone)
            else LearningState(card.id, deck.id, LearningKind.FLASHCARD, now)
        } }
        val pauses = decks.flatMap { it.cards }.filter { it.id !in oldIds && rawByNative.getValue(it.id).queue < 0 }.map { RecallPolicy(RecallScope(RecallScopeKind.CARD, it.id), paused = true) }
        val pack = StudyPack(subjects = listOf(subject), chapters = requiredUnits.values.toList(), decks = decks, learningStates = states, ankiArchives = listOf(archive), recallPolicies = pauses)
        Portability.encode(pack) // validates complete graph and actual JSON byte limit before preview
        return AnkiImportPlan(pack, images.values.distinctBy { it.id }, locations, warnings.toList())
    }

    private fun schedule(raw: AnkiCardRecord, itemId: String, sourceId: String, created: Long, now: Long, zone: ZoneId): LearningState {
        val due = when (raw.queue) {
            1, 4 -> (raw.originalDue.takeIf { it > 0 } ?: raw.due).let { if (it > 0 && it <= MAX_EPOCH_MILLIS / 1000) it * 1000 else now }
            2, 3 -> {
                val days = raw.originalDue.takeIf { raw.originalDeckId > 0 && it > 0 } ?: raw.due
                require(days in -365_000..3_650_000) { "Anki review due day is out of range" }
                try { Instant.ofEpochSecond(created).atZone(zone).plusDays(days).toInstant().toEpochMilli().coerceIn(0, MAX_EPOCH_MILLIS) }
                catch (_: java.time.DateTimeException) { throw IllegalArgumentException("Anki review due date is unsupported") }
            }
            else -> now
        }
        val days = if (raw.interval < 0) ((-raw.interval.toLong() + 86_399) / 86_400).toInt().coerceIn(0, 3650) else raw.interval.coerceIn(0, 3650)
        return LearningState(itemId, sourceId, LearningKind.FLASHCARD, due, days,
            if (raw.factor == 0) 2500 else raw.factor.coerceIn(1300, 3500), raw.repetitions, raw.lapses,
            if (raw.repetitions > 0) (due - days * 86_400_000L).coerceIn(0, now) else null).also { it.validate() }
    }
    private fun stable(kind: String, value: String): String = "anki-$kind-" + UUID.nameUUIDFromBytes(value.toByteArray(Charsets.UTF_8))
    fun hash(value: String): String = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}
