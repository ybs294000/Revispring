package com.studyapp.android

import android.os.Parcel
import androidx.activity.compose.setContent
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.SemanticsActions
import androidx.lifecycle.ViewModelProvider
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.core.ReminderDependencies
import com.studyapp.android.features.app.AppViewModel
import com.studyapp.android.features.app.ui.StudyApp
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import kotlin.time.Duration.Companion.minutes

@RunWith(AndroidJUnit4::class) class NoteDraftUiTest {
    @get:Rule val rule=createAndroidComposeRule<MainActivity>(ComposeUiTestConfig(testTimeout=3.minutes))
    private val deps get()=EntryPointAccessors.fromApplication(ApplicationProvider.getApplicationContext(),TestDependencies::class.java)
    @Before fun setup()=runBlocking(Dispatchers.IO){
        deps.noteEditors().resetForTests();deps.database().clearAllTables()
        EntryPointAccessors.fromApplication(ApplicationProvider.getApplicationContext(),ReminderDependencies::class.java).settings().update {Preferences()}
        deps.repository().save(Subject("draft-ui-subject","Biology"))
        deps.content().save(Note("draft-ui-note","draft-ui-subject",title="Cell notes",markdown="Original body"),1000)
    }
    @After fun cleanup()=runBlocking {deps.noteEditors().resetForTests()}
    private fun waitText(text:String){rule.waitUntil(30000){if(rule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty())runCatching {rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(text))};rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()}}
    private fun healthy(){val root=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.rootInActiveWindow;assertTrue("System error dialog blocks the app",root?.findAccessibilityNodeInfosByViewId("android:id/aerr_wait").isNullOrEmpty())}
    private fun click(text:String){healthy();waitText(text);val matcher=hasText(text) and hasClickAction() and !hasSetTextAction();runCatching {rule.onNode(matcher).performScrollTo()};rule.onNode(matcher).performSemanticsAction(SemanticsActions.OnClick){it()}}
    private fun input(label:String,text:String){waitText(label);rule.onNode(hasText(label) and hasSetTextAction()).performScrollTo().performTextReplacement(text)}
    private fun open(){waitText("Biology");click("Biology");click("Notes");click("Cell notes");click("Edit");waitText("Markdown content")}
    private fun body(text:String){
        fun current()=rule.onAllNodes(hasText("Markdown content") and hasSetTextAction()).fetchSemanticsNodes().singleOrNull()?.config?.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.EditableText)?.text
        try{rule.waitUntil(15000){current()==text}}catch(error:Throwable){val actual=current();throw AssertionError("Body mismatch: expected length ${text.length}, actual ${actual?.length}, expected digest ${TextEdits.digest(text)}, actual ${actual?.let(TextEdits::digest)}",error)}
    }
    private fun recreate(){lateinit var previous:MainActivity;rule.runOnUiThread {previous=rule.activity;previous.recreate()};rule.waitUntil(30000){var ready=false;rule.runOnUiThread {ready=androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).any {it is MainActivity && it!==previous}};ready}}
    private fun snapshot()=runBlocking(Dispatchers.IO){deps.repository().snapshot()}
    private fun keptDrafts()=runBlocking(Dispatchers.IO){deps.noteEditors().store.list().drafts}
    @Test fun undoRedoRecreationKeepAndResumeUseTheSamePrivateJournal(){
        open();input("Markdown content","Unfinished नमस्ते 😀")
        click("Undo");body("Original body");click("Redo");body("Unfinished नमस्ते 😀")
        recreate();waitText("Markdown content");body("Unfinished नमस्ते 😀")
        click("Cancel");waitText("Leave editor?");healthy();PhaseSixScreenshots.capture("phase6-note-draft-leave.png");click("Keep draft")
        waitText("Record reading");assertEquals("Original body",snapshot().notes.single().markdown)
        click("Back");click("Back");click("Settings");click("Saved drafts");click("Resume Cell notes")
        waitText("Markdown content");body("Unfinished नमस्ते 😀");healthy();PhaseSixScreenshots.capture("phase6-note-draft-editor.png")
        click("Save");rule.waitUntil(30000){snapshot().notes.single().markdown=="Unfinished नमस्ते 😀"};waitText("Saved drafts")
        assertTrue(keptDrafts().isEmpty());assertEquals(1,snapshot().workspace.editorSaves.size)
    }
    @Test fun concurrentCanonicalChangesArePreservedWhenSavingACopy(){
        open();input("Markdown content","Private work")
        runBlocking(Dispatchers.IO){deps.content().save(snapshot().notes.single().copy(markdown="External saved update"),2000)}
        click("Save");waitText("Saved note changed or was removed. Your draft is kept; save a copy or review the saved version.")
        body("Private work");assertEquals("External saved update",snapshot().notes.single().markdown)
        click("Save a copy");input("Copy title","Recovered copy");click("Save draft copy");waitText("Record reading")
        val pack=snapshot();assertEquals(2,pack.notes.size);assertEquals("External saved update",pack.notes.single {it.id=="draft-ui-note"}.markdown);assertEquals("Private work",pack.notes.single {it.title=="Recovered copy"}.markdown);assertTrue(keptDrafts().isEmpty())
    }
    @Test fun saveCompletesOnceInTheNewActivityWhileRoomWriterIsBusy(){
        open();input("Markdown content","Committed after rotation")
        val acquired=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>();val scope=CoroutineScope(Dispatchers.IO+SupervisorJob())
        val blocker=scope.launch {deps.database().withTransaction {acquired.complete(Unit);release.await()}}
        runBlocking {withTimeout(10000){acquired.await()}}
        try {
            click("Save");recreate();waitText("Saving…");rule.onNodeWithText("Saving…").assertIsNotEnabled()
            release.complete(Unit);waitText("Record reading");val pack=snapshot();assertEquals("Committed after rotation",pack.notes.single().markdown);assertEquals(1,pack.workspace.editorSaves.size);assertTrue(keptDrafts().isEmpty())
        }finally{release.complete(Unit);runBlocking {blocker.join()};scope.cancel()}
    }
    @Test fun oversizedPasteRetainsItsTailWithoutPuttingTheDocumentInSavedState(){
        lateinit var registry:SaveableStateRegistry
        rule.runOnUiThread {val vm=ViewModelProvider(rule.activity)[AppViewModel::class.java];rule.activity.setContent {val current=LocalSaveableStateRegistry.current;SideEffect {registry=requireNotNull(current)};StudyApp(vm)}}
        open();val tail="UNIQUE-TAIL-नमस्ते-😀";val text="x".repeat(80000)+tail;input("Markdown content",text);body(text)
        rule.waitUntil(30000){keptDrafts().single().draft.text.current.contains(tail)}
        var size=0;rule.runOnUiThread {val saved=registry.performSave();val parcel=Parcel.obtain();try {parcel.writeMap(saved);size=parcel.dataSize()}finally {parcel.recycle()}}
        assertTrue("Large document leaked into Android saved state: $size bytes",size<32768)
        click("Save");waitText("Notes support up to 80,000 characters");assertEquals("Original body",snapshot().notes.single().markdown);body(text)
        click("Preview");waitText("Preview is available after reducing the note to 80,000 characters. Your draft text is kept.")
        click("Cancel");click("Keep draft");waitText("Record reading");assertTrue(keptDrafts().single().draft.text.current.contains(tail))
    }
    @Test fun typingTagSeparatorsSurvivesRecreationAndSavesBothTags(){
        open();click("Chapter & tags");input("Tags (comma separated)","Biology, ")
        rule.onNode(hasText("Tags (comma separated)") and hasSetTextAction()).assert(hasText("Biology, "))
        recreate();waitText("Tags (comma separated)");rule.onNode(hasText("Tags (comma separated)") and hasSetTextAction()).assert(hasText("Biology, "))
        input("Tags (comma separated)","Biology, Chemistry, ");click("Save");waitText("Record reading")
        assertEquals(listOf("Biology","Chemistry"),snapshot().notes.single().tags)
    }
}
