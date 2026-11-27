package com.studyapp.engine

import java.security.MessageDigest
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

/** Immutable excerpt of an original private asset; never a mutable playlist/URI reference. */
@Serializable data class CardAudio(val assetId: String, val startMs: Long, val endMs: Long, val label: String) {
    fun validate() {
        require(validMediaId(assetId) && startMs >= 0 && endMs > startMs && endMs <= 86_400_000 && label.isNotBlank() && label.length <= 300) { "Use a labelled audio excerpt with a valid start/end" }
    }
    fun validateAsset(assets: Map<String, StudyAttachment>) {
        validate()
        val asset = requireNotNull(assets[assetId]) { "Audio-card file is missing. Restore its bundle." }
        require(asset.kind == AttachmentKind.AUDIO && endMs <= requireNotNull(asset.durationMs)) { "Audio excerpt exceeds the recording duration" }
    }
    val mediaId: String get() {
        validate()
        return "card-audio-" + MessageDigest.getInstance("SHA-256").digest(Portability.json.encodeToString(this).toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }
}

object AudioCards {
    fun isCue(id: String?) = id?.startsWith("card-audio-") == true
    fun cues(pack: StudyPack): Map<String, CardAudio> = buildList {
        pack.decks.forEach { d -> d.cards.forEach { c -> c.frontAudio?.let(::add); c.backAudio?.let(::add); c.native?.frontAudio?.let(::add); c.native?.backAudio?.let(::add) } }
        pack.learningEvents.forEach { e -> e.snapshot.frontAudio?.let(::add); e.snapshot.backAudio?.let(::add) }
    }.associateBy { it.mediaId }
    fun validate(pack: StudyPack) {
        val assets = pack.workspace.attachments.associateBy { it.id }
        cues(pack).values.forEach { it.validateAsset(assets) }
    }
}
