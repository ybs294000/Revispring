package com.studyapp.engine

import kotlinx.serialization.Serializable

/** Original common Anki card fields. These are provenance, never a claim of native FSRS parity. */
@Serializable data class AnkiCardRecord(
    val id: String, val noteId: String, val deckId: String, val ordinal: Int,
    val type: Int, val queue: Int, val due: Long, val interval: Int,
    val factor: Int, val repetitions: Int, val lapses: Int, val originalDue: Long, val originalDeckId: Long,
) {
    fun validate() {
        require(listOf(id, noteId, deckId).all { it.toLongOrNull()?.let { n -> n > 0 } == true }) { "Invalid original Anki identifier" }
        require(ordinal in 0..999 && type in 0..3 && queue in -3..4 && factor >= 0 && repetitions >= 0 && lapses >= 0 && originalDeckId >= 0) { "Invalid original Anki scheduling fields" }
        require(due in -Int.MAX_VALUE.toLong()..MAX_EPOCH_MILLIS / 1000 && originalDue in -Int.MAX_VALUE.toLong()..MAX_EPOCH_MILLIS / 1000) { "Original Anki due date is out of range" }
    }
}

/** Stored once per import, independently of how many native decks share its notes/models.
 * Media names map original filenames to validated immutable media identities.
 */
@Serializable data class AnkiArchive(
    val id: String, val sourceName: String, val sourceSha256: String, val createdSeconds: Long,
    val models: List<AnkiModel>, val notes: List<AnkiNote>, val cards: Map<String, AnkiCardRecord>,
    val decks: Map<String, String>, val mediaNames: Map<String, String> = emptyMap(),
) {
    fun validate() {
        require(validId(id) && sourceName.isNotBlank() && sourceName.length <= 255 && sourceName.none { it.code < 32 } && validMediaId(sourceSha256)) { "Invalid Anki source identity" }
        require(createdSeconds in 0..MAX_EPOCH_MILLIS / 1000 && models.size <= 1000 && notes.size <= 50_000 && cards.size <= 100_000 && decks.size <= 50_000 && mediaNames.size <= 19_998) { "Anki source exceeds its supported limits" }
        require(models.map { it.id }.distinct().size == models.size && notes.map { it.id }.distinct().size == notes.size && cards.values.map { it.id }.distinct().size == cards.size) { "Duplicate Anki provenance identifiers" }
        models.forEach { it.validate() }; val types = models.associateBy { it.id }
        notes.forEach { it.validate(); require(it.fields.size == types[it.modelId]?.fields?.size) { "Missing Anki provenance model" } }
        val noteMap = notes.associateBy { it.id }
        require(decks.all { (id, name) -> id.toLongOrNull()?.let { it > 0 } == true && name.isNotBlank() && name.length <= 300 }) { "Invalid original Anki deck" }
        cards.forEach { (nativeId, card) ->
            require(validId(nativeId)); card.validate()
            val model = noteMap[card.noteId]?.let { types[it.modelId] }
            require(model != null && card.deckId in decks && (model.cloze || card.ordinal in model.templates.indices)) { "Disconnected Anki provenance card" }
        }
        require(mediaNames.all { (name, id) -> name.isNotBlank() && name.length <= 255 && name.none { it.code < 32 || it == '/' || it == '\\' } && name !in setOf(".", "..") && validMediaId(id) }) { "Invalid original Anki media reference" }
    }
}
