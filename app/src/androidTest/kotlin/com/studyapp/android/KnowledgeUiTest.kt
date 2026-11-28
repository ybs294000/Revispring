package com.studyapp.android

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.core.ReminderDependencies
import com.studyapp.android.data.KnowledgeRepository
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import kotlin.time.Duration.Companion.minutes

@RunWith(AndroidJUnit4::class) class KnowledgeUiTest {
    @get:Rule val rule=createAndroidComposeRule<MainActivity>(ComposeUiTestConfig(testTimeout=3.minutes))
    private val context get()=ApplicationProvider.getApplicationContext<Context>()
    private val deps get()=EntryPointAccessors.fromApplication(context,TestDependencies::class.java)
    private val knowledge get()=KnowledgeRepository(deps.database(),deps.repository(),deps.content())
    @Before fun setup():Unit=runBlocking(Dispatchers.IO){
        deps.database().clearAllTables();EntryPointAccessors.fromApplication(context,ReminderDependencies::class.java).settings().update {Preferences(theme=ThemeMode.DARK)}
        deps.repository().save(Subject("s","Knowledge science"));deps.repository().save(Chapter("u","s","Cell chapter"))
        deps.content().save(Note("n","s","u","Transport note","A membrane gradient controls diffusion. [Read more](note:other)",tags=listOf("Biology")))
        deps.content().save(Note("other","s","u","Reference note","Osmosis and transport."))
        deps.content().save(Deck("d","s","u","Cell deck",listOf(Flashcard("c","How do particles move?","Down the gradient."))))
    }
    private fun waitText(text:String){try{rule.waitUntil(30000){if(rule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty())runCatching {rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(text))};rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()}}catch(error:Throwable){val tree=runCatching {rule.onRoot(useUnmergedTree=true).printToString()}.getOrDefault("No readable app tree");throw AssertionError("Missing $text. App semantics: ${tree.take(12000)}",error)}}
    private fun recreate(){
        val previous=rule.activity
        android.util.Log.i("KnowledgeSteps","Request activity recreation")
        rule.runOnUiThread {previous.recreate()}
        rule.waitUntil(30000){
            var resumed=false
            rule.runOnUiThread {resumed=androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).any {it is MainActivity && it!==previous}}
            resumed
        }
        rule.runOnUiThread {assertTrue("Previous activity must be destroyed",previous.isDestroyed)}
        android.util.Log.i("KnowledgeSteps","New activity resumed")
    }
    private fun healthyWindow(){val root=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.rootInActiveWindow;assertTrue("Android system error dialog blocks the app",root?.findAccessibilityNodeInfosByViewId("android:id/aerr_wait").isNullOrEmpty())}
    private fun show(matcher:SemanticsMatcher){if(rule.onAllNodes(matcher).fetchSemanticsNodes().isEmpty())rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(matcher)}
    private fun click(text:String,scroll:Boolean=true){android.util.Log.i("KnowledgeSteps","Click: $text");healthyWindow();val matcher=hasText(text) and hasClickAction() and !hasSetTextAction();show(matcher);if(scroll)rule.onNode(matcher).performScrollTo();rule.onNode(matcher).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick){it()}}
    private fun input(label:String,text:String,scroll:Boolean=true){android.util.Log.i("KnowledgeSteps","Input: $label");val matcher=hasText(label) and hasSetTextAction();show(matcher);if(scroll)rule.onNode(matcher).performScrollTo();rule.onNode(matcher).performTextReplacement(text)}
    private fun openSearch(){waitText("Knowledge science");click("Search all content & shortcuts");waitText("Find study content")}
    @Test fun contentSearchFindsAnswersAndRestoresQueryBeforeOpeningTheirSource(){
        openSearch();input("Search titles and content","gradient")
        waitText("View Cell deck · Card 1");recreate();waitText("Search titles and content")
        rule.onNode(hasText("Search titles and content") and hasSetTextAction()).assert(hasText("gradient"))
        waitText("View Cell deck · Card 1");click("View Cell deck · Card 1");waitText("Reveal answer preview");click("Reveal answer preview")
        waitText("Down the gradient.");click("Open deck");waitText("Add card")
    }
    @Test fun favouritesPinsTagsAndRecentItemsPersistAndNavigateBackToTheNote(){
        openSearch();input("Search titles and content","Transport note");waitText("View Transport note");click("View Transport note")
        waitText("Add favourite");click("Add favourite");waitText("Remove favourite");click("Pin item");waitText("Unpin item")
        click("Edit tags");input("Content tags","Biology\nRevision");recreate();waitText("Content tags")
        rule.onNode(hasText("Content tags") and hasSetTextAction()).assert(hasText("Biology\nRevision"));click("Save content tags",false)
        rule.waitUntil(30000){runBlocking(Dispatchers.IO){deps.repository().snapshot().notes.first {it.id=="n"}.tags.contains("Revision")}}
        click("Back",false);waitText("Find study content");click("Favourites");rule.onNodeWithText("Favourites").assertIsSelected();waitText("View Transport note")
        click("Pinned");rule.onNodeWithText("Pinned").assertIsSelected();waitText("View Transport note");click("Recent");rule.onNodeWithText("Recent").assertIsSelected();waitText("View Transport note")
        click("Open Transport note");waitText("Record reading")
        val saved=runBlocking(Dispatchers.IO){deps.repository().snapshot().workspace.knowledge};assertTrue(ContentRef(ContentKind.NOTE,"n") in saved.pins);assertTrue(saved.recent.any {it.ref==ContentRef(ContentKind.NOTE,"n")})
    }
    @Test fun inheritedChapterTagsRelationshipsAndConceptMapSurviveRealRecreation(){
        runBlocking(Dispatchers.IO){knowledge.tags(ContentRef(ContentKind.UNIT,"u"),emptyList(),listOf("Exam"),System.currentTimeMillis())}
        openSearch();input("Search titles and content","Transport note");waitText("View Transport note");click("View Transport note")
        waitText("Add relationship");click("Add relationship");input("Search target titles","Reference note",false)
        waitText("Reference note · Note");click("Reference note · Note");input("Relationship note (optional)","Read after this",false)
        recreate();waitText("Relationship note (optional)");rule.onNode(hasText("Relationship note (optional)") and hasSetTextAction()).assert(hasText("Read after this"));click("Save relationship",false)
        rule.waitUntil(30000){runBlocking(Dispatchers.IO){deps.repository().snapshot().workspace.knowledge.relations.size==1}}
        click("Show concept map");show(hasContentDescription("Concept map. All connected items have labelled controls below."))
        rule.onNodeWithContentDescription("Concept map. All connected items have labelled controls below.").performScrollTo();healthyWindow()
        if(android.os.Build.VERSION.SDK_INT>=37 && androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("capturePhaseSixScreenshots")=="true") {
            rule.mainClock.advanceTimeBy(5000);rule.waitForIdle();rule.onNodeWithContentDescription("Concept map. All connected items have labelled controls below.").performScrollTo()
            rule.waitUntil(10000){rule.onAllNodesWithText("Relationship updated").fetchSemanticsNodes().isEmpty()};PhaseSixScreenshots.capture("phase6-knowledge-map.png")
        }
        click("View Reference note");waitText("Reference note");click("Open content");waitText("Record reading")
    }
    @Test fun chapterShortcutOpensItsSelectedFolderAndSurvivesRecreation(){
        runBlocking(Dispatchers.IO){knowledge.favourite(ContentRef(ContentKind.UNIT,"u"),false,true)}
        openSearch();click("Favourites");rule.onNodeWithText("Favourites").assertIsSelected();waitText("Open Cell chapter");click("Open Cell chapter")
        waitText("Cell chapter");rule.onNodeWithText("Cell chapter").assertIsSelected()
        recreate();waitText("Cell chapter");rule.onNodeWithText("Cell chapter").assertIsSelected()
        click("All");rule.onNodeWithText("All").assertIsSelected();click("Organize",false);waitText("Add favourite")
        rule.onNodeWithText("Knowledge science").assertExists();rule.onNodeWithText("Subject").assertExists()
    }

}
