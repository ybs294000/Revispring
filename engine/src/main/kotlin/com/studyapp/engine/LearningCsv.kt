package com.studyapp.engine

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

@Serializable private data class CardExtras(val native: NativeCardSource? = null, val typed: TypedRecall? = null, val frontAudio: CardAudio? = null, val backAudio: CardAudio? = null)

object FlashcardCsv {
    val header = listOf("studyapp_cards_version", "id", "front", "back", "hint")
    val headerV2 = header + "card_extras_json"
    fun encode(cards: List<Flashcard>): String {
        require(cards.size <= 10_000 && cards.map { it.id }.distinct().size == cards.size)
        cards.forEach { it.validate() }
        val advanced = cards.any { it.native != null || it.typed != null || it.frontAudio != null || it.backAudio != null }
        return (listOf(if(advanced) headerV2 else header) + cards.map {
            val row = listOf(if(advanced) "2" else "1", it.id, it.front, it.back, it.hint)
            if(advanced) row + Portability.json.encodeToString(CardExtras(it.native, it.typed, it.frontAudio, it.backAudio)) else row
        }).joinToString("\r\n") { row -> row.joinToString(",") { "\"${it.replace("\"", "\"\"")}\"" } } + "\r\n"
    }
    fun decode(text: String): List<Flashcard> {
        require(text.toByteArray(Charsets.UTF_8).size <= Portability.MAX_BYTES)
        val rows = QuizCsv.parse(text.removePrefix("\uFEFF"))
        val advanced = rows.firstOrNull() == headerV2
        require((advanced || rows.firstOrNull() == header) && rows.size <= 10_001) { "Use the StudyApp flashcard CSV v1 or v2 template (maximum 10,000 cards)" }
        return rows.drop(1).mapIndexed { index, row ->
            require(row.size == if(advanced) 6 else 5) { "Invalid card CSV row ${index + 2}" }
            require(row[0] == if(advanced) "2" else "1") { "Invalid card CSV version" }
            val extras = if(advanced) Portability.json.decodeFromString<CardExtras>(row[5]) else CardExtras()
            Flashcard(row[1], row[2], row[3], row[4], native = extras.native, typed = extras.typed, frontAudio = extras.frontAudio, backAudio = extras.backAudio).also { it.validate() }
        }
            .also { require(it.map { card -> card.id }.distinct().size == it.size) { "Duplicate card identifiers" } }
    }
}
