package com.studyapp.android

import android.os.Parcel
import androidx.activity.compose.setContent
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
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

@RunWith(AndroidJUnit4::class) class QaDraftUiTest {
    @get:Rule val rule=createAndroidComposeRule<MainActivity>(ComposeUiTestConfig(testTimeout=3.minutes))
    private val deps get()=EntryPointAccessors.fromApplication(ApplicationProvider.getApplicationContext(),TestDependencies::class.java)
    private val original=RecallQuestion("qa-ui-q","What transfers energy?","ATP transfers energy.",KeywordPolicy(listOf("ATP"),listOf("energy"),60))
    private val bank=QaBank("qa-ui-bank","qa-ui-subject",title="Cell recall",questions=listOf(original))
    @Before fun setup()=runBlocking(Dispatchers.IO){
        deps.editors().resetForTests();deps.database().clearAllTables()
        EntryPointAccessors.fromApplication(ApplicationProvider.getApplicationContext(),ReminderDependencies::class.java).settings().update {Preferences()}
        deps.repository().save(Subject("qa-ui-subject","Biology"));deps.content().save(bank,100)
        deps.content().save(QaBank("qa-ui-dest","qa-ui-subject",title="Rescue bank"),100)
    }
    @After fun cleanup()=runBlocking {deps.editors().resetForTests()}
    private fun waitText(text:String){rule.waitUntil(30000){if(rule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty())runCatching {rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(text))};rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()}}
    private fun healthy(){val root=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.rootInActiveWindow;assertTrue("System error dialog blocks app",root?.findAccessibilityNodeInfosByViewId("android:id/aerr_wait").isNullOrEmpty())}
    private fun click(text:String){healthy();waitText(text);val m=hasText(text) and hasClickAction() and !hasSetTextAction();runCatching {rule.onNode(m).performScrollTo()};rule.onNode(m).performSemanticsAction(SemanticsActions.OnClick){it()}}
    private fun input(label:String,text:String){waitText(label);rule.waitUntil(15000){rule.onAllNodes(hasText(label) and hasSetTextAction() and isEnabled()).fetchSemanticsNodes().isNotEmpty()};rule.onNode(hasText(label) and hasSetTextAction()).performScrollTo().performTextReplacement(text)}
    private fun field(label:String,text:String){rule.waitUntil(15000){rule.onAllNodes(hasText(label) and hasSetTextAction()).fetchSemanticsNodes().singleOrNull()?.config?.getOrNull(SemanticsProperties.EditableText)?.text==text}}
    private fun open(){waitText("Biology");click("Biology");click("Q&A");click("Cell recall");click("Edit");waitText("Recall question")}
    private fun recreate(){lateinit var previous:MainActivity;rule.runOnUiThread {previous=rule.activity;previous.recreate()};rule.waitUntil(30000){var ready=false;rule.runOnUiThread {ready=androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).any {it is MainActivity && it!==previous}};ready}}
    private fun snapshot()=runBlocking(Dispatchers.IO){deps.repository().snapshot()}
    private fun drafts()=runBlocking(Dispatchers.IO){deps.editors().store.list().drafts}
    @Test fun incompleteNumbersAndKeywordsSurviveRecreationKeepResumeAndUndo(){
        open();click("Optional keyword guidance");input("Coverage threshold (0–100)","-");input("Required keywords (one per line)","ATP\n\n");input("Model answer","Unfinished नमस्ते 😀")
        recreate();waitText("Coverage threshold (0–100)");field("Coverage threshold (0–100)","-");field("Required keywords (one per line)","ATP\n\n");field("Model answer","Unfinished नमस्ते 😀")
        click("Cancel");click("Keep draft");waitText("Add prompt");assertEquals(original,snapshot().qaBanks.single {it.id==bank.id}.questions.single())
        click("Back");click("Back");click("Settings");click("Saved drafts");click("Resume What transfers energy?")
        waitText("Recall question");click("Optional keyword guidance");field("Coverage threshold (0–100)","-")
        click("Undo");field("Model answer",original.answer);click("Redo");field("Model answer","Unfinished नमस्ते 😀")
        input("Coverage threshold (0–100)","75");click("Save");waitText("Saved drafts")
        val q=snapshot().qaBanks.single {it.id==bank.id}.questions.single();assertEquals(75,q.keywords.threshold);assertEquals("Unfinished नमस्ते 😀",q.answer);assertTrue(drafts().isEmpty())
    }
    @Test fun conflictCopyDestinationSurvivesRecreationAndPreservesBothVersions(){
        open();input("Model answer","Private answer")
        runBlocking(Dispatchers.IO){deps.content().save(bank.copy(questions=listOf(original.copy(answer="External saved answer"))),200)}
        click("Save");waitText("Saved prompt changed or was removed. Your draft is kept; save a copy or review the saved version.")
        click("Save a copy");click("Rescue bank · Biology");recreate();waitText("Save prompt as a copy");rule.onNodeWithText("Rescue bank · Biology").assertIsSelected()
        healthy();PhaseSixScreenshots.capture("phase6-qa-draft-copy.png");click("Save prompt copy");waitText("Add prompt");waitText("Rescue bank")
        val p=snapshot();assertEquals("External saved answer",p.qaBanks.single {it.id==bank.id}.questions.single().answer);assertEquals("Private answer",p.qaBanks.single {it.id=="qa-ui-dest"}.questions.single().answer);assertTrue(drafts().isEmpty())
    }
    @Test fun savingDuringActivityRecreationCompletesOnePromptTransaction(){
        open();input("Model answer","Saved in the new activity")
        val acquired=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>();val scope=CoroutineScope(Dispatchers.IO+SupervisorJob())
        val blocker=scope.launch {deps.database().withTransaction {acquired.complete(Unit);release.await()}}
        runBlocking {withTimeout(10000){acquired.await()}}
        try {click("Save");recreate();waitText("Saving…");rule.onNodeWithText("Saving…").assertIsNotEnabled();release.complete(Unit);waitText("Add prompt")
            val p=snapshot();assertEquals("Saved in the new activity",p.qaBanks.single {it.id==bank.id}.questions.single().answer);assertEquals(1,p.workspace.editorSaves.size);assertTrue(drafts().isEmpty())
        }finally{release.complete(Unit);runBlocking {blocker.join()};scope.cancel()}
    }
    @Test fun maximumRawFormStaysOutOfBinderAndInvalidThresholdCannotAlterTheLibrary(){
        lateinit var registry:SaveableStateRegistry
        rule.runOnUiThread {val vm=ViewModelProvider(rule.activity)[AppViewModel::class.java];rule.activity.setContent {val current=LocalSaveableStateRegistry.current;SideEffect {registry=requireNotNull(current)};StudyApp(vm)}}
        open();val prompt="p".repeat(19990)+" नमस्ते";val answer="a".repeat(39950)+" UNIQUE-QA-TAIL-😀"
        input("Recall question",prompt);input("Model answer",answer);click("Optional keyword guidance");input("Required keywords (one per line)","ATP\n\n");input("Coverage threshold (0–100)","-")
        rule.waitUntil(30000){drafts().single().draft.text.current.contains("UNIQUE-QA-TAIL")}
        var size=0;rule.runOnUiThread {val out=Parcel.obtain();try {out.writeMap(registry.performSave());size=out.dataSize()}finally {out.recycle()}}
        assertTrue("Large Q&A form leaked into Android saved state: $size bytes",size<32768)
        click("Save");waitText("Enter a whole-number coverage threshold from 0 to 100");field("Model answer",answer);field("Coverage threshold (0–100)","-")
        assertEquals(original,snapshot().qaBanks.single {it.id==bank.id}.questions.single());healthy();PhaseSixScreenshots.capture("phase6-qa-draft-fields.png")
        click("Cancel");click("Keep draft");waitText("Add prompt");assertTrue(drafts().single().draft.text.current.contains("UNIQUE-QA-TAIL"))
    }
}
