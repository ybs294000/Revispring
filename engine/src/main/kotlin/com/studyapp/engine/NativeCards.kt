package com.studyapp.engine

import java.util.UUID
import java.security.MessageDigest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.Serializable

@Serializable enum class NativeCardMode { BASIC, REVERSED, CLOZE, TEMPLATE, IMAGE_OCCLUSION }

/** Constrained Markdown templates: literal text plus these placeholders, no executable filters. */
@Serializable data class CardTemplate(val front: String = "{{front}}", val back: String = "{{back}}") {
    fun validate() {
        require(front.isNotBlank() && back.isNotBlank() && front.length <= 5000 && back.length <= 5000)
        listOf(front, back).forEach { source ->
            val stripped = SLOT.replace(source) { "" }
            require(!stripped.contains("{{") && !stripped.contains("}}")) { "Templates support only {{front}}, {{back}} and {{hint}}" }
        }
    }
    fun render(source: String, values: Map<String, String>, limit: Int): String {
        validate()
        // One pass: braces in user content are literal, never expanded recursively.
        return SLOT.replace(source) { values.getValue(it.groupValues[1]) }.also {
            require(it.isNotBlank() && it.length <= limit) { "Rendered card exceeds its content limit" }
        }
    }
    companion object { private val SLOT = Regex("\\{\\{(front|back|hint)\\}\\}") }
}

@Serializable data class TypedRecall(val alternatives: List<String>, val caseSensitive: Boolean = false) {
    fun validate() { TextBlank("typed-recall", "Typed recall", alternatives, caseSensitive).validate() }
    fun matches(response: String): Boolean {
        validate()
        return TextBlank("typed-recall", "Typed recall", alternatives, caseSensitive).accepts(response)
    }
}

/** Stored on each generated variant so selected exports remain independently editable. */
@Serializable data class NativeCardSource(
    val groupId: String,
    val mode: NativeCardMode,
    val front: String,
    val back: String,
    val hint: String = "",
    val variant: Int = 1,
    val template: CardTemplate = CardTemplate(),
    val typed: TypedRecall? = null,
    val frontAudio: CardAudio? = null,
    val backAudio: CardAudio? = null,
    val occlusion: ImageOcclusion? = null,
) {
    fun validate(generated:Boolean=true) {
        require(validId(groupId) && front.isNotBlank() && front.length <= 20_000 && back.length <= 40_000 && hint.length <= 10_000)
        require(mode in listOf(NativeCardMode.CLOZE, NativeCardMode.IMAGE_OCCLUSION) || back.isNotBlank()) { "Add an answer" }
        template.validate(); typed?.validate(); frontAudio?.validate(); backAudio?.validate()
        require(mode == NativeCardMode.TEMPLATE || template == CardTemplate()) { "Custom templates require template mode" }
        require(mode != NativeCardMode.REVERSED || typed == null) { "Set typed recall on a single-direction card" }
        require((mode == NativeCardMode.IMAGE_OCCLUSION) == (occlusion != null)) { "Image masks require image-occlusion mode" };occlusion?.validate(generated)
        require(variant in variants()) { "Invalid native card variant" }
    }
    fun variants(): List<Int> = when(mode) {
        NativeCardMode.CLOZE -> AnkiTemplates.clozeOrdinals(front).toList().also { require(it.isNotEmpty() && it.size <= 100) { "Use 1–100 cloze ordinals, such as {{c1::answer::hint}}" } }
        NativeCardMode.IMAGE_OCCLUSION -> requireNotNull(occlusion) { "Choose a diagram and covered regions" }.also { it.validate(false) }.regions.map { it.ordinal }
        NativeCardMode.REVERSED -> listOf(1, 2)
        else -> listOf(1)
    }
    fun faces(): Pair<String, String> {
        validate()
        return when(mode) {
            NativeCardMode.CLOZE -> AnkiTemplates.nativeCloze(front, variant, false) to
                (AnkiTemplates.nativeCloze(front, variant, true) + if(back.isBlank()) "" else "\n\n$back")
            NativeCardMode.REVERSED -> if(variant == 1) front to back else back to front
            NativeCardMode.TEMPLATE -> mapOf("front" to front, "back" to back, "hint" to hint).let {
                template.render(template.front, it, 20_000) to template.render(template.back, it, 40_000)
            }
            NativeCardMode.IMAGE_OCCLUSION -> requireNotNull(occlusion).let { image ->
                val region = image.regions.single { it.ordinal == variant }
                "$front\n\n![Covered region $variant](media:${image.maskedImages.getValue(variant)})" to
                    "${region.answer}\n\n${image.originalImage}".let { if(back.isBlank()) it else "$it\n\n$back" }
            }
            NativeCardMode.BASIC -> front to back
        }.also { (f, b) -> require(f.length <= 20_000 && b.length <= 40_000) { "Rendered card exceeds its content limit" } }
    }
}

object NativeCards {
    fun id(groupId: String, variant: Int): String = if(variant == 1) groupId else
        UUID.nameUUIDFromBytes("revispring-native:$groupId:$variant".toByteArray(Charsets.UTF_8)).toString()

    fun generate(source: NativeCardSource): List<Flashcard> = source.variants().map { variant ->
        val spec = source.copy(variant = variant)
        val (front, back) = spec.faces()
        Flashcard(id(spec.groupId, variant), front, back, spec.hint, native = spec, typed = spec.typed, frontAudio = if(spec.mode == NativeCardMode.REVERSED && variant == 2) spec.backAudio else spec.frontAudio, backAudio = if(spec.mode == NativeCardMode.REVERSED && variant == 2) spec.frontAudio else spec.backAudio).also { it.validate() }
    }

    /** Small saved-state version instead of serializing an entire generated group into Android Binder state. */
    fun version(cards: List<Flashcard>): String {
        require(cards.size <= 10000 && cards.map { it.id }.distinct().size == cards.size)
        val digest = MessageDigest.getInstance("SHA-256")
        cards.sortedBy { it.id }.forEach { card ->
            val bytes = Portability.json.encodeToString(card).toByteArray(Charsets.UTF_8)
            digest.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.size).array()); digest.update(bytes)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** Replace only this group against its expected version; preserve concurrent unrelated edits. */
    fun replace(deck: Deck, source: NativeCardSource, expected: List<Flashcard>): Deck = replace(deck, source, version(expected))
    fun replace(deck: Deck, source: NativeCardSource, expectedVersion: String, preserveLegacy: Boolean = false): Deck {
        val current = deck.cards.filter { (it.native?.groupId ?: it.id) == source.groupId }
        require(validMediaId(expectedVersion) && version(current) == expectedVersion) { "These cards changed. Reopen the editor before saving." }
        val generated = if(preserveLegacy && source.mode == NativeCardMode.BASIC && current.size == 1 && current.single().native == null) {
            source.validate()
            listOf(current.single().copy(front = source.front, back = source.back, hint = source.hint, typed = source.typed, frontAudio = source.frontAudio, backAudio = source.backAudio).also { it.validate() })
        } else generate(source)
        val removed = current.map { it.id }.toSet()
        require(generated.none { g -> deck.cards.any { it.id == g.id && it.id !in removed } }) { "Generated card identity conflicts with existing content" }
        val at = deck.cards.indexOfFirst { it.id in removed }.let { if(it < 0) deck.cards.size else it }
        val remaining = deck.cards.filter { it.id !in removed }.toMutableList()
        remaining.addAll(at.coerceAtMost(remaining.size), generated)
        return deck.copy(cards = remaining).also { it.validate() }
    }
}
