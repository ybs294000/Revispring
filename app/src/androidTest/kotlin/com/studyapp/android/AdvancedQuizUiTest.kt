package com.studyapp.android

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.core.ReminderDependencies
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class AdvancedQuizUiTest {
    @get:Rule val rule=createAndroidComposeRule<MainActivity>()
    private val context get()=ApplicationProvider.getApplicationContext<Context>()
    private val deps get()=EntryPointAccessors.fromApplication(context,TestDependencies::class.java)
    @Before fun setup(): Unit = runBlocking(Dispatchers.IO) {
        deps.database().clearAllTables();EntryPointAccessors.fromApplication(context,ReminderDependencies::class.java).settings().update {Preferences(onboardingComplete=true)}
        deps.repository().save(Subject("subject","Assessment science"))
        val questions=listOf(
            Question("n","Calculate three tenths",QuestionType.NUMERICAL,numerical=NumericalSpec("0.3")),
            Question("f","Name the organelle",QuestionType.FILL_BLANKS,blanks=listOf(TextBlank("blank","Organelle",listOf("nucleus")))),
            Question("m","Match the sources",QuestionType.MATCHING,matching=MatchingSpec(listOf(Option("l1","A source"),Option("l2","B source")),listOf(Option("r1","One"),Option("r2","Two")),mapOf("l1" to "r1","l2" to "r2"))),
            Question("o","Arrange development",QuestionType.ORDERING,options=listOf(Option("third","Maturity"),Option("first","Germination"),Option("second","Growth")),correctOrder=listOf("first","second","third")),
            Question("d","Explain cell transport",QuestionType.DESCRIPTIVE,descriptive=DescriptiveSpec("Cell membranes regulate transport.",listOf("Describe membrane selectivity")),context=QuestionContext("case","Transport case","A cell is placed in a changing environment.",QuestionContextKind.CASE_STUDY)),
        )
        deps.repository().save(Quiz("quiz","subject",title="Advanced science",questions=questions))
    }
    private fun show(matcher: SemanticsMatcher) {
        rule.waitUntil(30000){
            if(rule.onAllNodes(matcher).fetchSemanticsNodes().isEmpty())runCatching {rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(matcher)}
            rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
        }
    }
    private fun click(label: String,scroll: Boolean=false) {
        val match=(hasText(label) or hasContentDescription(label)) and hasClickAction() and !hasSetTextAction();show(match)
        runCatching {rule.onNode(match).performScrollTo()}
        rule.waitForIdle()
        try {
            // Native keyboard resize can invalidate a semantic scroll's target bounds.
            // Reach the visible control with real viewport gestures, then use its AX action.
            repeat(16){
                if(runCatching {rule.onNode(match).assertIsDisplayed()}.isSuccess){
                    rule.onNode(match).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick){it()}
                    return
                }
                val above=rule.onNode(match).getUnclippedBoundsInRoot().top.value<0
                // A library list can remain composed behind this editor. Only scroll
                // the container holding the target, along its padding rather than a field.
                rule.onAllNodes(hasScrollAction() and !hasSetTextAction() and hasAnyDescendant(match)).onLast().performTouchInput {
                    val x=width*.02f
                    val high=androidx.compose.ui.geometry.Offset(x,height*.2f)
                    val low=androidx.compose.ui.geometry.Offset(x,height*.8f)
                    if(above)swipe(high,low,300) else swipe(low,high,300)
                }
                rule.waitForIdle()
            }
            rule.onNode(match).assertIsDisplayed()
            error("Visible action could not be reached: $label")
        }
        catch(failure:AssertionError){
            android.util.Log.e("AssessmentScroll","Visible click failed: $label")
            rule.onRoot(useUnmergedTree=true).printToString().chunked(3000).forEach {android.util.Log.d("AssessmentScroll",it)}
            val capture=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("screencap -p /data/local/tmp/assessment-scroll-failure.png")
            android.os.ParcelFileDescriptor.AutoCloseInputStream(capture).use {it.readBytes()}
            throw failure
        }
    }
    private fun input(label: String,text: String){val match=hasText(label) and hasSetTextAction();show(match);rule.onNode(match).performScrollTo().performTextReplacement(text)}
    private fun openQuiz(){rule.waitUntil(30000){rule.onAllNodesWithText("Assessment science").fetchSemanticsNodes().isNotEmpty()};click("Assessment science");click("Advanced science")}
    private fun newQuestion(type: String,prompt: String){click("Add question",true);click("Question type: Single choice",true);click(type);input("Question",prompt)}
    private fun saveQuestion(){val before=runBlocking(Dispatchers.IO){deps.repository().snapshot().quizzes.single().questions.size};click("Save question",true);rule.waitUntil(30000){runBlocking(Dispatchers.IO){deps.repository().snapshot().quizzes.single().questions.size==before+1}};show(hasText("Add question") and hasClickAction())}
    @Test fun allStructuredResponsesPersistAcrossImmediateNavigationAndLaterSelfAssessment() {
        openQuiz();click("Start quiz",true);input("Numerical response","0.3");click("Next")
        input("Organelle","nucleus");click("Next")
        click("Match 1: Choose answer");click("One");click("Match 2: Choose answer");click("Two");click("Next")
        fun savedOrder():List<String> = runBlocking(Dispatchers.IO){val a=deps.repository().snapshot().attempts.single();a.answers["o"]?.order?.takeIf {it.isNotEmpty()} ?: a.questions.single {it.id=="o"}.options.map {it.id}}
        fun arrange(id:String,target:Int){
            show(hasTestTag("order-up:$id"))
            repeat(3){
                val before=savedOrder().indexOf(id);if(before==target)return
                assertTrue("Expected an item at or after its target position",before>target)
                show(hasTestTag("order-up:$id"));rule.onNodeWithTag("order-up:$id").performScrollTo().performClick()
                rule.waitUntil(15000){savedOrder().indexOf(id)==before-1}
                rule.waitUntil(15000){rule.onAllNodesWithTag("order-slot:$id:${before-1}").fetchSemanticsNodes().isNotEmpty()}
            }
            assertEquals(target,savedOrder().indexOf(id))
        }
        arrange("first",0);arrange("second",1)
        val confirmOrder=(hasText("Use this order") or hasText("Order confirmed")) and hasClickAction();show(confirmOrder);rule.onNode(confirmOrder).performScrollTo().performClick();click("Next")
        input("Written response","Cell membranes regulate transport.");click("Finish quiz");click("Confirm")
        rule.waitUntil(30000){rule.onAllNodesWithText("80.0% · Pending self-assessment").fetchSemanticsNodes().isNotEmpty()}
        val original=runBlocking {deps.repository().snapshot().attempts.single()};assertEquals(4,original.resultSnapshot!!.correct);assertEquals(1,original.resultSnapshot!!.pending);assertFalse(original.resultSnapshot!!.passed)
        click("Assess written response",true);input("Self-assessment percent (0–100)","100");input("Assessment note (optional)","Compared with rubric");click("Save assessment")
        rule.waitUntil(30000){rule.onAllNodesWithText("100.0% · Passes threshold with self-assessment").fetchSemanticsNodes().isNotEmpty()}
        val latest=runBlocking {deps.repository().snapshot()};assertEquals(original,latest.attempts.single());assertEquals(1,latest.workspace.assessments.size)
        rule.waitUntil(30000){rule.onAllNodesWithText("Assessment saved").fetchSemanticsNodes().isEmpty()}
        click("View original completion result",true)
        rule.waitUntil(30000){rule.onAllNodesWithText("80.0% · Pending self-assessment").fetchSemanticsNodes().isNotEmpty()}
        rule.waitForIdle();PhaseSixScreenshots.capture("phase6-assessment-result.png")
    }
    @Test fun typedResponseSurvivesImmediateActivityRecreationAndNavigation() {
        openQuiz();click("Start quiz",true);input("Numerical response","0.3");rule.activityRule.scenario.recreate()
        rule.waitUntil(30000){rule.onAllNodes(hasText("Numerical response") and hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()}
        rule.onNode(hasText("Numerical response") and hasSetTextAction()).assert(hasText("0.3"));click("Next")
        rule.waitUntil(30000){rule.onAllNodesWithText("Name the organelle").fetchSemanticsNodes().isNotEmpty()}
        assertEquals("0.3",runBlocking {deps.repository().snapshot().attempts.single().answers.getValue("n").text})
    }
    @Test fun numericalCaseAuthoringSurvivesRecreationAndPreservesOtherQuestions() {
        openQuiz();newQuestion("Numerical","Calculate a measured value")
        input("Correct numerical answer","2.5");input("Absolute tolerance","0.1");click("Include a passage or case study",true)
        input("Passage title","Measurement case");input("Passage or case text","A measurement is made with a calibrated instrument.")
        rule.activityRule.scenario.recreate();rule.waitUntil(30000){rule.onAllNodesWithText("Calculate a measured value").fetchSemanticsNodes().isNotEmpty()}
        saveQuestion();rule.waitUntil(30000){runBlocking {deps.repository().snapshot().quizzes.single().questions.size==6}}
        val saved=runBlocking {deps.repository().snapshot().quizzes.single().questions.last()};assertEquals("2.5",saved.numerical!!.expected);assertEquals("0.1",saved.numerical!!.absoluteTolerance);assertEquals("Measurement case",saved.context!!.title)
    }
    @Test fun matchingFillOrderingAndDescriptiveDefinitionsCanBeAuthoredAndSaved() {
        openQuiz();newQuestion("Matching","Authored matching")
        input("Matching answer 1","One");input("Matching answer 2","Two");input("Matching prompt 1","A");input("Matching prompt 2","B")
        click("Correct match 1: Choose answer",true)
        click("One")
        click("Correct match 2: Choose answer",true)
        click("Two")
        saveQuestion()
        newQuestion("Fill in blanks","Authored fill");input("Blank 1 label","Organelle");input("Accepted answers for blank 1","nucleus\nnuclear body");saveQuestion()
        newQuestion("Ordering","Authored order");input("Item 1","First");input("Item 2","Second");click("Add ordered item",true);input("Item 3","Third");click("Earlier item 3",true);saveQuestion()
        newQuestion("Descriptive","Authored written question");input("Model answer","Explain the mechanism.");input("Rubric (one criterion per line)","Mechanism\nConsequence");input("Minimum word target","5");input("Maximum word target","100");saveQuestion()
        rule.waitUntil(30000){runBlocking {deps.repository().snapshot().quizzes.single().questions.size==9}}
        val authored=runBlocking {deps.repository().snapshot().quizzes.single().questions.takeLast(4)}
        assertEquals(2,authored[0].matching!!.correct.size);assertEquals(listOf("nucleus","nuclear body"),authored[1].blanks.single().accepted)
        assertEquals(listOf("First","Third","Second"),authored[2].correctOrder.map {id->authored[2].options.first {it.id==id}.text})
        assertEquals(listOf("Mechanism","Consequence"),authored[3].descriptive!!.rubric);assertEquals(5,authored[3].descriptive!!.minimumWords);assertEquals(100,authored[3].descriptive!!.maximumWords)
    }

    @Test fun completeAssessmentHistoryIsLazyAndKeepsItsEarliestRevisionAccessible(){
        runBlocking(Dispatchers.IO){val quiz=deps.repository().snapshot().quizzes.single();deps.repository().save(quiz.copy(questions=quiz.questions.filter {it.type==QuestionType.DESCRIPTIVE}))}
        openQuiz();click("Start quiz",true);input("Written response","Cell membranes regulate transport.");click("Finish quiz");click("Confirm")
        show(hasText("Assess written response"))
        val original=runBlocking(Dispatchers.IO){deps.repository().snapshot().attempts.single()}
        val records=(1..1000).map {index->AssessmentRevision("history-$index",original.id,"d",index,1000,original.finishedAt!!,if(index==1)"First recorded reflection" else "Revision note $index")}
        runBlocking(Dispatchers.IO){com.studyapp.android.data.WorkspaceRepository(deps.database(),deps.repository()).update {it.copy(assessments=records)}}
        click("View all self-assessments (1000)",true);show(hasText("Revision note 1000"));rule.onAllNodesWithText("First recorded reflection").assertCountEquals(0)
        click("Earliest revision");show(hasText("First recorded reflection"));rule.onNodeWithText("First recorded reflection").assertIsDisplayed()
        PhaseSixScreenshots.capture("phase6-assessment-history.png");click("Latest revision");show(hasText("Revision note 1000"));click("Close history")
        val after=runBlocking(Dispatchers.IO){deps.repository().snapshot()};assertEquals(original,after.attempts.single());assertEquals(records,after.workspace.assessments)
    }
    @Test fun formattedMatchingChoicesCanBePreviewedAndSelectedWithoutChangingTheirIdentities(){
        runBlocking(Dispatchers.IO){
            val quiz=deps.repository().snapshot().quizzes.single();val question=quiz.questions.single {it.type==QuestionType.MATCHING}
            val spec=question.matching!!.copy(right=listOf(Option("r1","\\(x^2\\)"),Option("r2","\\(x^3\\)")))
            deps.repository().save(quiz.copy(questions=listOf(question.copy(matching=spec)),config=quiz.config.copy(shuffleQuestions=false,shuffleOptions=false)))
        }
        openQuiz();click("Start quiz",true);click("Preview matching answers",true);show(hasText("Matching answers"));show(hasText("Answer 1"));show(hasText("Answer 2"));click("Done")
        click("Match 1: Choose answer");click("Answer 1 (formatted)");click("Match 2: Choose answer");click("Answer 2 (formatted)");click("Finish quiz");click("Confirm")
        rule.waitUntil(30000){runBlocking(Dispatchers.IO){deps.repository().snapshot().attempts.singleOrNull()?.finishedAt!=null}}
        val attempt=runBlocking(Dispatchers.IO){deps.repository().snapshot().attempts.single()};assertEquals(mapOf("l1" to "r1","l2" to "r2"),attempt.answers.getValue("m").matches);assertTrue(attempt.gradeSnapshots.getValue("m").correct)
    }
}
