package com.studyapp.android

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.core.ReminderDependencies
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.*
import androidx.room.withTransaction
import kotlin.time.Duration.Companion.minutes
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class ConvenienceUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>(ComposeUiTestConfig(testTimeout = 5.minutes))
    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val deps get() = EntryPointAccessors.fromApplication(context,TestDependencies::class.java)
    @Before fun prepare() = runBlocking(Dispatchers.IO) {
        deps.database().clearAllTables()
        EntryPointAccessors.fromApplication(context,ReminderDependencies::class.java).settings().update { Preferences(onboardingComplete=true) }
        deps.repository().save(Subject("one","Biology")); deps.repository().save(Subject("two","Chemistry")); deps.repository().save(Chapter("unit","two","Cells"))
        deps.repository().save(Quiz("quiz","one",title = "Practice exam",questions = listOf(Question("question",prompt = "What is four?",options = listOf(Option("a","4"),Option("b","3")),correctIds = setOf("a")))))
        deps.content().save(Deck("deck","one",title = "Recall cards",cards = listOf(Flashcard("card","Cell?","Life"))),1000)
        deps.content().save(Note("note","one",title = "Notes",markdown = "Keep"),1000)
    }
    private fun recreate(){
        lateinit var previous:MainActivity
        rule.runOnUiThread {previous=rule.activity;previous.recreate()}
        rule.waitUntil(30000){var ready=false;rule.runOnUiThread {ready=androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).any {it is MainActivity && it!==previous}};ready}
        rule.runOnUiThread {assertTrue(previous.isDestroyed)}
    }
    private fun click(text: String) {
        val matcher = hasText(text) and hasClickAction() and isEnabled()
        rule.waitUntil(30000) {
            if(rule.onAllNodes(matcher).fetchSemanticsNodes().isEmpty())runCatching {rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(matcher)}
            rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
        }
        val node = rule.onNode(matcher)
        if (runCatching { node.assertIsDisplayed() }.isFailure) node.performScrollTo()
        node.assertIsDisplayed().performClick()
    }
    @Test fun presetEditorRecreatesAndStartingQuizSnapshotsTheSelectedConfiguration() {
        rule.waitUntil(30000) { rule.onAllNodesWithText("Biology").fetchSemanticsNodes().isNotEmpty() }
        click("Settings"); click("Exam presets"); click("New preset")
        rule.onNode(hasSetTextAction() and hasText("Preset name")).performTextReplacement("Timed practice")
        click("Edit exam settings")
        rule.onNode(hasSetTextAction() and hasText("Exam timer seconds (0 = off)")).performScrollTo().performTextReplacement("900")
        click("Save")
        recreate()
        rule.onNode(hasSetTextAction() and hasText("Preset name")).assertTextContains("Timed practice")
        click("Save")
        rule.waitUntil(10000) { runBlocking(Dispatchers.IO) { deps.repository().snapshot().examPresets.size == 1 } }
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        click("Library"); click("Biology"); click("Practice exam"); click("Start with preset"); click("Timed practice")
        rule.waitUntil(20000) { runBlocking(Dispatchers.IO) { deps.repository().snapshot().attempts.size == 1 } }
        val pack = runBlocking(Dispatchers.IO) { deps.repository().snapshot() }
        assertEquals(900,pack.attempts.single().config.totalSeconds); assertEquals(0,pack.quizzes.single().config.totalSeconds)
    }
    @Test fun bulkMoveRestoresSelectionAndDestinationAcrossRecreation() {
        rule.waitUntil(30000) { rule.onAllNodesWithText("Biology").fetchSemanticsNodes().isNotEmpty() }
        click("Biology"); click("Manage collections"); click("Recall cards"); click("Notes"); click("Move selected")
        click("Chemistry"); click("Chapter: None"); click("Cells")
        recreate()
        click("Move")
        rule.waitUntil(20000) { runBlocking(Dispatchers.IO) { deps.repository().snapshot().decks.single().subjectId == "two" } }
        val pack = runBlocking(Dispatchers.IO) { deps.repository().snapshot() }
        assertEquals("unit",pack.decks.single().chapterId); assertEquals("unit",pack.notes.single().chapterId)
        assertEquals(setOf("card","note"),pack.learningStates.map { it.itemId }.toSet())
        assertTrue(pack.learningStates.all { it.dueAt == 1000L })
    }
    @Test fun bulkDeletionClearsSelectionInTheCurrentOwnerAfterAnInterruptedWrite(){
        rule.waitUntil(30000){rule.onAllNodesWithText("Biology").fetchSemanticsNodes().isNotEmpty()}
        click("Biology");click("Manage collections");click("Recall cards");click("Notes");click("Delete selected")
        val acquired=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>();val scope=CoroutineScope(Dispatchers.IO+SupervisorJob())
        val blocker=scope.launch {deps.database().withTransaction {acquired.complete(Unit);release.await()}}
        runBlocking {withTimeout(10000){acquired.await()}}
        try {
            click("Move selected to Trash");recreate();rule.onNodeWithText("Move selected to Trash").assertIsNotEnabled()
            release.complete(Unit)
            rule.waitUntil(30000){rule.onAllNodesWithText("0 selected · select up to 1000").fetchSemanticsNodes().isNotEmpty()}
            val pack=runBlocking(Dispatchers.IO){deps.repository().snapshot()};assertTrue(pack.notes.isEmpty());assertTrue(pack.decks.isEmpty());assertEquals(1,pack.quizzes.size);assertEquals(2,pack.workspace.trash.size);assertTrue(pack.learningStates.isEmpty())
        }finally{release.complete(Unit);runBlocking {blocker.join()};scope.cancel()}
    }

}
