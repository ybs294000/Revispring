package com.studyapp.android

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.os.Parcel
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.FileProvider
import androidx.compose.material3.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import com.studyapp.android.core.StudyTheme
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.core.ReminderDependencies
import com.studyapp.android.features.app.AppViewModel
import com.studyapp.android.features.learning.ui.CardEditor
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.minutes

@RunWith(AndroidJUnit4::class) class OcclusionUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>(ComposeUiTestConfig(testTimeout = 3.minutes))
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val deps get() = EntryPointAccessors.fromApplication(context, TestDependencies::class.java)
    @Before fun seed(): Unit = runBlocking(Dispatchers.IO) {
        deps.editors().resetForTests();deps.database().clearAllTables(); EntryPointAccessors.fromApplication(context, ReminderDependencies::class.java).settings().update { Preferences(shuffleCards = false) }
        deps.repository().save(Subject("s", "Visual science")); deps.content().save(Deck("d", "s", title = "Diagrams"))
    }
    private fun waitText(text: String) { rule.waitUntil(30000) { if(rule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty())runCatching {rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(text))};rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() } }
    private fun click(text: String, scroll: Boolean = true) {
        val matcher = (hasText(text) or hasContentDescription(text)) and hasClickAction() and !hasSetTextAction()
        rule.waitUntil(30000){if(rule.onAllNodes(matcher).fetchSemanticsNodes().isEmpty())runCatching {rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(matcher)};rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()}
        if(scroll) rule.onNode(matcher).performScrollTo()
        rule.onNode(matcher).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() }
    }
    private fun input(label:String,value:String){val match=hasText(label) and hasSetTextAction();rule.waitUntil(30000){rule.onAllNodes(match and isEnabled()).fetchSemanticsNodes().isNotEmpty()};rule.onNode(match).performScrollTo().performTextReplacement(value)}
    @Test fun importedDiagramRegionsNumericBoundsAndDraftRecreationProduceTwoPortableCards() {
        val file = File(context.cacheDir, "test-exports/occlusion-source.png").apply { parentFile!!.mkdirs() }
        val bitmap = Bitmap.createBitmap(100, 80, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }
        try { file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } } finally { bitmap.recycle() }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.testfiles", file)
        val registry = object: ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) { dispatchResult(requestCode, Activity.RESULT_OK, Intent().setData(uri)) }
        }
        val owner = object: ActivityResultRegistryOwner { override val activityResultRegistry = registry }
        lateinit var vm: AppViewModel
        rule.runOnUiThread { vm = ViewModelProvider(rule.activity)[AppViewModel::class.java]; rule.activity.findViewById<android.view.ViewGroup>(android.R.id.content).removeAllViews() }
        rule.waitUntil(30000) { vm.state.value.library.study.decks.any { it.id == "d" } }
        var saved by mutableStateOf(false)
        val restoration = StateRestorationTester(rule)
        restoration.setContent {
            val state by vm.state.collectAsState()
            StudyTheme(ThemeMode.DARK,ColorPalette.SKY) { Surface(Modifier.fillMaxSize()) { Box(Modifier.systemBarsPadding()) { CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                if(saved) Text("Saved image cards") else CardEditor("d", "image", true, state, vm) { saved = true }
            } } } }
        }
        try {
            click("Card type: Basic"); click("Image occlusion"); click("Choose occlusion image")
            input("Image description", "Cell diagram"); click("Choose image", false); waitText("Answer for region 1")
            input("Answer for region 1", "Nucleus"); click("Adjust region 1")
            input("Left percent", "10"); input("Top percent", "20"); input("Right percent", "70"); input("Bottom percent", "80"); click("Apply region", false)
            click("Add covered region"); input("Answer for region 2", "Membrane")
            restoration.emulateSavedInstanceStateRestore(); waitText("Answer for region 2")
            rule.onNode(hasText("Answer for region 2") and hasSetTextAction()).assert(hasText("Membrane"))
            rule.onNodeWithContentDescription("Region 2 image mask; use Adjust region for accessible numeric controls").performScrollTo()
            rule.mainClock.advanceTimeBy(500); rule.waitForIdle(); PhaseSixScreenshots.capture("phase6-occlusion-authoring.png")
            click("Save"); waitText("Saved image cards")
            val pack = runBlocking { deps.repository().snapshot() }; val cards = pack.decks.single().cards
            assertEquals(2, cards.size); assertEquals("Cell diagram",cards[0].native!!.occlusion!!.description); assertEquals(1000, cards[0].native!!.occlusion!!.regions[0].left)
            assertFalse(cards[0].front.contains("Nucleus")); assertTrue(cards[0].back.contains("Nucleus")); assertEquals(3, StudyBundle.mediaIds(pack).size)
        } finally { check(file.canonicalFile.parentFile!!.parentFile == context.cacheDir.canonicalFile); file.delete() }
    }
    @Test fun hundredVariantEditorKeepsSavedStateSmallAndSurvivesRealActivityRecreation() {
        val text = (1..100).joinToString(" ") { "{{c$it::Answer $it}}" } + "\n" + "Useful context sentence. ".repeat(350)
        val source = NativeCardSource("large", NativeCardMode.CLOZE, text, "Extra explanation. ".repeat(100))
        runBlocking { deps.content().save(Deck("d", "s", title = "Large cloze group", cards = NativeCards.generate(source))) }
        waitText("Visual science"); click("Visual science"); click("Flashcards"); click("Large cloze group")
        val edit = hasText("Edit") and hasClickAction()
        rule.onAllNodes(edit).onFirst().performScrollTo().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() }
        waitText("Cloze text")
        val savedBytes = AtomicInteger()
        val originalActivity = rule.activity
        val app = context.applicationContext as Application
        val callbacks = object: Application.ActivityLifecycleCallbacks {
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) { if(activity === originalActivity) { val parcel = Parcel.obtain(); try { parcel.writeBundle(state); savedBytes.set(parcel.dataSize()) } finally { parcel.recycle() } } }
            override fun onActivityCreated(activity: Activity, state: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivityDestroyed(activity: Activity) {}
        }
        app.registerActivityLifecycleCallbacks(callbacks)
        try { rule.activityRule.scenario.recreate(); waitText("Cloze text") } finally { app.unregisterActivityLifecycleCallbacks(callbacks) }
        assertTrue("Saved state was ${savedBytes.get()} bytes", savedBytes.get() in 1..400000)
        input("Extra explanation (optional)", "Updated after recreation"); click("Save")
        try { waitText("Add card") } catch(failure: Throwable) {
            val vm=ViewModelProvider(rule.activity)[AppViewModel::class.java]
            val canonical=runBlocking(Dispatchers.IO){deps.repository().snapshot().decks.single().cards.all {it.native?.back=="Updated after recreation"}}
            val draft=runBlocking {deps.editors().store.list().drafts.firstOrNull()?.draft}
            val status=draft?.let {runBlocking {(deps.editors().openCard("d",it.target.id,false,it.id) as? com.studyapp.android.data.DraftOpen.Ready)?.session?.state?.value}}
            throw AssertionError("Large-group save did not return: busy=${vm.busy.value}, error=${vm.message.value}, changed=${vm.state.value.library.study.decks.firstOrNull()?.cards?.firstOrNull()?.native?.back=="Updated after recreation"}, draftError=${status?.error}, draftDisk=${status?.diskError}, draftWorking=${status?.working}, canonicalUpdated=$canonical",failure)
        }
        val cards = runBlocking { deps.repository().snapshot().decks.single().cards }
        assertEquals(100, cards.size); assertTrue(cards.all { it.native!!.back == "Updated after recreation" })
    }
}
