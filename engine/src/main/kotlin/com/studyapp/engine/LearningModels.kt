package com.studyapp.engine

import kotlinx.serialization.Serializable

@Serializable enum class LearningKind { FLASHCARD, NOTE, QA, SHEET }
private fun text(value: String, max: Int, name: String) { require(value.isNotBlank() && value.length <= max) { "$name must contain 1–$max characters" } }
internal fun validateLocation(id: String, subjectId: String, chapterId: String?, title: String) {
    require(validId(id) && validId(subjectId) && (chapterId == null || validId(chapterId))) { "Invalid content identifiers" }
    text(title, 300, "Title")
}
@Serializable data class Flashcard(val id: String = newId(), val front: String, val back: String, val hint: String = "", val ankiOrigin: AnkiCardOrigin? = null, val native: NativeCardSource? = null, val typed: TypedRecall? = null, val frontAudio: CardAudio? = null, val backAudio: CardAudio? = null) {
    fun validate() { require(validId(id)); text(front, 20_000, "Card front"); text(back, 40_000, "Card back"); require(hint.length <= 10_000); ankiOrigin?.validate(); typed?.validate(); frontAudio?.validate(); backAudio?.validate()
        native?.let { spec ->
            val faces = spec.faces()
            require(ankiOrigin == null && id == NativeCards.id(spec.groupId, spec.variant) && front == faces.first && back == faces.second && hint == spec.hint && typed == spec.typed && frontAudio == (if(spec.mode == NativeCardMode.REVERSED && spec.variant == 2) spec.backAudio else spec.frontAudio) && backAudio == (if(spec.mode == NativeCardMode.REVERSED && spec.variant == 2) spec.frontAudio else spec.backAudio)) { "Native source and rendered card differ" }
        }
    }
}
@Serializable data class Deck(val id: String = newId(), val subjectId: String, val chapterId: String? = null, val title: String, val cards: List<Flashcard> = emptyList(), val ankiArchiveId: String? = null) {
    fun validate() { validateLocation(id, subjectId, chapterId, title); require(cards.size <= 10_000 && cards.map { it.id }.distinct().size == cards.size) { "Use at most 10,000 cards with distinct identifiers" }; cards.forEach { it.validate() }
        require(cards.mapNotNull { it.native }.groupBy { it.groupId }.values.all { group -> group.map { it.copy(variant = 1) }.distinct().size == 1 }) { "Native card group contains conflicting authoring sources" }
        require(ankiArchiveId == null || validId(ankiArchiveId)) }
}
@Serializable data class Note(
    val id: String = newId(), val subjectId: String, val chapterId: String? = null, val title: String,
    val markdown: String = "", val sheet: Boolean = false, val tags: List<String> = emptyList(), val updatedAt: Long = 0,
    val sourceIds: List<String> = emptyList(),
) {
    val kind: LearningKind get() = if (sheet) LearningKind.SHEET else LearningKind.NOTE
    fun validate() {
        validateLocation(id, subjectId, chapterId, title)
        require(markdown.length <= 80_000) { "Notes support up to 80,000 characters" }
        require(tags.size <= 30 && tags.all { it.isNotBlank() && it.length <= 50 } && tags.distinct().size == tags.size) { "Invalid tags" }
        require(validTime(updatedAt) && sourceIds.size <= 5000 && sourceIds.all(::validId)) { "Invalid note metadata" }
    }
}
@Serializable data class KeywordPolicy(val required: List<String> = emptyList(), val supporting: List<String> = emptyList(), val threshold: Int = 60) {
    fun validate() {
        require(threshold in 0..100 && required.size + supporting.size <= 100)
        val terms = required + supporting
        require(terms.all { it.isNotBlank() && it.length <= 100 && RecallGuidance.normalize(it).isNotBlank() }) { "Keywords must contain words" }
        require(terms.map(RecallGuidance::normalize).distinct().size == terms.size) { "Duplicate keywords" }
    }
}
@Serializable data class RecallQuestion(val id: String = newId(), val prompt: String, val answer: String, val keywords: KeywordPolicy = KeywordPolicy()) {
    fun validate() { require(validId(id)); text(prompt, 20_000, "Prompt"); text(answer, 40_000, "Model answer"); keywords.validate() }
}
@Serializable data class QaBank(val id: String = newId(), val subjectId: String, val chapterId: String? = null, val title: String, val questions: List<RecallQuestion> = emptyList()) {
    fun validate() { validateLocation(id, subjectId, chapterId, title); require(questions.size <= 2000 && questions.map { it.id }.distinct().size == questions.size) { "Too many or duplicate prompts" }; questions.forEach { it.validate() } }
}
@Serializable data class LearningState(
    val itemId: String, val sourceId: String, val kind: LearningKind, val dueAt: Long,
    val intervalDays: Int = 0, val easePermille: Int = 2500, val repetitions: Int = 0, val lapses: Int = 0, val lastReviewedAt: Long? = null,
) {
    fun validate() { require(validId(itemId) && validId(sourceId) && validTime(dueAt) && intervalDays in 0..3650 && easePermille in 1300..3500 && repetitions >= 0 && lapses >= 0 && (lastReviewedAt == null || validTime(lastReviewedAt))) { "Invalid learning schedule" } }
}
@Serializable data class LearningSnapshot(val itemId: String, val sourceId: String, val subjectId: String, val kind: LearningKind, val title: String, val prompt: String, val answer: String, val hint: String = "", val keywords: KeywordPolicy = KeywordPolicy(), val typed: TypedRecall? = null, val frontAudio: CardAudio? = null, val backAudio: CardAudio? = null)
@Serializable data class LearningEvent(
    val id: String = newId(), val snapshot: LearningSnapshot, val response: String = "", val rating: Rating,
    val at: Long, val nextDueAt: Long?, val scheduled: Boolean,
) {
    fun validate() {
        require(validId(id) && validId(snapshot.itemId) && validId(snapshot.sourceId) && validId(snapshot.subjectId) && snapshot.title.isNotBlank() && snapshot.title.length <= 300 && snapshot.prompt.isNotBlank() && snapshot.answer.isNotBlank() && snapshot.hint.length <= 10_000)
        require(validTime(at) && (nextDueAt == null || (validTime(nextDueAt) && nextDueAt >= at)) && response.length <= 20_000 && snapshot.prompt.length <= 80_000 && snapshot.answer.length <= 80_000)
        require(scheduled == (nextDueAt != null)) { "Scheduled review needs a next due date" }; snapshot.frontAudio?.validate(); snapshot.backAudio?.validate(); require((snapshot.frontAudio == null && snapshot.backAudio == null) || snapshot.kind == LearningKind.FLASHCARD); snapshot.keywords.validate(); snapshot.typed?.validate(); require(snapshot.typed == null || snapshot.kind == LearningKind.FLASHCARD)
    }
}
object LearningScheduler {
    fun rate(old: LearningState, rating: Rating, now: Long): LearningState {
        old.validate(); require(now >= 0)
        val next = RevisionScheduler.review(ReviewState(old.itemId, old.sourceId, old.dueAt, old.intervalDays, old.easePermille, old.repetitions, old.lapses, old.lastReviewedAt), rating, now)
        return old.copy(dueAt = next.dueAt, intervalDays = next.intervalDays, easePermille = next.easePermille, repetitions = next.repetitions, lapses = next.lapses, lastReviewedAt = now)
    }
}
object LearningCatalog {
    fun items(decks: List<Deck>, notes: List<Note>, banks: List<QaBank>): List<LearningSnapshot> =
        decks.flatMap { d -> d.cards.map { c -> LearningSnapshot(c.id, d.id, d.subjectId, LearningKind.FLASHCARD, d.title, c.front, c.back, c.hint, typed = c.typed, frontAudio = c.frontAudio, backAudio = c.backAudio) } } +
        notes.filter { it.markdown.isNotBlank() }.map { n -> LearningSnapshot(n.id, n.id, n.subjectId, n.kind, n.title, n.title, n.markdown) } +
        banks.flatMap { b -> b.questions.map { q -> LearningSnapshot(q.id, b.id, b.subjectId, LearningKind.QA, b.title, q.prompt, q.answer, keywords = q.keywords) } }
}
