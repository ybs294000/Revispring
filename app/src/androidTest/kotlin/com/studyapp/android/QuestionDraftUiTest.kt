package com.studyapp.android

import android.os.Parcel
import androidx.activity.compose.setContent
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.ui.semantics.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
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

@RunWith(AndroidJUnit4::class) class QuestionDraftUiTest {
    @get:Rule val rule=createAndroidComposeRule<MainActivity>(ComposeUiTestConfig(testTimeout=3.minutes))
    private val deps get()=EntryPointAccessors.fromApplication(ApplicationProvider.getApplicationContext(),TestDependencies::class.java)
    private val original=Question("question-ui","Explain ATP",QuestionType.DESCRIPTIVE,descriptive=DescriptiveSpec("ATP transfers energy.",listOf("Describe the mechanism")))
    private val quiz=Quiz("question-ui-quiz","question-ui-subject",title="Cells",questions=listOf(original),config=QuizConfig(marking=Marking(2500,-500,250)))
    @Before fun setup()=runBlocking(Dispatchers.IO){
        deps.editors().resetForTests();deps.database().clearAllTables()
        EntryPointAccessors.fromApplication(ApplicationProvider.getApplicationContext(),ReminderDependencies::class.java).settings().update {Preferences()}
        deps.repository().save(Subject("question-ui-subject","Biology"));deps.repository().save(quiz,100);deps.repository().save(quiz.copy(id="question-ui-dest",title="Rescue quiz",questions=emptyList()),100)
    }
    @After fun cleanup()=runBlocking {deps.editors().resetForTests()}
    private fun waitText(text:String){rule.waitUntil(30000){if(rule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty())runCatching {rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(text))};rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()}}
    private fun healthy(){val root=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.rootInActiveWindow;assertTrue("System error dialog blocks app",root?.findAccessibilityNodeInfosByViewId("android:id/aerr_wait").isNullOrEmpty())}
    private fun click(text:String){healthy();waitText(text);val m=hasText(text) and hasClickAction() and !hasSetTextAction();runCatching {rule.onNode(m).performScrollTo()};rule.onNode(m).performSemanticsAction(SemanticsActions.OnClick){it()}}
    private fun input(label:String,text:String){waitText(label);val m=hasText(label) and hasSetTextAction();rule.waitUntil(15000){rule.onAllNodes(m and isEnabled()).fetchSemanticsNodes().isNotEmpty()};rule.onNode(m).performScrollTo().performTextReplacement(text)}
    private fun field(label:String,text:String){rule.waitUntil(15000){rule.onAllNodes(hasText(label) and hasSetTextAction()).fetchSemanticsNodes().singleOrNull()?.config?.getOrNull(SemanticsProperties.EditableText)?.text==text}}
    private fun open(){waitText("Biology");click("Biology");click("Cells");click("Edit");waitText("Question")}
    private fun recreate(){lateinit var old:MainActivity;rule.runOnUiThread {old=rule.activity;old.recreate()};rule.waitUntil(30000){var ready=false;rule.runOnUiThread {ready=androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).any {it is MainActivity && it!==old}};ready}}
    private fun snapshot()=runBlocking(Dispatchers.IO){deps.repository().snapshot()}
    private fun drafts()=runBlocking(Dispatchers.IO){deps.editors().store.list().drafts}
    @Test fun rawMarkingTargetsAndRubricSurviveRecreationKeepResumeUndoAndCanonicalSave(){
        open();input("Minimum word target","-");input("Rubric (one criterion per line)","First\n\nSecond\n");input("Model answer","Unfinished नमस्ते 😀")
        rule.onNodeWithContentDescription("Override marking").performScrollTo().performSemanticsAction(SemanticsActions.OnClick){it()};input("Correct points","-")
        recreate();waitText("Correct points");field("Correct points","-");field("Minimum word target","-");field("Rubric (one criterion per line)","First\n\nSecond\n");field("Model answer","Unfinished नमस्ते 😀")
        click("Cancel");click("Keep draft");waitText("Add question");assertEquals(original,snapshot().quizzes.single {it.id==quiz.id}.questions.single())
        click("Back");click("Back");click("Settings");click("Saved drafts");click("Resume Explain ATP");waitText("Question")
        click("Undo");field("Correct points","2.5");click("Redo");field("Correct points","-");input("Correct points","2.5");input("Minimum word target","10");click("Save question");waitText("Saved drafts")
        val q=snapshot().quizzes.single {it.id==quiz.id}.questions.single();assertEquals(Marking(2500,-500,250),q.marking);assertEquals(10,q.descriptive!!.minimumWords);assertEquals(listOf("First","Second"),q.descriptive!!.rubric);assertEquals("Unfinished नमस्ते 😀",q.descriptive!!.modelAnswer);assertTrue(drafts().isEmpty())
    }
    @Test fun conflictCopySearchAndBlockedSaveCompleteInTheNewActivityOwner(){
        open();input("Model answer","Private explanation")
        runBlocking(Dispatchers.IO){deps.repository().save(quiz.copy(questions=listOf(original.copy(descriptive=original.descriptive!!.copy(modelAnswer="External explanation")))),200)}
        click("Save question");waitText("Saved question changed or was removed. Your draft is kept; save a copy or review the saved version.")
        click("Save a copy");input("Find quiz for copy","Rescue");click("Rescue quiz · Biology");recreate();waitText("Save question as a copy");field("Find quiz for copy","Rescue");rule.onNodeWithText("Rescue quiz · Biology").assertIsSelected()
        val acquired=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>();val scope=CoroutineScope(Dispatchers.IO+SupervisorJob())
        val blocker=scope.launch {deps.database().withTransaction {acquired.complete(Unit);release.await()}};runBlocking {withTimeout(10000){acquired.await()}}
        try {click("Save question copy");recreate();waitText("Saving…");rule.onNodeWithText("Saving…").assertIsNotEnabled();release.complete(Unit);waitText("Add question");waitText("Rescue quiz")
            val p=snapshot();assertEquals("External explanation",p.quizzes.single {it.id==quiz.id}.questions.single().descriptive!!.modelAnswer);assertEquals("Private explanation",p.quizzes.single {it.id=="question-ui-dest"}.questions.single().descriptive!!.modelAnswer);assertEquals(1,p.workspace.editorSaves.size);assertTrue(drafts().isEmpty())
        }finally{release.complete(Unit);runBlocking {blocker.join()};scope.cancel()}
    }
    @Test fun oversizedPromptKeepsItsUnicodeTailOutsideBinderAndCannotChangeSavedContent(){
        lateinit var registry:SaveableStateRegistry
        rule.runOnUiThread {val vm=ViewModelProvider(rule.activity)[AppViewModel::class.java];rule.activity.setContent {val current=LocalSaveableStateRegistry.current;SideEffect {registry=requireNotNull(current)};StudyApp(vm)}}
        open();val text="p".repeat(100001)+" QUESTION-TAIL-नमस्ते-😀";input("Question",text)
        rule.waitUntil(30000){drafts().single().draft.text.current.contains("QUESTION-TAIL")}
        var size=0;rule.runOnUiThread {val parcel=Parcel.obtain();try {parcel.writeMap(registry.performSave());size=parcel.dataSize()}finally {parcel.recycle()}}
        assertTrue("Question text leaked into saved state: $size bytes",size<32768)
        click("Save question");waitText("Question text too long");field("Question",text);assertEquals(original,snapshot().quizzes.single {it.id==quiz.id}.questions.single());healthy();PhaseSixScreenshots.capture("phase6-question-draft-raw.png")
        click("Cancel");click("Keep draft");waitText("Add question");assertTrue(drafts().single().draft.text.current.contains("QUESTION-TAIL"))
    }
}
