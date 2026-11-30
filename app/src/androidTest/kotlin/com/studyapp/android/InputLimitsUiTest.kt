package com.studyapp.android

import android.content.Context
import androidx.activity.compose.setContent
import androidx.compose.material3.*
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.core.ReminderDependencies
import com.studyapp.android.core.StudyTheme
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import kotlin.time.Duration.Companion.minutes

@RunWith(AndroidJUnit4::class) class InputLimitsUiTest {
    @get:Rule val rule=createAndroidComposeRule<MainActivity>(ComposeUiTestConfig(testTimeout=3.minutes))
    private val context get()=ApplicationProvider.getApplicationContext<Context>()
    private val deps get()=EntryPointAccessors.fromApplication(context,TestDependencies::class.java)
    private val settings get()=EntryPointAccessors.fromApplication(context,ReminderDependencies::class.java).settings()
    @Before fun reset()=runBlocking(Dispatchers.IO){
        deps.editors().resetForTests();deps.database().clearAllTables();settings.update {Preferences(onboardingComplete=true)}
        deps.repository().save(Subject("input-subject","Input science"))
        deps.repository().save(Quiz("input-quiz","input-subject",title="Input quiz",questions=listOf(Question("number","Three tenths",QuestionType.NUMERICAL,numerical=NumericalSpec("0.3")))))
    }
    private fun click(text:String){val match=hasText(text) and hasClickAction() and !hasSetTextAction();rule.waitUntil(30000){if(rule.onAllNodes(match).fetchSemanticsNodes().isEmpty())runCatching {rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(match)};rule.onAllNodes(match).fetchSemanticsNodes().isNotEmpty()};runCatching {rule.onNode(match).performScrollTo()};rule.onNode(match).performSemanticsAction(SemanticsActions.OnClick){it()}}
    private fun waitText(text:String){rule.waitUntil(30000){if(rule.onAllNodesWithText(text,substring=true,useUnmergedTree=true).fetchSemanticsNodes().isEmpty())runCatching {rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(text,substring=true))};rule.onAllNodesWithText(text,substring=true,useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()}}
    private fun input(label:String,text:String){val match=hasText(label) and hasSetTextAction();rule.waitUntil(30000){if(rule.onAllNodes(match).fetchSemanticsNodes().isEmpty())runCatching {rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(match)};rule.onAllNodes(match).fetchSemanticsNodes().isNotEmpty()};runCatching {rule.onNode(match).performScrollTo()};rule.onNode(match).assertIsDisplayed().performClick();rule.waitForIdle();rule.onNode(match).performSemanticsAction(SemanticsActions.SetText){it(androidx.compose.ui.text.AnnotatedString(text))}}
    private fun recreate(){val old=rule.activity;rule.runOnUiThread {old.recreate()};rule.waitUntil(30000){var ready=false;rule.runOnUiThread {ready=androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).any {it is MainActivity && it!==old}};ready}}
    @Test fun overlongNamesAreRejectedVisiblyAndARepairedNameSavesInFull(){
        waitText("Input science");click("New subject");input("Name","😀".repeat(151));waitText("Input exceeds 300 characters. Your previous text was kept.")
        rule.onNode(hasText("Save") and hasClickAction()).assertIsNotEnabled()
        input("Name","A complete नाम 😀");click("Save");waitText("A complete नाम 😀")
        assertEquals(setOf("Input science","A complete नाम 😀"),runBlocking(Dispatchers.IO){deps.repository().snapshot().subjects.map {it.name}.toSet()})
    }
    @Test fun oversizedNumericalPasteKeepsThePreviousAnswerAndRepairStillGradesCorrectly(){
        waitText("Input science");click("Input science");click("Input quiz");click("Start quiz");input("Numerical response","2")
        input("Numerical response","9".repeat(129));waitText("Input exceeds 128 characters. Your previous text was kept.")
        rule.onNode(hasText("Numerical response") and hasSetTextAction()).assert(hasText("2"))
        input("Numerical response","0.3");click("Finish quiz");click("Confirm")
        rule.waitUntil(30000){runBlocking(Dispatchers.IO){deps.repository().snapshot().attempts.singleOrNull()?.finishedAt!=null}}
        val attempt=runBlocking(Dispatchers.IO){deps.repository().snapshot().attempts.single()};assertEquals("0.3",attempt.answers.getValue("number").text);assertTrue(attempt.gradeSnapshots.getValue("number").correct)
    }
}
