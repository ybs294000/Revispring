package com.studyapp.engine

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class ProToolsTest {
    private fun rejects(block: () -> Unit) { try { block(); fail("Expected rejection") } catch (_: IllegalArgumentException) {} }
    private val preset = ExamPreset("exam", "Timed practice", QuizConfig(totalSeconds = 120, marking = Marking(4000, -1000, 500)))

    @Test fun presetsNormalizeNamesRoundTripAndSnapshotConfiguration() {
        val saved = ExamPresets.save(emptyList(), preset.copy(name = "  Timed practice  ")).single()
        assertEquals(preset, saved)
        val json = Portability.json.encodeToString(ExamPreset.serializer(), saved)
        assertEquals(saved, Portability.json.decodeFromString(ExamPreset.serializer(), json))
        val q = Question("q", "Choose", options = listOf(Option("a", "A"), Option("b", "B")), correctIds = setOf("a"))
        val attempt = QuizEngine.start(Quiz("quiz", "subject", title = "Quiz", questions = listOf(q)), saved.config, 1000)
        val changed = ExamPresets.save(listOf(saved), saved.copy(config = saved.config.copy(totalSeconds = 30)), saved).single()
        assertEquals(120, attempt.config.totalSeconds); assertEquals(30, changed.config.totalSeconds)
    }
    @Test fun stalePresetSavesAndDeletesCannotOverwriteCurrentContent() {
        val changed = preset.copy(name = "Changed")
        rejects { ExamPresets.save(listOf(changed), preset.copy(name = "Stale"), preset) }
        rejects { ExamPresets.remove(listOf(changed), preset) }
        rejects { ExamPresets.save(listOf(preset), preset) }
        assertTrue(ExamPresets.remove(listOf(preset), preset).isEmpty())
    }
    @Test fun invalidPresetNamesIdsConfigurationsAndDuplicateNamesAreRejected() {
        rejects { ExamPresets.save(emptyList(), preset.copy(name = "  ")) }
        rejects { ExamPresets.save(emptyList(), preset.copy(name = "x".repeat(81))) }
        rejects { ExamPresets.save(emptyList(), preset.copy(id = "../bad")) }
        rejects { ExamPresets.save(emptyList(), preset.copy(config = QuizConfig(passPercent = 101))) }
        rejects { ExamPresets.save(listOf(preset), preset.copy(id = "other", name = "TIMED PRACTICE")) }
        rejects { ExamPresets.validate(listOf(preset, preset)) }
    }
    @Test fun presetLimitAllowsEditsWithoutAllowingMoreCreations() {
        val all = (1..50).map { preset.copy(id = "p$it", name = "Preset $it") }
        rejects { ExamPresets.save(all, preset) }
        assertEquals(50, ExamPresets.save(all, all.first().copy(name = "Renamed"), all.first()).size)
    }
    @Test fun pendingOrUnverifiedPurchasesNeverUnlockTools() {
        val pending = PurchaseEvidence("pro", StorePurchaseState.PENDING, true)
        assertEquals(ProAccess.PENDING, ProAccessPolicy.fromPurchases(false, "pro", listOf(pending)))
        assertFalse(ProAccess.PENDING.toolsAvailable)
        assertEquals(ProAccess.FREE, ProAccessPolicy.fromPurchases(false, "pro", listOf(pending.copy(state = StorePurchaseState.PURCHASED, verified = false))))
        assertEquals(ProAccess.FREE, ProAccessPolicy.fromPurchases(false, "pro", listOf(pending.copy(productId = "unrelated", state = StorePurchaseState.PURCHASED))))
        assertEquals(ProAccess.OWNED, ProAccessPolicy.fromPurchases(false, "pro", listOf(pending, pending.copy(state = StorePurchaseState.PURCHASED))))
    }
    @Test fun networkFailurePreservesCachedOwnershipButSuccessfulEmptyQueryRevokesIt() {
        assertEquals(ProAccess.OWNED, ProAccessPolicy.afterQuery(ProAccess.OWNED, false, "pro", false, emptyList()))
        assertEquals(ProAccess.FREE, ProAccessPolicy.afterQuery(ProAccess.OWNED, false, "pro", true, emptyList()))
    }
    @Test fun betaAccessIsNotATransferablePurchaseEntitlement() {
        assertEquals(ProAccess.PRIVATE_BETA, ProAccessPolicy.fromPurchases(true, "pro", emptyList()))
        assertTrue(ProAccess.PRIVATE_BETA.toolsAvailable)
        assertEquals(ProAccess.FREE, ProAccessPolicy.afterQuery(ProAccess.PRIVATE_BETA, false, "pro", false, emptyList()))
    }
    @Test fun backupRetentionProtectsLatestWriteDuringClockRollback() {
        val old = (1..7).map { VerifiedBackup("content://owned/$it", it * 1000L) }
        val completed = VerifiedBackup("content://owned/new", 0)
        val plan = BackupRetention.afterVerified(old, completed, 3)
        assertEquals(listOf(completed, old.last(), old[5]), plan.retained)
        assertFalse(plan.prune.any { it.uri == completed.uri })
        assertEquals(5, plan.prune.size)
    }
    @Test fun retentionNeverDeletesAnUnregisteredUriAndPartitionIsLossless() {
        val random = Random(42)
        repeat(100) {
            val old = (0 until random.nextInt(0, 100)).map { VerifiedBackup("content://owned/$it", random.nextLong(100000)) }
            val completed = VerifiedBackup("content://owned/new", random.nextLong(100000))
            val keep = random.nextInt(3, 31)
            val plan = BackupRetention.afterVerified(old, completed, keep)
            assertTrue(plan.retained.size <= keep)
            assertTrue(plan.retained.contains(completed))
            assertTrue(plan.prune.all { it in old })
            assertTrue(plan.retained.intersect(plan.prune.toSet()).isEmpty())
            assertEquals((old + completed).toSet(), (plan.retained + plan.prune).toSet())
        }
    }
    @Test fun invalidBackupRegistriesFailBeforeProducingADeletionPlan() {
        val entry = VerifiedBackup("content://owned/1", 1000)
        rejects { BackupRetention.afterVerified(listOf(entry, entry), entry, 3) }
        rejects { BackupRetention.afterVerified(emptyList(), entry.copy(at = -1), 3) }
        rejects { BackupRetention.afterVerified(emptyList(), entry, 2) }
        rejects { BackupRetention.afterVerified(emptyList(), entry, 31) }
        assertTrue(BackupRetention.afterVerified(listOf(entry), entry, 3).prune.isEmpty())
    }
}
