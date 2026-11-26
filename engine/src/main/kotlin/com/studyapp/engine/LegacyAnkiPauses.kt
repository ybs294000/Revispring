package com.studyapp.engine

/** Add persistent pauses when upgrading old sources that deliberately had no automatic schedule. */
object LegacyAnkiPauses {
    fun policies(archives: List<AnkiArchive>, decks: List<Deck>, scheduledIds: Set<String>): List<RecallPolicy> {
        val sources = archives.associateBy { it.id }
        return decks.flatMap { deck ->
            val source = sources[deck.ankiArchiveId]
            deck.cards.filter { it.id !in scheduledIds && (source?.cards?.get(it.id)?.queue ?: 0) < 0 }
                .map { RecallPolicy(RecallScope(RecallScopeKind.CARD, it.id), paused = true) }
        }.distinctBy { it.scope }
    }
}
