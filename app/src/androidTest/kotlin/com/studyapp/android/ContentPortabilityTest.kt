package com.studyapp.android

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.features.app.AppViewModel
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File

/** Exercise the actual ContentResolver boundary used by Android's document picker. */
@RunWith(AndroidJUnit4::class) class ContentPortabilityTest {
    @get:Rule val activity = ActivityScenarioRule(MainActivity::class.java)
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val deps get() = EntryPointAccessors.fromApplication(context, TestDependencies::class.java)
    private lateinit var vm: AppViewModel
    private val subject = Subject("portable-subject", "Biology")
    @Before fun setup() {
        runBlocking(Dispatchers.IO) { deps.database().clearAllTables(); deps.repository().save(subject) }
        activity.scenario.onActivity { vm = ViewModelProvider(it)[AppViewModel::class.java] }
        runBlocking { withTimeout(10000) { while (!vm.state.value.loaded) delay(25) } }
    }
    private fun uri(name: String, body: String = ""): Uri {
        val file = File(context.cacheDir, "test-exports/$name"); file.parentFile!!.mkdirs(); file.writeText(body, Charsets.UTF_8)
        return FileProvider.getUriForFile(context, "${context.packageName}.testfiles", file)
    }
    private fun action(expected: String, block: () -> Unit) {
        activity.scenario.onActivity { vm.message.value = null; block() }
        runBlocking { withTimeout(15000) { while (vm.message.value == null || vm.busy.value) delay(25) } }
        assertEquals(expected, vm.message.value)
    }
    @Test fun fullBackupThroughContentUriRestoresContentProgressSessionsAndPlans() = runBlocking {
        deps.content().save(Deck("deck", subject.id, title = "Cells", cards = listOf(Flashcard("card", "Front", "Back"))), 1000)
        deps.content().save(Note("note", subject.id, title = "नोट", markdown = "# ऊर्जा\n\nATP → energy"), 1000)
        deps.content().save(QaBank("bank", subject.id, title = "Recall", questions = listOf(RecallQuestion("prompt", "Energy?", "ATP"))), 1000)
        deps.content().rate("card", Rating.GOOD, "Nucleus", true, 1000, "event", Preferences(), 2000)
        val session = deps.content().startSession(subject.id, "Read", 0, SessionKind.FOCUS, 1000)
        deps.content().changeSession(session.id, 5000) { SessionEngine.finish(it, 5000) }
        deps.content().save(DailyPlan("2026-11-23", listOf(PlanTask(title = "Continue"))))
        val before = deps.repository().snapshot()
        val target = uri("workspace.json")
        action("Export saved") { vm.export(target) }
        val text = context.contentResolver.openInputStream(target)!!.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val decoded = Portability.decode(text)
        assertEquals(before.copy(preferences = decoded.preferences), decoded)
        deps.database().clearAllTables()
        activity.scenario.onActivity { vm.previewImport(target) }
        withTimeout(15000) { while (vm.pendingImport.value == null || vm.busy.value) delay(25) }
        action("Import complete") { vm.confirmImport(false) }
        assertEquals(before, deps.repository().snapshot())
    }
    @Test fun markdownAndFlashcardCsvRoundTripThroughContentUris() = runBlocking {
        val body = "# कोशिका\n\n**DNA** → nucleus\n\n<script>plain text</script>"
        action("Markdown imported") { vm.importNote(uri("Cell notes.md", body), subject.id, null, false) }
        val note = deps.repository().snapshot().notes.single()
        assertEquals("Cell notes", note.title); assertEquals(body, note.markdown)
        val output = uri("export.md")
        action("Export saved") { vm.exportStudy(output, note.id, LearningKind.NOTE, "md") }
        assertEquals(body, context.contentResolver.openInputStream(output)!!.bufferedReader(Charsets.UTF_8).use { it.readText() })
        val cards = listOf(Flashcard("csv-card", "Where, exactly?", "Line one\nLine two: ऊर्जा", "Hint \"one\""))
        deps.content().save(Deck("deck", subject.id, title = "Imported"))
        action("Cards imported") { vm.importCards(uri("cards.csv", FlashcardCsv.encode(cards)), "deck") }
        assertEquals(cards, deps.repository().snapshot().decks.single().cards)
        val csv = uri("export.csv")
        action("Export saved") { vm.exportStudy(csv, "deck", LearningKind.FLASHCARD, "csv") }
        assertEquals(cards, FlashcardCsv.decode(context.contentResolver.openInputStream(csv)!!.bufferedReader(Charsets.UTF_8).use { it.readText() }))
    }
    @Test fun invalidPreviewClearsPreviouslyChosenBackup() = runBlocking {
        val valid = uri("valid.json", Portability.encode(StudyPack(subjects = listOf(subject))))
        activity.scenario.onActivity { vm.previewImport(valid) }
        withTimeout(10000) { while (vm.pendingImport.value == null || vm.busy.value) delay(25) }
        val before = deps.repository().snapshot()
        activity.scenario.onActivity { vm.message.value = null; vm.previewImport(uri("broken.json", "{broken")) }
        withTimeout(10000) { while (vm.busy.value || vm.message.value == null) delay(25) }
        assertNull(vm.pendingImport.value)
        action("Choose a file first") { vm.confirmImport(false) }
        assertEquals(before, deps.repository().snapshot())
    }
    @Test fun utf8BomNoteAndJsonImportThroughContentResolver() = runBlocking {
        action("Markdown imported") { vm.importNote(uri("bom.md", "\uFEFF# ऊर्जा"), subject.id, null, false) }
        assertEquals("# ऊर्जा", deps.repository().snapshot().notes.single().markdown)
        val target = uri("bom.json", "\uFEFF" + Portability.encode(StudyPack(subjects = listOf(subject))))
        activity.scenario.onActivity { vm.previewImport(target) }
        withTimeout(10000) { while (vm.pendingImport.value == null || vm.busy.value) delay(25) }
        assertEquals(subject, vm.pendingImport.value!!.subjects.single())
    }
    @Test fun overlappingOperationsRemainBusyUntilBothFinish() = runBlocking {
        val firstEntered = CompletableDeferred<Unit>(); val secondEntered = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>(); val releaseSecond = CompletableDeferred<Unit>()
        try {
            activity.scenario.onActivity {
                vm.task("First finished") { firstEntered.complete(Unit); releaseFirst.await() }
                vm.task("Second finished") { secondEntered.complete(Unit); releaseSecond.await() }
            }
            withTimeout(10000) { firstEntered.await(); secondEntered.await() }
            assertTrue(vm.busy.value)
            releaseFirst.complete(Unit)
            withTimeout(10000) { while (vm.message.value != "First finished") delay(25) }
            assertTrue("Second operation is still active", vm.busy.value)
            releaseSecond.complete(Unit)
            withTimeout(10000) { while (vm.busy.value) delay(25) }
            assertFalse(vm.busy.value)
        } finally { releaseFirst.complete(Unit); releaseSecond.complete(Unit) }
    }

}
