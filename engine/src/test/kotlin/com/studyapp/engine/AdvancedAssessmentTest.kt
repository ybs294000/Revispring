package com.studyapp.engine

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class AdvancedAssessmentTest {
    private val marking=QuizConfig(marking=Marking(correct=1000,wrong=-250,hintPenalty=100),partialCredit=true)
    private fun number()=Question("n","Evaluate",QuestionType.NUMERICAL,numerical=NumericalSpec("0.3"))
    private fun descriptive()=Question("d","Explain transport",QuestionType.DESCRIPTIVE,descriptive=DescriptiveSpec("Transport moves materials through membranes.",listOf("Use the correct mechanism")))
    private fun quiz(q: List<Question>,config: QuizConfig=marking)=Quiz("quiz","subject",title="Assessment",questions=q,config=config)
    @Test fun decimalsAreExactAndRelativeToleranceUsesAbsoluteMagnitude() {
        assertTrue(NumericalSpec("0.3").accepts(".3000"));assertFalse(NumericalSpec("0.3").accepts("0.3000001"))
        val spec=NumericalSpec("-100",relativeTolerancePercent="1")
        assertTrue(spec.accepts("-101"));assertTrue(spec.accepts("-99"));assertFalse(spec.accepts("-101.00001"))
        assertEquals(1000L,Grading.question(number(),Answer(text="3e-1"),marking).earned)
    }
    @Test fun extremeNumbersAndNonfiniteAnswersAreBoundedWithoutExpensiveArithmetic() {
        for(value in listOf("NaN","Infinity","1e999999999","1e-9999","9".repeat(129))) {
            assertFalse(NumericalSpec("1").accepts(value))
        }
        assertThrows(IllegalArgumentException::class.java){NumericalSpec("1",absoluteTolerance="-1").validate()}
        assertThrows(IllegalArgumentException::class.java){NumericalSpec("1",relativeTolerancePercent="101").validate()}
    }
    @Test fun hintsNegativePointsAndEmptyNumericalAnswersFollowTheExistingPolicy() {
        assertEquals(900L,Grading.question(number(),Answer(text="0.3",hinted=true),marking).earned)
        assertEquals(-350L,Grading.question(number(),Answer(text="no number",hinted=true),marking).earned)
        val blank=Grading.question(number(),Answer(text=" ",hinted=true),marking)
        assertTrue(blank.skipped);assertEquals(0L,blank.earned)
    }
    @Test fun fillsNormalizeUnicodeAndWhitespaceButRetainCaseWhenRequested() {
        val q=Question("fill","Complete the terms",QuestionType.FILL_BLANKS,blanks=listOf(TextBlank("a","First",listOf("école")),TextBlank("b","Second",listOf("blue sky"))))
        val answer=Answer(blanks=mapOf("a" to " E\u0301COLE ","b" to "blue\u00a0  sky"))
        assertTrue(Grading.question(q,answer,marking).correct)
        assertFalse(TextBlank("x",accepted=listOf("DNA"),caseSensitive=true).accepts("dna"))
        assertThrows(IllegalArgumentException::class.java){TextBlank("x",accepted=listOf("DNA","dna")).validate()}
    }
    @Test fun partialFillCreditRoundsOnceAndEmptyIsSkipped() {
        val q=Question("fill","Three answers",QuestionType.FILL_BLANKS,blanks=(1..3).map {TextBlank("b$it",accepted=listOf("yes"))})
        assertEquals(667L,Grading.question(q,Answer(blanks=mapOf("b1" to "yes","b2" to "yes")),marking).earned)
        assertEquals(-250L,Grading.question(q,Answer(blanks=mapOf("b1" to "no")),marking).earned)
        assertTrue(Grading.question(q,Answer(blanks=mapOf("b1" to " ")),marking).skipped)
        assertThrows(IllegalArgumentException::class.java){Grading.question(q,Answer(blanks=mapOf("unknown" to "yes")),marking)}
    }
    @Test fun matchingUsesStableIdentifiersAndRejectsUnknownTargets() {
        val spec=MatchingSpec(listOf(Option("a","One"),Option("b","Two")),listOf(Option("x","First"),Option("y","Second")),mapOf("a" to "x","b" to "y"))
        val q=Question("match","Match",QuestionType.MATCHING,matching=spec.copy(right=spec.right.reversed()))
        assertTrue(Grading.question(q,Answer(matches=spec.correct),marking).correct)
        assertEquals(500L,Grading.question(q,Answer(matches=mapOf("a" to "x")),marking).earned)
        assertThrows(IllegalArgumentException::class.java){Grading.question(q,Answer(matches=mapOf("a" to "missing")),marking)}
    }
    @Test fun orderingIsIndependentOfDisplayOrderAndRequiresACompletePermutation() {
        val ids=listOf("a","b","c","d");val q=Question("order","Order",QuestionType.ORDERING,options=ids.reversed().map {Option(it,it.uppercase())},correctOrder=ids)
        assertTrue(Grading.question(q,Answer(order=ids),marking).correct)
        assertEquals(500L,Grading.question(q,Answer(order=listOf("b","a","c","d")),marking).earned)
        assertEquals(-250L,Grading.question(q,Answer(order=listOf("b","a","c","d")),marking.copy(partialCredit=false)).earned)
        assertThrows(IllegalArgumentException::class.java){Grading.question(q,Answer(order=listOf("a","b")),marking)}
        assertThrows(IllegalArgumentException::class.java){Grading.question(q,Answer(order=listOf("a","a","c","d")),marking)}
        val attempt=QuizEngine.start(quiz(listOf(q)),now=1000,random=Random(4));assertEquals(ids,attempt.questions.single().correctOrder)
    }
    @Test fun structuredAnswerEditsRespectTimersLocksAndHintHistory() {
        var a=QuizEngine.start(quiz(listOf(number()),marking.copy(questionSeconds=1)),now=1000)
        assertEquals(2,a.gradingVersion);a=QuizEngine.hint(a.copy(questions=a.questions.map {it.copy(hint="Try a decimal")}),1100)
        a=QuizEngine.answer(a,Answer(text="0.3"),1200);assertTrue(a.answers.getValue("n").hinted)
        a=QuizEngine.clear(a,1300);assertTrue(a.answers.getValue("n").hinted);assertFalse(a.answers.getValue("n").hasResponse)
        val expired=QuizEngine.answer(a,Answer(text="0.3"),2000);assertFalse(expired.answers.getValue("n").hasResponse)
    }
    @Test fun timedDescriptiveCompletionIsPendingAndNeverClaimsPassed() {
        val q=descriptive();val config=marking.copy(totalSeconds=1,passPercent=0)
        var a=QuizEngine.start(quiz(listOf(q),config),now=1000);a=QuizEngine.answer(a,Answer(text="My explanation"),1500);a=QuizEngine.tick(a,2000)
        assertEquals(2000L,a.finishedAt);assertEquals(1,Grading.result(a).pending);assertFalse(Grading.result(a).passed)
        assertTrue(a.gradeSnapshots.getValue(q.id).pending);assertFalse(a.gradeSnapshots.getValue(q.id).selfAssessed)
        assertTrue(QuizEngine.retryQuiz(a).questions.isEmpty());Portability.validateAttempt(a)
    }
    @Test fun practiceRequiresExplicitRevealBeforeSelfAssessment() {
        var a=QuizEngine.start(quiz(listOf(descriptive()),marking.copy(immediateFeedback=true)),now=1000)
        a=QuizEngine.answer(a,Answer(text="My explanation"),1100)
        assertThrows(IllegalArgumentException::class.java){QuizEngine.selfAssess(a,1000,1200)}
        a=QuizEngine.check(a,1300);a=QuizEngine.selfAssess(a,1000,1400);a=QuizEngine.finish(a,1500)
        assertEquals(1,Grading.result(a).selfAssessed);assertEquals(0,Grading.result(a).pending);assertTrue(Grading.result(a).passed)
        assertTrue(a.gradeSnapshots.getValue("d").selfAssessed);Portability.validateAttempt(a)
    }
    @Test fun appendedAssessmentsPreserveOriginalSnapshotsAndSequenceHistory() {
        val q=descriptive();var a=QuizEngine.start(quiz(listOf(q)),now=1000);a=QuizEngine.answer(a,Answer(text="My explanation"),1100);a=QuizEngine.finish(a,2000)
        val original=a.resultSnapshot;val first=AssessmentRevision("r1",a.id,q.id,1,1000,3000,"Checked against rubric")
        assertTrue(AssessmentHistory.result(a,listOf(first)).passed);assertEquals(original,a.resultSnapshot)
        val second=AssessmentRevision("r2",a.id,q.id,2,500,4000,"Revised after review")
        assertEquals(500L,AssessmentHistory.result(a,listOf(first,second)).earned);assertEquals(1,original!!.pending)
        assertThrows(IllegalArgumentException::class.java){AssessmentHistory.validate(listOf(second),listOf(a))}
        assertThrows(IllegalArgumentException::class.java){AssessmentHistory.validate(listOf(first,second.copy(at=2500)),listOf(a))}
        val pack=StudyPack(subjects=listOf(Subject("subject","Science")),quizzes=listOf(quiz(listOf(q))),attempts=listOf(a),workspace=StudyWorkspace(assessments=listOf(first,second)))
        assertEquals(pack,Portability.decode(Portability.encode(pack)))
        assertEquals(2,SelectedBundle.select(pack,BundleSelection(collectionIds=setOf("quiz")),true).workspace.assessments.size)
        assertTrue(SelectedBundle.select(pack,BundleSelection(collectionIds=setOf("quiz")),false).workspace.assessments.isEmpty())
    }
    @Test fun passagesSnapshotsAndStructuredCsvRetainTheirDefinitions() {
        val context=QuestionContext("passage","Cell transport","A quoted, multiline\npassage",QuestionContextKind.CASE_STUDY)
        val q=number().copy(prompt="A quoted, \"number\"\nquestion",context=context)
        val csv=QuizCsv.encode(listOf(q,descriptive()));assertTrue(csv.contains("question_extras_json"));assertEquals(listOf(q,descriptive()),QuizCsv.decode(csv))
        val started=QuizEngine.start(quiz(listOf(q)),now=1000);assertEquals(context,started.questions.single().context)
        assertThrows(IllegalArgumentException::class.java){quiz(listOf(q,q.copy(id="other",context=context.copy(text="Different")))).validate()}
        val pack=StudyPack(subjects=listOf(Subject("subject","Science")),quizzes=listOf(quiz(listOf(q))))
        assertThrows(IllegalArgumentException::class.java){Portability.validate(pack.copy(version=5))}
    }
    @Test fun descriptiveEvidenceDoesNotInflateObjectiveAccuracy() {
        val q=descriptive();var a=QuizEngine.start(quiz(listOf(q)),now=1000);a=QuizEngine.answer(a,Answer(text="My explanation"),1100);a=QuizEngine.finish(a,2000)
        val pack=StudyPack(subjects=listOf(Subject("subject","Science")),quizzes=listOf(quiz(listOf(q))),attempts=listOf(a))
        val first=LearningAnalytics.report(pack,Preferences(),3000,java.time.ZoneId.of("UTC"))
        assertNull(first.topics.single().quizAccuracy);assertEquals(0,first.days.last().answered);assertEquals(1,first.days.last().written);assertEquals(1,first.days.last().pendingWritten);assertEquals(1,first.currentStreak)
        val revision=AssessmentRevision("r",a.id,q.id,1,1000,2500)
        val second=LearningAnalytics.report(pack.copy(workspace=StudyWorkspace(assessments=listOf(revision))),Preferences(),3000,java.time.ZoneId.of("UTC"))
        assertNull(second.topics.single().quizAccuracy);assertEquals(1,second.days.last().assessedWritten);assertEquals(0,second.days.last().pendingWritten)
    }
    @Test fun draftTypeChangesKeepQuestionIdentityAndRecallIgnoresMatchingDisplayOrder() {
        val q=Question("q","Question",options=listOf(Option("a","One"),Option("b","Two")),correctIds=setOf("a"),hint="Hint")
        val changed=QuestionDrafts.type(q,QuestionType.NUMERICAL);assertEquals(q.id,changed.id);assertEquals(q.prompt,changed.prompt);assertEquals(q.hint,changed.hint);assertTrue(changed.options.isEmpty());assertTrue(changed.correctIds.isEmpty())
        val spec=MatchingSpec(listOf(Option("l1","One"),Option("l2","Two")),listOf(Option("r1","First"),Option("r2","Second")),mapOf("l1" to "r1","l2" to "r2"))
        val matching=Question("m","Match",QuestionType.MATCHING,matching=spec)
        assertTrue(ReviewContent.same(matching,matching.copy(matching=spec.copy(right=spec.right.reversed()))))
        assertFalse(ReviewContent.same(matching,matching.copy(matching=spec.copy(correct=mapOf("l1" to "r2","l2" to "r1")))))
    }

    @Test fun imagePickerTargetsRecheckCurrentDefinitionsAndPreserveOtherFields() {
        val id="a".repeat(64);val q=descriptive().copy(context=QuestionContext("case","Case","A passage"))
        val withImage=QuestionImages.append(q,"model",id,"Diagram");assertTrue(withImage.descriptive!!.modelAnswer.contains("media:$id"));assertEquals(q.context,withImage.context)
        val passage=QuestionImages.append(q,"context",id,"Case image");assertNotEquals(q.context!!.id,passage.context!!.id);assertEquals(q.descriptive,passage.descriptive)
        assertThrows(IllegalArgumentException::class.java){QuestionImages.append(number(),"model",id,"No longer a written question")}
        assertTrue(QuestionDrafts.hasAnswerSetup(q));assertFalse(QuestionDrafts.hasAnswerSetup(Question("new","",options=listOf(Option(text=""),Option(text="")))))
    }

    @Test fun selfAssessmentPercentParsingPreservesFractionalPrecisionWithoutTruncating() {
        assertEquals(833,AssessmentScores.parsePercent("83.3"));assertEquals(1000,AssessmentScores.parsePercent("100.0"));assertEquals(5,AssessmentScores.parsePercent("0.5"))
        assertNull(AssessmentScores.parsePercent("99.99"));assertNull(AssessmentScores.parsePercent("100.1"));assertNull(AssessmentScores.parsePercent("NaN"));assertNull(AssessmentScores.parsePercent("-1"));assertEquals("83.3",AssessmentScores.percent(833))
    }

}
