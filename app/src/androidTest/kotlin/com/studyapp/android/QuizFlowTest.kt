package com.studyapp.android

import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.data.StudyDatabase
import com.studyapp.android.data.StudyRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class QuizFlowTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>(ComposeUiTestConfig())
    @Before fun clean() {
        val deps = EntryPointAccessors.fromApplication(ApplicationProvider.getApplicationContext(), TestDependencies::class.java)
        runBlocking(kotlinx.coroutines.Dispatchers.IO) { deps.database().clearAllTables();EntryPointAccessors.fromApplication(ApplicationProvider.getApplicationContext(),com.studyapp.android.core.ReminderDependencies::class.java).settings().update {com.studyapp.engine.Preferences(onboardingComplete=true)} }
        rule.runOnIdle {
            rule.activity.currentFocus?.clearFocus()
            androidx.core.view.WindowCompat.getInsetsController(rule.activity.window, rule.activity.window.decorView).hide(androidx.core.view.WindowInsetsCompat.Type.ime())
        }
        waitFor("Try a sample quiz")
    }
    private fun waitFor(text: String) {
        try { rule.waitUntil(15000) { if(rule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty())runCatching {rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(text))};rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() } }
        catch (error: Throwable) {
            System.err.println("WAITING FOR: $text\n" + rule.onRoot(useUnmergedTree = true).printToString())
            val deps = EntryPointAccessors.fromApplication(ApplicationProvider.getApplicationContext(), TestDependencies::class.java)
            runBlocking { System.err.println("SAVED ATTEMPTS: " + deps.repository().snapshot().attempts) }
            throw error
        }
    }
    @Test fun sampleQuizCompletesAndHistoricalReviewIsReadable() {
        rule.onNodeWithText("Try a sample quiz").performScrollTo().assertIsDisplayed().performClick()
        waitFor("A little curiosity")
        rule.onNodeWithText("A little curiosity").performClick()
        waitFor("Everyday science")
        rule.onNodeWithText("Everyday science").performClick()
        waitFor("Start quiz")
        rule.onNodeWithText("Start quiz").performScrollTo().performClick()
        waitFor("Mars")
        rule.onNodeWithText("Mars").performClick()
        rule.waitForIdle()
        rule.activityRule.scenario.recreate()
        waitFor("Mars")
        rule.onNodeWithText("Mars").assertExists()
        rule.onNodeWithText("Next").performSemanticsAction(SemanticsActions.OnClick) { it() }
        waitFor("Solar")
        rule.onNodeWithText("Solar").performClick(); rule.waitForIdle()
        rule.onNodeWithText("Wind").performClick(); rule.waitForIdle()
        rule.onNodeWithText("Next").performSemanticsAction(SemanticsActions.OnClick) { it() }
        waitFor("False")
        rule.onNodeWithText("False").performClick()
        rule.waitUntil(5000) { rule.onAllNodes(isSelected() and hasText("False")).fetchSemanticsNodes().isNotEmpty() }
        rule.mainClock.advanceTimeBy(300)
        rule.waitForIdle()
        rule.onNodeWithText("Finish quiz").assertIsDisplayed().performSemanticsAction(SemanticsActions.OnClick) { it() }
        waitFor("Confirm")
        Thread.sleep(1500) // Timer recompositions must not dismiss a pending submission.
        rule.onNodeWithText("Confirm").assertExists().performSemanticsAction(SemanticsActions.OnClick) { it() }
        waitFor("Quiz complete")
        rule.onNodeWithText("3 / 3 points").assertExists()
        rule.onNodeWithText("Answer review").performScrollTo().assertExists()
    }
    @Test fun incorrectAttemptCanRetryOnlyItsIncorrectQuestions() {
        val deps = EntryPointAccessors.fromApplication(ApplicationProvider.getApplicationContext(), TestDependencies::class.java)
        val subject = com.studyapp.engine.Subject(name = "Retry subject")
        val quiz = com.studyapp.engine.Quiz(subjectId = subject.id, title = "Retry practice", questions = listOf(
            com.studyapp.engine.Question(prompt = "Pick A", options = listOf(com.studyapp.engine.Option("a", "A"), com.studyapp.engine.Option("b", "B")), correctIds = setOf("a"))))
        runBlocking { deps.repository().save(subject); deps.repository().save(quiz) }
        waitFor("Retry subject"); rule.onNodeWithText("Retry subject").performClick()
        waitFor("Retry practice"); rule.onNodeWithText("Retry practice").performClick()
        waitFor("Start quiz"); rule.onNodeWithText("Start quiz").performScrollTo().performClick()
        waitFor("B"); rule.onNodeWithText("B").performClick()
        rule.waitUntil(5000) { rule.onAllNodes(isSelected() and hasText("B")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Finish quiz").performSemanticsAction(SemanticsActions.OnClick) { it() }
        waitFor("Confirm"); rule.onNodeWithText("Confirm").performSemanticsAction(SemanticsActions.OnClick) { it() }
        waitFor("Retry incorrect & skipped")
        rule.onNodeWithText("Retry incorrect & skipped").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        waitFor("Question 1 / 1")
        rule.onNodeWithText("A").performClick()
        rule.waitUntil(5000) { rule.onAllNodes(isSelected() and hasText("A")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Finish quiz").performSemanticsAction(SemanticsActions.OnClick) { it() }
        waitFor("Confirm"); rule.onNodeWithText("Confirm").performSemanticsAction(SemanticsActions.OnClick) { it() }
        waitFor("1 / 1 points")
    }
    @Test fun authoringCreatesSubjectQuizAndQuestion() {
        rule.onNodeWithText("New subject").performClick()
        rule.onNodeWithText("Name").performTextInput("Biology")
        rule.onNodeWithText("Save").performClick()
        waitFor("Biology"); rule.onNodeWithText("Biology").performClick()
        waitFor("New quiz"); rule.onNodeWithText("New quiz").performClick()
        rule.onNodeWithText("Name").performTextInput("Cells")
        rule.onNodeWithText("Save").performClick()
        waitFor("Add question"); rule.onNodeWithText("Add question").performScrollTo().performClick()
        waitFor("Question")
        rule.onNode(hasSetTextAction() and hasText("Question")).performTextInput("What stores genetic information?")
        rule.onNodeWithText("Option 1").performScrollTo().performTextInput("DNA")
        rule.onNodeWithText("Option 2").performScrollTo().performTextInput("Water")
        rule.onNodeWithContentDescription("Mark option 1 correct").performScrollTo().performClick()
        rule.onNodeWithText("Save question").performScrollTo().performClick()
        rule.waitUntil(30000) { rule.onAllNodesWithText("Start quiz").fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText("What stores genetic information?"))
        waitFor("What stores genetic information?")
        rule.onNodeWithText("Start quiz").performScrollTo().performClick()
        waitFor("DNA"); rule.onNodeWithText("DNA").performClick()
        rule.onNodeWithText("Finish quiz").performClick(); waitFor("Confirm")
        rule.onNodeWithText("Confirm").performClick(); waitFor("Quiz complete")
        rule.onNodeWithText("1 / 1 points").assertExists()
    }
}
