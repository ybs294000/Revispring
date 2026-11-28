package com.studyapp.android

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.semantics.SemanticsActions
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.core.ReminderDependencies
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.*
import kotlin.time.Duration.Companion.minutes
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class StudyWorkspaceFlowTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>(ComposeUiTestConfig(testTimeout=3.minutes))
    private val deps get() = EntryPointAccessors.fromApplication(ApplicationProvider.getApplicationContext(), TestDependencies::class.java)
    private val reminderDeps get() = EntryPointAccessors.fromApplication(ApplicationProvider.getApplicationContext(), ReminderDependencies::class.java)
    private val subject = Subject("study-subject", "Biology")
    @Before fun setup() {
        runBlocking(Dispatchers.IO) { deps.noteEditors().resetForTests();deps.database().clearAllTables(); reminderDeps.settings().update { Preferences() }; deps.repository().save(subject) }
        waitFor("Biology")
        rule.runOnIdle { rule.activity.currentFocus?.clearFocus(); androidx.core.view.WindowCompat.getInsetsController(rule.activity.window, rule.activity.window.decorView).hide(androidx.core.view.WindowInsetsCompat.Type.ime()) }
    }
    private fun waitFor(text: String) { rule.waitUntil(15000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() } }
    private fun click(text: String) { rule.waitUntil(15000) { rule.onAllNodes(hasText(text) and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }; rule.onNode(hasText(text) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick) { it() } }
    private fun input(label: String, text: String) {
        rule.waitUntil(15000){rule.onAllNodes(hasSetTextAction() and hasText(label) and isEnabled()).fetchSemanticsNodes().isNotEmpty()}
        val node = rule.onNode(hasSetTextAction() and hasText(label))
        if (label != "Name" && label != "Session goal (optional)") node.performScrollTo()
        node.performTextInput(text)
    }
    private fun subject() { click("Biology") }
    @Test fun flashcardAuthoringRevealRestorationAndScheduledRating() {
        subject(); click("Flashcards"); click("New deck"); input("Name", "Cells"); click("Save")
        click("Add card"); input("Front", "Where is DNA stored?"); input("Back", "Cell nucleus")
        rule.onNode(hasText("Save") and hasClickAction()).performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        waitFor("Add card"); click("Review due"); click("Reveal answer"); waitFor("Cell nucleus")
        rule.activityRule.scenario.recreate(); waitFor("Cell nucleus")
        rule.onNode(hasText("Good · 1 day(s)") and hasClickAction()).performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        waitFor("Session complete")
        val pack = runBlocking { deps.repository().snapshot() }
        assertEquals(1, pack.learningEvents.size); assertEquals("Cell nucleus", pack.learningEvents.single().snapshot.answer)
        assertTrue(pack.learningStates.single().dueAt > System.currentTimeMillis())
    }
    @Test fun markdownNoteReadingAndGeneratedRevisionSheet() {
        subject(); click("Notes"); click("New note"); input("Title", "Cell notes"); input("Markdown content", "# Cell\n\n**DNA** stores instructions.")
        rule.onNode(hasText("Save") and hasClickAction()).performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        rule.waitUntil(15000) { runBlocking { deps.repository().snapshot().notes.any { it.title == "Cell notes" } } }
        waitFor("New note")
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Cell notes"))
        click("Cell notes"); waitFor("DNA stores instructions.")
        rule.onNodeWithText("Record reading").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        waitFor("Reading recorded"); click("Back"); click("Revision sheets"); click("Generate from content"); click("Generate")
        waitFor("Markdown content")
        rule.onNode(hasSetTextAction() and hasText("Markdown content")).assert(hasText("DNA", substring = true))
        rule.onNode(hasText("Save") and hasClickAction()).performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        waitFor("Revision · Biology")
        val p = runBlocking { deps.repository().snapshot() }; assertEquals(2, p.notes.size)
        assertTrue(p.notes.single { it.sheet }.markdown.contains("DNA")); assertEquals(1, p.learningEvents.size)
    }
    @Test fun qaRecallKeywordGuidanceAndHistoricalResponse() {
        val bank = QaBank("qa-bank", subject.id, title = "Bio recall", questions = listOf(RecallQuestion("qa-prompt", "What powers a cell?", "ATP transfers energy.", KeywordPolicy(listOf("ATP"), listOf("energy")))))
        runBlocking { deps.content().save(bank) }
        subject(); click("Q&A"); click("Bio recall"); click("Practice all")
        waitFor("Your recall (optional)"); input("Your recall (optional)", "ATP supplies energy")
        click("Reveal answer"); waitFor("Keyword guidance · 100% coverage")
        rule.onNodeWithText("Good · practice").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        waitFor("Session complete"); click("Back to collection"); click("Back"); click("Back"); click("History"); click("Reviews"); click("Bio recall")
        waitFor("Review snapshot"); rule.onNodeWithText("ATP supplies energy").assertExists()
        runBlocking { deps.content().save(bank.copy(questions = bank.questions.map { it.copy(answer = "Changed answer") })) }
        rule.onNodeWithText("ATP transfers energy.").assertExists()
    }
    @Test fun qaAuthoringPersistsOptionalKeywordPolicy() {
        subject(); click("Q&A"); click("New Q&A bank"); input("Name", "Cell recall"); click("Save")
        click("Add prompt"); input("Recall question", "How is energy transferred?"); input("Model answer", "ATP transfers energy.")
        rule.onNodeWithText("Optional keyword guidance").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        input("Required keywords (one per line)", "ATP"); input("Supporting keywords (one per line)", "energy")
        rule.onNode(hasText("Save") and hasClickAction()).performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        waitFor("Add prompt")
        val question = runBlocking { deps.repository().snapshot().qaBanks.single().questions.single() }
        assertEquals("How is energy transferred?", question.prompt)
        assertEquals(KeywordPolicy(listOf("ATP"), listOf("energy")), question.keywords)
    }
    @Test fun focusPauseRecreateReflectionAndNextDayPlan() {
        click("Today"); click("Start study session")
        input("Session goal (optional)", "Read cells")
        rule.onNode(hasSetTextAction() and hasText("Minutes (0 = stopwatch, up to 480)")).performTextReplacement("0")
        click("Start"); waitFor("Time to focus"); click("Pause"); waitFor("Resume")
        rule.activityRule.scenario.recreate(); waitFor("Resume"); click("Resume"); click("Finish session"); click("Confirm"); waitFor("Session complete")
        input("What worked?", "Practice helped"); input("Next step", "Review ATP")
        rule.onNodeWithText("Save & plan next step").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        waitFor("Your study plan")
        rule.waitUntil(10000) { runBlocking { deps.repository().snapshot().plans.any { it.tasks.any { task -> task.title == "Review ATP" } } } }
        rule.onNodeWithContentDescription("Mark Review ATP complete").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        rule.waitUntil(10000) { runBlocking { deps.repository().snapshot().plans.single().tasks.single().done } }
        val pack = runBlocking { deps.repository().snapshot() }
        assertNotNull(pack.sessions.single().finishedAt); assertEquals("Practice helped", pack.sessions.single().reflection!!.worked)
    }
    @Test fun contentToggleChangesUnifiedQueueWithoutDeletingProgress() {
        runBlocking {
            deps.content().save(Deck("deck", subject.id, title = "Cards", cards = listOf(Flashcard("card", "Card prompt", "Card answer"))), 1000)
            val q = Quiz(id = "quiz", subjectId = subject.id, title = "Quiz", questions = listOf(Question(id = "question", prompt = "Quiz prompt", options = listOf(Option("a","A"),Option("b","B")), correctIds = setOf("a"))))
            deps.repository().save(q); deps.repository().scheduleQuiz(q.id, 2000)
        }
        click("Review"); waitFor("Card prompt")
        click("Settings")
        rule.onNodeWithContentDescription("Flashcard revision").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        click("Review"); waitFor("Quiz prompt")
        assertEquals(1, runBlocking { deps.repository().snapshot().learningStates.size })
    }
}
