package com.studyapp.android

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class) class ExaminationUiTest {
    @get:Rule val rule=createAndroidComposeRule<MainActivity>()
    private val deps get()=EntryPointAccessors.fromApplication(ApplicationProvider.getApplicationContext<Context>(),TestDependencies::class.java)
    @Before fun setup(): Unit = runBlocking(Dispatchers.IO) {
        deps.database().clearAllTables()
        val context=ApplicationProvider.getApplicationContext<Context>()
        EntryPointAccessors.fromApplication(context,com.studyapp.android.core.ReminderDependencies::class.java).settings().update {Preferences(onboardingComplete=true)}
        deps.repository().save(Subject("exam-subject","Exam science"))
    }
    private fun show(matcher: SemanticsMatcher) {rule.waitUntil(30000){
        if(rule.onAllNodes(matcher).fetchSemanticsNodes().isEmpty())runCatching {rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(matcher)}
        rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
    }}
    private fun reach(matcher: SemanticsMatcher){
        rule.runOnUiThread {androidx.core.view.WindowCompat.getInsetsController(rule.activity.window,rule.activity.window.decorView).hide(androidx.core.view.WindowInsetsCompat.Type.ime())}
        show(matcher)
        rule.waitUntil(30000){runCatching {
            if(runCatching {rule.onNode(matcher).assertIsDisplayed()}.isFailure)runCatching {rule.onNode(matcher).performScrollTo()}
            rule.onNode(matcher).assertIsDisplayed()
        }.isSuccess}
    }
    private fun click(label: String) {val matcher=hasText(label) and hasClickAction() and !hasSetTextAction();reach(matcher);rule.onNode(matcher).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick){it()}}
    private fun input(label:String,value:String){val matcher=hasText(label) and hasSetTextAction();reach(matcher);rule.onNode(matcher).performTextReplacement(value)}

    @Test fun examSyllabusSurvivesRecreationAndAddsReviewedProposalWithoutDuplicates() {
        rule.waitUntil(30000){rule.onAllNodesWithText("Exam science").fetchSemanticsNodes().isNotEmpty()}
        click("Settings");click("Exams & syllabus");click("New exam")
        input("Exam title","Cell biology final")
        input("Exam date (YYYY-MM-DD)",LocalDate.now().plusDays(7).toString())
        click("Add syllabus topic");input("Topic 1","Cell transport")
        input("Estimated minutes","120")
        rule.activityRule.scenario.recreate();rule.waitUntil(30000){rule.onAllNodesWithText("Cell biology final").fetchSemanticsNodes().isNotEmpty()}
        click("Save exam");rule.waitUntil(30000){rule.onAllNodesWithText("Exam title").fetchSemanticsNodes().isEmpty()}
        assertEquals(120,runBlocking {deps.repository().snapshot().workspace.examinations.single().topics.single().estimatedMinutes})
        rule.waitUntil(30000){rule.onAllNodesWithText("Exam saved").fetchSemanticsNodes().isEmpty()}
        rule.waitForIdle();PhaseSixScreenshots.capture("phase6-exams-sky.png");click("Build study plan");click("Generate proposal")
        show(hasText("2 new tasks · 120 minutes planned · 0 minutes do not fit"));rule.onNodeWithText("2 new tasks · 120 minutes planned · 0 minutes do not fit").assertExists()
        click("Add proposed tasks");rule.waitUntil(30000){runBlocking {deps.repository().snapshot().plans.sumOf {it.tasks.size}==2}}
        rule.waitUntil(30000){rule.onAllNodesWithText("Minutes available per day (1–480)").fetchSemanticsNodes().isEmpty()}
        val saved=runBlocking {deps.repository().snapshot().plans};assertEquals(120,saved.sumOf {it.tasks.sumOf {task->task.minutes}})
        click("Build study plan");click("Generate proposal")
        show(hasText("0 new tasks · 0 minutes planned · 0 minutes do not fit"));rule.onNodeWithText("0 new tasks · 0 minutes planned · 0 minutes do not fit").assertExists()
        rule.onNodeWithText("Add proposed tasks").assertIsNotEnabled()
    }
}
