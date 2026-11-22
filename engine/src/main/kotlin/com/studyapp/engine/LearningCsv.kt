package com.studyapp.engine

object FlashcardCsv {
    val header = listOf("studyapp_cards_version", "id", "front", "back", "hint")
    fun encode(cards: List<Flashcard>): String {
        cards.forEach { it.validate() }
        return (listOf(header) + cards.map { listOf("1", it.id, it.front, it.back, it.hint) }).joinToString("\r\n") { row -> row.joinToString(",") { "\"${it.replace("\"", "\"\"")}\"" } } + "\r\n"
    }
    fun decode(text: String): List<Flashcard> {
        require(text.toByteArray(Charsets.UTF_8).size <= Portability.MAX_BYTES)
        val rows = QuizCsv.parse(text.removePrefix("\uFEFF"))
        require(rows.firstOrNull() == header && rows.size <= 2001) { "Use the StudyApp flashcard CSV v1 template (maximum 2000 cards)" }
        return rows.drop(1).mapIndexed { index, row -> require(row.size == 5 && row[0] == "1") { "Invalid card CSV row ${index + 2}" }; Flashcard(row[1], row[2], row[3], row[4]).also { it.validate() } }
            .also { require(it.map { card -> card.id }.distinct().size == it.size) { "Duplicate card identifiers" } }
    }
}
