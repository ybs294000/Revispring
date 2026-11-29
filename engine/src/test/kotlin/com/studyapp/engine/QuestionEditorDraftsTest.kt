package com.studyapp.engine

import org.junit.Assert.*
import org.junit.Test

class QuestionEditorDraftsTest {
    private val question=Question("q","What carries energy?",options=listOf(Option("a","ATP"),Option("b","DNA")),correctIds=setOf("a"))
    private val quiz=Quiz("quiz","s",title="Cells",questions=listOf(question),config=QuizConfig(marking=Marking(2500,-500,250)))
    private val pack=StudyPack(subjects=listOf(Subject("s","Biology")),quizzes=listOf(quiz,quiz.copy(id="dest",title="Destination",questions=emptyList())))
    private fun draft(form:QuestionEditorForm=QuestionEditorDrafts.initial(quiz,question),source:String?=QuestionEditorDrafts.version(form.question))=
        EditorDraft("journal",EditorKind.QUESTION,ContentRef(ContentKind.QUESTION,form.question.id),ContentRef(ContentKind.QUIZ,form.quizId),source,"Question",100,TextEdits.fresh(QuestionEditorDrafts.encode(form),100))

    @Test fun rawMarkingDefaultsUndoRedoAndReopenNeverInventACanonicalNumber(){
        val initial=QuestionEditorDrafts.initial(quiz,question);assertEquals("2.5",initial.correctText);assertEquals("-0.5",initial.wrongText);assertEquals("0.25",initial.hintPenaltyText)
        val raw=initial.copy(overrideEnabled=true,correctText="-",wrongText="-0.",hintPenaltyText="0.250")
        val original=draft(initial);val edited=original.copy(text=TextEdits.change(original.text,QuestionEditorDrafts.encode(raw),200,"correct"))
        val reopened=DraftFormat.decode(DraftFormat.encode(edited));assertEquals(raw,QuestionEditorDrafts.form(reopened.text.current));assertEquals(question,quiz.questions.single())
        assertThrows(IllegalStateException::class.java){QuestionEditorDrafts.decode(reopened)}
        val undone=TextEdits.undo(reopened.text,300);assertEquals(initial,QuestionEditorDrafts.form(undone.current));assertEquals(raw,QuestionEditorDrafts.form(TextEdits.redo(undone,400).current))
        val accepted=QuestionEditorDrafts.decode(draft(raw.copy(correctText="2.500",wrongText="-0.125")));assertEquals(Marking(2500,-125,250),accepted.marking)
        assertThrows(IllegalStateException::class.java){QuestionEditorDrafts.decode(draft(raw.copy(correctText="0.0001")))}
        assertThrows(IllegalStateException::class.java){QuestionEditorDrafts.decode(draft(raw.copy(correctText="1e100000000")))}
    }
    @Test fun uneditedMultilineBlankValuesStayExactWhileEditedSeparatorsRemainPrivate(){
        val q=Question("q","Name the molecule",QuestionType.FILL_BLANKS,blanks=listOf(TextBlank("blank","Molecule",listOf("ATP\nADP"))))
        val initial=QuestionEditorDrafts.initial(quiz,q);assertEquals(q,QuestionEditorDrafts.decode(draft(initial)))
        val edited=initial.copy(blankTexts=mapOf("blank" to " ATP\n\nADP\n"));assertEquals(" ATP\n\nADP\n",QuestionEditorDrafts.form(QuestionEditorDrafts.encode(edited)).blankText("blank"))
        assertEquals(listOf("ATP","ADP"),QuestionEditorDrafts.decode(draft(edited)).blanks.single().accepted)
        assertThrows(IllegalArgumentException::class.java){QuestionEditorDrafts.decode(draft(edited.copy(blankTexts=mapOf("blank" to (1..101).joinToString("\n"){"Answer $it"}))))}
    }
    @Test fun rawWordTargetsAndRubricRejectIncompleteSaveAndPreserveImportedCriteria(){
        val q=Question("q","Explain ATP",QuestionType.DESCRIPTIVE,descriptive=DescriptiveSpec("Energy transfer",listOf("Explain\nthe mechanism")))
        val initial=QuestionEditorDrafts.initial(quiz,q);assertEquals(q,QuestionEditorDrafts.decode(draft(initial)))
        val raw=initial.copy(rubricText="First\n\nSecond\n",rubricEdited=true,minimumText="-",maximumText="100",wordTargetsEdited=true)
        assertEquals(raw,QuestionEditorDrafts.form(QuestionEditorDrafts.encode(raw)));assertThrows(IllegalStateException::class.java){QuestionEditorDrafts.decode(draft(raw))}
        val saved=QuestionEditorDrafts.decode(draft(raw.copy(minimumText="10"))).descriptive!!;assertEquals(listOf("First","Second"),saved.rubric);assertEquals(10,saved.minimumWords);assertEquals(100,saved.maximumWords)
    }
    @Test fun applyingOnlyTheTargetKeepsLatestMetadataSiblingOrderAndAttemptEvidence(){
        val sibling=question.copy(id="sibling",prompt="Another question")
        val attempt=QuizEngine.finish(QuizEngine.start(quiz,now=1000),1200)
        val current=pack.copy(quizzes=listOf(quiz.copy(title="Renamed",config=quiz.config.copy(passPercent=80),questions=listOf(sibling,question)),pack.quizzes.last()),attempts=listOf(attempt))
        val form=QuestionEditorDrafts.initial(quiz,question).copy(question=question.copy(explanation="Private explanation"))
        val next=QuestionEditorDrafts.prepare(current,draft(form,QuestionEditorDrafts.version(question)))
        assertEquals("Renamed",next.title);assertEquals(80,next.config.passPercent);assertEquals(listOf("sibling","q"),next.questions.map {it.id});assertEquals(sibling,next.questions.first());assertEquals("Private explanation",next.questions.last().explanation)
        assertEquals(listOf(attempt),current.copy(quizzes=current.quizzes.map {if(it.id==next.id)next else it}).attempts)
        val changed=current.copy(quizzes=current.quizzes.map {if(it.id=="quiz")it.copy(questions=listOf(sibling,question.copy(prompt="External edit"))) else it})
        assertThrows(IllegalArgumentException::class.java){QuestionEditorDrafts.prepare(changed,draft(form,QuestionEditorDrafts.version(question)))}
        assertEquals("Private explanation",QuestionEditorDrafts.copy(changed,draft(form),ContentRef(ContentKind.QUIZ,"dest"),"copy").questions.single().explanation)
    }
    @Test fun copiesRemapAllAssessmentKeysAndPassagesWithoutChangingGrading(){
        val items=listOf(AiItem("Single",options=listOf("A","B"),correct=listOf(0)),AiItem("Multiple",type=QuestionType.MULTIPLE,options=listOf("A","B","C"),correct=listOf(0,2)),AiItem("True",type=QuestionType.TRUE_FALSE,options=listOf("True","False"),correct=listOf(0)),AiItem("Number",answer="3.14",type=QuestionType.NUMERICAL),AiItem("Blank",type=QuestionType.FILL_BLANKS,blanks=listOf(AiBlank("Term",listOf("ATP")))),AiItem("Match",type=QuestionType.MATCHING,left=listOf("L1","L2"),right=listOf("R1","R2"),matches=listOf(1,0)),AiItem("Order",type=QuestionType.ORDERING,options=listOf("First","Second"),order=listOf(0,1)),AiItem("Explain",answer="Model",type=QuestionType.DESCRIPTIVE))
        val request=AiRequest("fixtures",AiTask.QUIZ,"Make questions",emptyList(),"s",count=8,createdAt=200)
        val generated=AiAuthoring.plan(pack,request,AiOutput(1,"Types",items=items)).content.quizzes.single()
        val source=generated.copy(questions=generated.questions.map {it.copy(context=QuestionContext("passage",title="Case",text="Scenario"))})
        val library=pack.copy(quizzes=listOf(source,pack.quizzes.last()))
        fun answer(q:Question)=when(q.type){QuestionType.SINGLE,QuestionType.MULTIPLE,QuestionType.TRUE_FALSE->Answer(selected=q.correctIds);QuestionType.NUMERICAL->Answer(text="3.14");QuestionType.FILL_BLANKS->Answer(blanks=q.blanks.associate {it.id to "ATP"});QuestionType.MATCHING->Answer(matches=q.matching!!.correct);QuestionType.ORDERING->Answer(order=q.correctOrder);QuestionType.DESCRIPTIVE->Answer(text="My explanation",selfMarkPermille=700)}
        var serial=0
        source.questions.forEach {q->
            val form=QuestionEditorDrafts.initial(source,q);val copied=QuestionEditorDrafts.copy(library,draft(form),ContentRef(ContentKind.QUIZ,"dest"),"copy-${serial++}"){"fresh-${serial++}"}.questions.single()
            assertNotEquals(q.id,copied.id);assertNotEquals(q.context!!.id,copied.context!!.id);assertTrue(q.options.map {it.id}.intersect(copied.options.map {it.id}.toSet()).isEmpty())
            assertEquals(QuestionText.correct(q),QuestionText.correct(copied));assertEquals(Grading.question(q,answer(q),source.config),Grading.question(copied,answer(copied),source.config))
        }
        assertThrows(IllegalArgumentException::class.java){QuestionEditorDrafts.copy(pack,draft(),ContentRef(ContentKind.QUIZ,"dest"),"copy"){"a"}}
    }
    @Test fun historyRetainedIdentitiesCannotBeReusedForNewQuestions(){
        val historical=QuizEngine.finish(QuizEngine.start(quiz,now=1000),1200)
        val deleted=pack.copy(quizzes=pack.quizzes.map {it.copy(questions=emptyList())},attempts=listOf(historical))
        assertThrows(IllegalArgumentException::class.java){QuestionEditorDrafts.prepare(deleted,draft(source=null))}
        val rescued=QuestionEditorDrafts.copy(deleted,draft(),ContentRef(ContentKind.QUIZ,"dest"),"rescue");assertEquals("rescue",rescued.questions.single().id);assertEquals(listOf(historical),deleted.attempts)
    }
    @Test fun oversizedUnicodeTextAndUndoMediaRemainRecoverableWithoutRendererLimits(){
        val image="a".repeat(64);val form=QuestionEditorDrafts.initial(quiz,question).copy(question=question.copy(prompt="p".repeat(100000)+"😀",explanation="![Diagram](media:$image)"))
        val record=draft(form);assertEquals(form,QuestionEditorDrafts.form(DraftFormat.decode(DraftFormat.encode(record)).text.current));assertThrows(IllegalArgumentException::class.java){QuestionEditorDrafts.decode(record)}
        val removed=form.copy(question=form.question.copy(explanation="Removed image"));val edited=record.copy(text=TextEdits.change(record.text,QuestionEditorDrafts.encode(removed),200,"explanation"))
        assertEquals(setOf(image),DraftForms.media(edited));assertEquals("p".repeat(300),DraftForms.label(EditorKind.QUESTION,record.text.current))
    }
    @Test fun typeChangesClearOnlyReplacedAnswerFieldsAndMalformedIdentityOrUnicodeReject(){
        val initial=QuestionEditorDrafts.initial(quiz,question).copy(overrideEnabled=true,correctText="-")
        val changed=QuestionEditorDrafts.changeType(initial,QuestionType.DESCRIPTIVE);assertEquals(question.prompt,changed.question.prompt);assertEquals("-",changed.correctText);assertTrue(changed.question.options.isEmpty());assertNotNull(changed.question.descriptive)
        assertThrows(IllegalArgumentException::class.java){QuestionEditorDrafts.encode(initial.copy(question=question.copy(prompt="\uD800")))}
        assertThrows(IllegalArgumentException::class.java){QuestionEditorDrafts.form(QuestionEditorDrafts.encode(initial).replace("\"formVersion\":1","\"formVersion\":2"))}
        assertThrows(IllegalArgumentException::class.java){DraftForms.checkIdentity(EditorKind.QUESTION,QuestionEditorDrafts.encode(initial),ContentRef(ContentKind.QUESTION,"other"),ContentRef(ContentKind.QUIZ,"quiz"))}
    }
}
