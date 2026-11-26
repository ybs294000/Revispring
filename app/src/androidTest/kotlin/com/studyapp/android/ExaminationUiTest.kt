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
    @Before fun setup(): Unit = runBlocking(Dispatchers.IO) {deps.database().clearAllTables();deps.repository().save(Subject("exam-subject","Exam science"))}
    private fun show(matcher: SemanticsMatcher) {
        if(rule.onAllNodes(matcher).fetchSemanticsNodes().isEmpty())rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(matcher)
    }
    private fun click(label: String) {val matcher=hasText(label) and hasClickAction();show(matcher);rule.onNode(matcher).performClick()}

    @Test fun examSyllabusSurvivesRecreationAndAddsReviewedProposalWithoutDuplicates() {
        rule.waitUntil(30000){rule.onAllNodesWithText("Exam science").fetchSemanticsNodes().isNotEmpty()}
        click("Settings");click("Exams & syllabus");click("New exam")
        rule.onNodeWithText("Exam title").performTextReplacement("Cell biology final")
        rule.onNodeWithText("Exam date (YYYY-MM-DD)").performTextReplacement(LocalDate.now().plusDays(7).toString())
        rule.onNodeWithText("Add syllabus topic").performScrollTo().performClick();rule.onNodeWithText("Topic 1").performScrollTo().performTextReplacement("Cell transport")
        rule.onNodeWithText("Estimated minutes").performScrollTo().performTextReplacement("120")
        rule.activityRule.scenario.recreate();rule.waitUntil(30000){rule.onAllNodesWithText("Cell biology final").fetchSemanticsNodes().isNotEmpty()}
        click("Save exam");rule.waitUntil(30000){rule.onAllNodesWithText("Exam title").fetchSemanticsNodes().isEmpty()}
        assertEquals(120,runBlocking {deps.repository().snapshot().workspace.examinations.single().topics.single().estimatedMinutes})
        rule.waitUntil(30000){rule.onAllNodesWithText("Exam saved").fetchSemanticsNodes().isEmpty()}
        rule.waitForIdle();PhaseSixScreenshots.capture("phase6-exams-sky.png");click("Build study plan");rule.onNodeWithText("Generate proposal").performScrollTo().performClick()
        rule.onNodeWithText("2 new tasks · 120 minutes planned · 0 minutes do not fit").assertExists()
        click("Add proposed tasks");rule.waitUntil(30000){runBlocking {deps.repository().snapshot().plans.sumOf {it.tasks.size}==2}}
        rule.waitUntil(30000){rule.onAllNodesWithText("Minutes available per day (1–480)").fetchSemanticsNodes().isEmpty()}
        val saved=runBlocking {deps.repository().snapshot().plans};assertEquals(120,saved.sumOf {it.tasks.sumOf {task->task.minutes}})
        click("Build study plan");rule.onNodeWithText("Generate proposal").performScrollTo().performClick()
        rule.onNodeWithText("0 new tasks · 0 minutes planned · 0 minutes do not fit").assertExists()
        rule.onNodeWithText("Add proposed tasks").assertIsNotEnabled()
    }
}
