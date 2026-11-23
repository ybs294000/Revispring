package com.studyapp.engine

import kotlinx.serialization.Serializable
import java.util.Locale

@Serializable data class ExamPreset(val id: String = newId(), val name: String, val config: QuizConfig) {
    fun validate() {
        require(validId(id) && name.isNotBlank() && name == name.trim() && name.length <= 80) { "Use a preset name of 1–80 characters" }
        config.validate()
    }
}

/** Compare expected content as well as identity so stale editors cannot overwrite a later save. */
object ExamPresets {
    const val MAX_PRESETS = 50
    fun validate(values: List<ExamPreset>) {
        require(values.size <= MAX_PRESETS) { "At most 50 exam presets are supported" }
        values.forEach { it.validate() }
        require(values.map { it.id }.distinct().size == values.size) { "Duplicate preset identifier" }
        require(values.map { it.name.lowercase(Locale.ROOT) }.distinct().size == values.size) { "Use distinct preset names" }
    }
    fun save(values: List<ExamPreset>, next: ExamPreset, expected: ExamPreset? = null): List<ExamPreset> {
        validate(values)
        val old = values.find { it.id == next.id }
        require(old == expected && (expected == null || expected.id == next.id)) { "This preset changed. Open it again before saving." }
        val normalized = next.copy(name = next.name.trim())
        val result = if (old == null) values + normalized else values.map { if (it.id == next.id) normalized else it }
        validate(result)
        return result
    }
    fun remove(values: List<ExamPreset>, expected: ExamPreset): List<ExamPreset> {
        validate(values)
        require(values.find { it.id == expected.id } == expected) { "This preset changed. Open it again before deleting." }
        return values.filterNot { it.id == expected.id }
    }
}

enum class ProAccess { FREE, PRIVATE_BETA, PENDING, OWNED;
    val toolsAvailable: Boolean get() = this == PRIVATE_BETA || this == OWNED
}
enum class StorePurchaseState { PENDING, PURCHASED, OTHER }
data class PurchaseEvidence(val productId: String, val state: StorePurchaseState, val verified: Boolean)

/** Evidence must come from the store adapter, never from a study pack or an imported preference. */
object ProAccessPolicy {
    fun fromPurchases(privateBeta: Boolean, productId: String, evidence: List<PurchaseEvidence>): ProAccess {
        if (privateBeta) return ProAccess.PRIVATE_BETA
        require(productId.isNotBlank())
        val ours = evidence.filter { it.productId == productId }
        return when {
            ours.any { it.verified && it.state == StorePurchaseState.PURCHASED } -> ProAccess.OWNED
            ours.any { it.verified && it.state == StorePurchaseState.PENDING } -> ProAccess.PENDING
            else -> ProAccess.FREE
        }
    }
    /** Only a successful authoritative query can revoke an offline cached purchase. */
    fun afterQuery(previous: ProAccess, privateBeta: Boolean, productId: String, succeeded: Boolean, evidence: List<PurchaseEvidence>): ProAccess {
        if (privateBeta) return ProAccess.PRIVATE_BETA
        return if (succeeded) fromPurchases(false, productId, evidence) else if (previous == ProAccess.PRIVATE_BETA) ProAccess.FREE else previous
    }
}

data class VerifiedBackup(val uri: String, val at: Long) {
    fun validate() { require(uri.isNotBlank() && uri.length <= 8192 && validTime(at)) { "Invalid backup record" } }
}
data class BackupRetentionPlan(val retained: List<VerifiedBackup>, val prune: List<VerifiedBackup>)

object BackupRetention {
    /** Run only after a new file has been read back and verified. Never enumerate unrelated files. */
    fun afterVerified(previous: List<VerifiedBackup>, completed: VerifiedBackup, keep: Int): BackupRetentionPlan {
        require(keep in 3..30) { "Keep 3–30 verified backups" }
        require(previous.size <= 1000 && previous.map { it.uri }.distinct().size == previous.size) { "Invalid managed backup registry" }
        previous.forEach { it.validate() }; completed.validate()
        val older = previous.filterNot { it.uri == completed.uri }.sortedWith(compareByDescending<VerifiedBackup> { it.at }.thenBy { it.uri })
        // The newest completed write is protected even if the device clock went backwards.
        val retained = listOf(completed) + older.take(keep - 1)
        return BackupRetentionPlan(retained, older.drop(keep - 1))
    }
}
