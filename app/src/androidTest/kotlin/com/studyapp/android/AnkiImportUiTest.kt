package com.studyapp.android

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.FileProvider
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.studyapp.android.data.ImageStorage
import com.studyapp.android.features.app.AppViewModel
import com.studyapp.android.features.app.ui.StudyApp
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import kotlinx.coroutines.*
import kotlin.time.Duration.Companion.minutes
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class AnkiImportUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>(ComposeUiTestConfig(testTimeout = 3.minutes))
    @Test fun realPackagePickerOptionsRestorationWarningsAndStudyNavigationUseTheActualApp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val deps = EntryPointAccessors.fromApplication(context, TestDependencies::class.java)
        runBlocking(Dispatchers.IO) { deps.database().clearAllTables(); deps.repository().save(Subject("ui-anki", "Anki classroom")) }
        val file = File(context.cacheDir, "test-exports/ui-anki.apkg").apply { parentFile!!.mkdirs() }
        InstrumentationRegistry.getInstrumentation().context.assets.open("anki/modern-scheduled.apkg").use { input -> file.outputStream().use { input.copyTo(it) } }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.testfiles", file)
        val registry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                dispatchResult(requestCode, Activity.RESULT_OK, Intent().setData(uri))
            }
        }
        val owner = object : ActivityResultRegistryOwner { override val activityResultRegistry = registry }
        lateinit var vm: AppViewModel
        rule.runOnUiThread {
            vm = ViewModelProvider(rule.activity)[AppViewModel::class.java]
            rule.activity.findViewById<android.view.ViewGroup>(android.R.id.content).removeAllViews()
        }
        val restoration = StateRestorationTester(rule)
        restoration.setContent { CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) { StudyApp(vm) } }
        fun waitText(text: String) = rule.waitUntil(30000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        try {
            waitText("Anki classroom"); rule.onNodeWithText("Anki classroom").performClick()
            rule.onNodeWithText("Flashcards").performClick()
            rule.onNodeWithText("Import Anki package").performScrollTo().performClick()
            rule.onNodeWithContentDescription("Import existing due dates").assertIsOff().performClick().assertIsOn()
            restoration.emulateSavedInstanceStateRestore()
            rule.onNodeWithContentDescription("Import existing due dates").assertIsOn()
            rule.onNodeWithText("Choose .apkg file").performClick()
            waitText("Import study data?")
            rule.onNodeWithText("2 verified images included").assertExists()
            rule.onNodeWithText("Review all import details").performClick()
            rule.waitUntil(10000) { rule.onAllNodesWithText("pronunciation.wav", substring = true).fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("Done").performClick()
            rule.onNodeWithText("Import with warnings").performClick()
            rule.waitUntil(30000) { !vm.busy.value && vm.state.value.library.study.decks.sumOf { it.cards.size } == 13 }
            rule.onNode(hasScrollAction()).performScrollToNode(hasText("Physics"))
            rule.onNodeWithText("Physics").performClick()
            waitText("Practice all"); rule.onNodeWithText("Practice all").performClick()
            waitText("Reveal answer"); rule.onNodeWithText("Reveal answer").performScrollTo().assertIsDisplayed()
            assertEquals(8, runBlocking(Dispatchers.IO) { deps.repository().snapshot().ankiArchives.single().notes.size })
        } finally {
            file.delete()
            runBlocking(Dispatchers.IO) {
                deps.repository().snapshot().ankiArchives.flatMap { it.mediaNames.values }.distinct().forEach { ImageStorage(context).readVerified(it)?.file?.parentFile?.deleteRecursively() }
            }
        }
    }
    @Test fun exportPickerPreservesFormatProgressAndProducesAReadablePackage() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val deps = EntryPointAccessors.fromApplication(context, TestDependencies::class.java)
        val subject = Subject("export-subject", "Export classroom")
        val deck = Deck("export-deck", subject.id, title = "Export formulas", cards = listOf(Flashcard("export-card", "Compute \\(\\frac12\\)", "Answer")))
        runBlocking(Dispatchers.IO) { deps.database().clearAllTables(); deps.repository().save(subject); deps.content().save(deck) }
        val file = File(context.cacheDir, "test-exports/ui-export.apkg").apply { parentFile!!.mkdirs() }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.testfiles", file)
        var launches = 0
        val registry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                launches++; dispatchResult(requestCode, Activity.RESULT_OK, Intent().setData(uri))
            }
        }
        val owner = object : ActivityResultRegistryOwner { override val activityResultRegistry = registry }
        lateinit var vm: AppViewModel
        rule.runOnUiThread {
            vm = ViewModelProvider(rule.activity)[AppViewModel::class.java]
            rule.activity.findViewById<android.view.ViewGroup>(android.R.id.content).removeAllViews()
        }
        val restoration = StateRestorationTester(rule)
        restoration.setContent { CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) { StudyApp(vm) } }
        try {
            rule.waitUntil(30000) { rule.onAllNodesWithText(subject.name).fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText(subject.name).performClick(); rule.onNodeWithText("Flashcards").performClick()
            rule.onNodeWithText(deck.title).performScrollTo().performClick()
            rule.onNodeWithText("Manage").performScrollTo().performClick()
            rule.onNodeWithText("Export Anki package").performClick()
            rule.onNodeWithContentDescription("Current compressed format").assertIsOn().performClick().assertIsOff()
            rule.onNodeWithContentDescription("Include native review progress").performScrollTo().assertIsOff().performClick().assertIsOn()
            restoration.emulateSavedInstanceStateRestore()
            rule.onNodeWithContentDescription("Current compressed format").assertIsOff()
            rule.onNodeWithContentDescription("Include native review progress").assertIsOn()
            rule.onNodeWithText("Choose destination").performClick()
            rule.waitUntil(30000) { launches == 1 && !vm.busy.value && file.isFile && file.length() > 0 }
            file.inputStream().use { input -> com.studyapp.android.data.AnkiFiles(context, ImageStorage(context)).preview(input, subject.copy(id = "other"), StudyPack(), null, false).use { result ->
                assertEquals(1, result.pack.decks.sumOf { it.cards.size })
                assertTrue(result.pack.decks.single().cards.single().front.contains("frac"))
            } }
            rule.waitUntil(10000) { rule.onAllNodesWithText("Anki export details").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("Done").performClick()
        } finally { file.delete() }
    }
}
