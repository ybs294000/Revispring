package com.studyapp.engine

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.security.MessageDigest

@Serializable enum class CollectionKind { QUIZ, DECK, NOTE, QA }
@Serializable data class CollectionKey(val kind: CollectionKind, val id: String)
@Serializable data class CollectionVersion(val key: CollectionKey, val sha256: String)
@Serializable data class CollectionDestination(val subjectId: String, val unitId: String? = null)

/** Receipts capture the content shown at confirmation, including questions/cards and settings. */
object BulkCollections {
    private fun hash(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
    fun versions(pack: StudyPack, keys: Set<CollectionKey>): List<CollectionVersion> {
        require(keys.isNotEmpty() && keys.size <= 1000 && keys.all { validId(it.id) }) { "Select 1–1000 collections" }
        return keys.sortedWith(compareBy<CollectionKey> { it.kind.name }.thenBy { it.id }).map { key ->
            val json = when (key.kind) {
                CollectionKind.QUIZ -> Portability.json.encodeToString(requireNotNull(pack.quizzes.find { it.id == key.id }) { "Selected quiz no longer exists" })
                CollectionKind.DECK -> Portability.json.encodeToString(requireNotNull(pack.decks.find { it.id == key.id }) { "Selected deck no longer exists" })
                CollectionKind.NOTE -> Portability.json.encodeToString(requireNotNull(pack.notes.find { it.id == key.id }) { "Selected note no longer exists" })
                CollectionKind.QA -> Portability.json.encodeToString(requireNotNull(pack.qaBanks.find { it.id == key.id }) { "Selected Q&A bank no longer exists" })
            }
            CollectionVersion(key, hash(json))
        }
    }
    fun apply(pack: StudyPack, expected: List<CollectionVersion>, destination: CollectionDestination?, delete: Boolean): StudyPack {
        require(expected.isNotEmpty() && expected.size <= 1000 && expected.map { it.key }.distinct().size == expected.size && expected.all { validMediaId(it.sha256) })
        val keys = expected.map { it.key }.toSet()
        require(versions(pack, keys) == expected.sortedWith(compareBy<CollectionVersion> { it.key.kind.name }.thenBy { it.key.id })) { "Selected content changed. Review the selection again." }
        require(delete == (destination == null))
        destination?.let { dest ->
            require(pack.subjects.any { it.id == dest.subjectId && !it.archived }) { "Choose an active destination subject" }
            require(dest.unitId == null || pack.chapters.any { it.id == dest.unitId && it.subjectId == dest.subjectId }) { "Destination unit changed or no longer exists" }
        }
        fun selected(kind: CollectionKind, id: String) = CollectionKey(kind, id) in keys
        val removedQuestions = if (delete) pack.quizzes.filter { selected(CollectionKind.QUIZ, it.id) }.flatMap { it.questions }.map { it.id }.toSet() else emptySet()
        val removedStudy = if (delete) keys.filter { it.kind != CollectionKind.QUIZ }.map { it.id }.toSet() else emptySet()
        var next = pack.copy(
            quizzes = pack.quizzes.mapNotNull { value -> if (!selected(CollectionKind.QUIZ, value.id)) value else if (delete) null else value.copy(subjectId = destination!!.subjectId, chapterId = destination.unitId) },
            decks = pack.decks.mapNotNull { value -> if (!selected(CollectionKind.DECK, value.id)) value else if (delete) null else value.copy(subjectId = destination!!.subjectId, chapterId = destination.unitId) },
            notes = pack.notes.mapNotNull { value -> if (!selected(CollectionKind.NOTE, value.id)) value else if (delete) null else value.copy(subjectId = destination!!.subjectId, chapterId = destination.unitId) },
            qaBanks = pack.qaBanks.mapNotNull { value -> if (!selected(CollectionKind.QA, value.id)) value else if (delete) null else value.copy(subjectId = destination!!.subjectId, chapterId = destination.unitId) },
            reviews = pack.reviews.filter { it.questionId !in removedQuestions },
            learningStates = pack.learningStates.filter { it.sourceId !in removedStudy },
        )
        next = next.copy(recallPolicies = RecallPolicies.reachable(next))
        Portability.validate(next)
        return next
    }
}
