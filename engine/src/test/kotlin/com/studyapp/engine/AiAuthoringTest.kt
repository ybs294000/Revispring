package com.studyapp.engine

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class AiAuthoringTest {
    private val note=Note("n","s",title="Cells",markdown="ATP stores energy.",updatedAt=100)
    private val pack=StudyPack(subjects=listOf(Subject("s","Biology")),notes=listOf(note))
    private fun request(task:AiTask=AiTask.NOTE)=AiRequest("job",task,"Make useful study material",listOf(AiAuthoring.source(pack,ContentRef(ContentKind.NOTE,"n"))),"s",createdAt=200)
    private fun decode(output:AiOutput,r:AiRequest=request())=AiAuthoring.decode(AiAuthoring.json.encodeToString(output),r)
    @Test fun outgoingContainsOnlyExplicitSourcesAndNoHiddenAnkiOrOtherLibraryData(){
        val selected=request();val text=AiAuthoring.outgoing(selected);assertTrue(text.contains(note.markdown));assertFalse(text.contains("secret-other-source"));assertFalse(selected.toString().contains(note.markdown))
        assertThrows(IllegalArgumentException::class.java){selected.copy(sources=selected.sources+selected.sources).validate()}
        assertThrows(IllegalArgumentException::class.java){selected.copy(sources=listOf(selected.sources.single().copy(text="x".repeat(20001)))).validate()}
        assertThrows(IllegalArgumentException::class.java){selected.copy(model="https://evil.example/key").validate()}
    }
    @Test fun noteAndRevisionCreationHaveStableLocalIdsAndNeverReplaceSources(){
        val r=request();val out=decode(AiOutput(1,"New note",text="# ATP\nUseful explanation"));val first=AiAuthoring.plan(pack,r,out);val again=AiAuthoring.plan(pack,r,out)
        assertEquals(first,again);assertNotEquals(note.id,first.content.notes.single().id);assertEquals(note,pack.notes.single());assertNull(first.replacingNote)
        val revision=request(AiTask.REVISION);val sheet=AiAuthoring.plan(pack,revision,decode(AiOutput(1,"Revision",text="Recall ATP"),revision)).content.notes.single();assertTrue(sheet.sheet);assertEquals(listOf("n"),sheet.sourceIds)
    }
    @Test fun everyQuizQuestionTypeMaterialisesAndScoresWithExistingIndependentEngine(){
        val items=listOf(
            AiItem("Single?",options=listOf("A","B"),correct=listOf(0)),
            AiItem("Multiple?",type=QuestionType.MULTIPLE,options=listOf("A","B","C"),correct=listOf(0,2)),
            AiItem("True?",type=QuestionType.TRUE_FALSE,options=listOf("True","False"),correct=listOf(0)),
            AiItem("Number?",answer="3.14",type=QuestionType.NUMERICAL,absoluteTolerance="0.01"),
            AiItem("A blank",type=QuestionType.FILL_BLANKS,blanks=listOf(AiBlank("Term",listOf("ATP")))),
            AiItem("Match",type=QuestionType.MATCHING,left=listOf("L1","L2"),right=listOf("R1","R2"),matches=listOf(1,0)),
            AiItem("Order",type=QuestionType.ORDERING,options=listOf("First","Second"),order=listOf(0,1)),
            AiItem("Explain",answer="Model answer",type=QuestionType.DESCRIPTIVE,rubric=listOf("Explain the mechanism"))
        )
        val r=request(AiTask.QUIZ).copy(count=8);val out=decode(AiOutput(1,"Quiz",items=items),r);val quiz=AiAuthoring.plan(pack,r,out).content.quizzes.single();quiz.validate(false)
        assertEquals(QuestionType.entries.toSet(),quiz.questions.map {it.type}.toSet());assertEquals(8,quiz.questions.map {it.id}.distinct().size)
        assertEquals(quiz,AiAuthoring.plan(pack,r,out).content.quizzes.single())
        val numerical=quiz.questions.single {it.type==QuestionType.NUMERICAL};assertTrue(AdvancedGrading.question(numerical,Answer(text="3.145"),quiz.config).correct)
    }
    @Test fun malformedAnswerIndicesIrrelevantFieldsAndOversizedOutputsReject(){
        val r=request(AiTask.QUIZ)
        assertThrows(IllegalArgumentException::class.java){decode(AiOutput(1,"Quiz",items=listOf(AiItem("Q",options=listOf("A","B"),correct=listOf(4)))),r)}
        val card=request(AiTask.CARDS)
        assertThrows(IllegalArgumentException::class.java){decode(AiOutput(1,"Cards",items=listOf(AiItem("Front","Back",options=listOf("Hidden")))),card)}
        assertThrows(IllegalArgumentException::class.java){decode(AiOutput(1,"Too long",text="x".repeat(80001)))}
        assertThrows(IllegalArgumentException::class.java){AiAuthoring.decode("{\"title\":\"Missing version\",\"text\":\"X\"}",request())}
        assertThrows(IllegalArgumentException::class.java){AiAuthoring.checkEnvelope("[".repeat(25)+"]".repeat(25))}
        assertThrows(IllegalArgumentException::class.java){AiAuthoring.checkEnvelope("x".repeat(AiAuthoring.MAX_RESPONSE_BYTES+1))}
    }
    @Test fun reviseRequiresFrozenOriginalAndCopyRescuesAChangedOrRemovedSource(){
        val r=request(AiTask.REVISE_NOTE).copy(targetNote="n",targetVersion=NoteDrafts.version(note));val out=decode(AiOutput(1,"Revised",text="Changed explanation"),r)
        val plan=AiAuthoring.plan(pack,r,out);assertEquals("n",plan.replacingNote);assertEquals(note.id,plan.content.notes.single().id)
        assertThrows(IllegalArgumentException::class.java){AiAuthoring.plan(pack.copy(notes=listOf(note.copy(markdown="External change"))),r,out)}
        assertNotEquals("n",AiAuthoring.plan(pack.copy(notes=emptyList()),r,out,copy=true).content.notes.single().id)
        assertThrows(IllegalArgumentException::class.java){r.copy(targetVersion="a".repeat(64)).validate()}
    }
    @Test fun evaluationIsAdvisoryAndCannotCreateOrModifyAnAttemptOrAssessment(){
        val r=request(AiTask.EVALUATE);val out=decode(AiOutput(1,"Feedback",feedback="Explain the energy transfer more clearly.",suggestedPercent=65),r)
        val result=AiAuthoring.plan(pack,r,out).content;assertTrue(result.attempts.isEmpty());assertTrue(result.workspace.assessments.isEmpty());assertTrue(result.notes.single().markdown.contains("advisory"))
        assertThrows(IllegalArgumentException::class.java){decode(out.copy(suggestedPercent=101),r)}
        assertEquals(pack.notes.single(),note)
    }
    @Test fun cardsQaAndSharedPassagesMaterialiseWithIndependentIdentities(){
        val cards=request(AiTask.CARDS);val c=decode(AiOutput(1,"Cards",items=listOf(AiItem("Front","Back","Hint"))),cards);assertEquals("Hint",AiAuthoring.plan(pack,cards,c).content.decks.single().cards.single().hint)
        val qa=request(AiTask.QA);val q=decode(AiOutput(1,"QA",items=listOf(AiItem("Recall","Answer",requiredKeywords=listOf("ATP")))),qa);assertEquals(listOf("ATP"),AiAuthoring.plan(pack,qa,q).content.qaBanks.single().questions.single().keywords.required)
        val quiz=request(AiTask.QUIZ);val item=AiItem("Q",options=listOf("A","B"),correct=listOf(0),passageKind="CASE",passageTitle="Case",passageText="Scenario")
        val generated=decode(AiOutput(1,"Quiz",items=listOf(item,item.copy(prompt="Q2"))),quiz)
        assertEquals(1,AiAuthoring.plan(pack,quiz,generated).content.quizzes.single().questions.mapNotNull {it.context?.id}.distinct().size)
    }
    @Test fun wireHasBoundedStructuredTextOnlyAndRefusalsOrTruncationNeverImport(){
        val r=request();val wire=AiAuthoring.json.parseToJsonElement(AiAuthoring.wire(r)).jsonObject
        assertEquals("json_schema",wire["response_format"]!!.jsonObject["type"]!!.jsonPrimitive.content);assertFalse(wire.containsKey("tools"));assertFalse(wire.containsKey("api_key"));assertEquals(4096,wire["max_completion_tokens"]!!.jsonPrimitive.int)
        fun response(reason:String,content:JsonElement)=buildJsonObject{put("choices",buildJsonArray{add(buildJsonObject{put("finish_reason",reason);put("message",buildJsonObject{put("content",content)})})})}.toString()
        val raw=AiAuthoring.json.encodeToString(AiOutput(1,"Note",text="Useful text"));assertEquals("Useful text",AiAuthoring.response(response("stop",JsonPrimitive(raw)),r).second.text)
        assertThrows(IllegalArgumentException::class.java){AiAuthoring.response(response("length",JsonPrimitive(raw)),r)}
        assertThrows(IllegalStateException::class.java){AiAuthoring.response(response("stop",JsonNull),r)}
    }
    @Test fun saveReceiptsBoundHistoryAndDoNotEnterSelectedSharing(){
        val receipt=AiSaveReceipt("op","a".repeat(64),listOf(ContentRef(ContentKind.NOTE,"n")),100);receipt.validate()
        val with=pack.copy(workspace=StudyWorkspace(aiSaves=listOf(receipt)));assertEquals(with,Portability.decode(Portability.encode(with)))
        assertTrue(SelectedBundle.select(with,BundleSelection(subjectIds=setOf("s"))).workspace.aiSaves.isEmpty())
        assertEquals(200,AiSaveReceipts.merge(emptyList(),(0..205).map {receipt.copy(id="op-$it",at=206L-it)}).size)
        assertThrows(IllegalArgumentException::class.java){AiSaveReceipts.merge(listOf(receipt),listOf(receipt.copy(at=200)))}
    }
    @Test fun generatedQuizKeepsFrozenUserDefaultsAndAdvancedCardsHaveEditableNativeSources(){
        val defaults=QuizConfig(marking=Marking(correct=2000,wrong=-500),totalSeconds=600)
        val r=request(AiTask.QUIZ).copy(quizConfig=defaults);val out=decode(AiOutput(1,"Quiz",items=listOf(AiItem("Q",options=listOf("A","B"),correct=listOf(0)))),r)
        assertEquals(defaults,AiAuthoring.plan(pack,r,out).content.quizzes.single().config)
        val cards=request(AiTask.CARDS)
        val data=decode(AiOutput(1,"Cards",items=listOf(AiItem("Forward","Reverse",cardMode=NativeCardMode.REVERSED),AiItem("ATP is {{c1::energy}}","Explanation",cardMode=NativeCardMode.CLOZE),AiItem("F","B",cardMode=NativeCardMode.TEMPLATE,frontTemplate="Prompt: {{front}}",typedAnswers=listOf("B")))),cards)
        val generated=AiAuthoring.plan(pack,cards,data).content.decks.single().cards
        assertEquals(4,generated.size);assertTrue(generated.all {it.native!=null});assertEquals(1,generated.count {it.typed!=null});assertEquals(3,generated.map {it.native!!.groupId}.distinct().size)
    }
    @Test fun studyProfileIsLocalUntilExplicitlyIncludedInTheFrozenRequest(){
        val profile=AiStudyProfile(level="University",course="Biology",exam="Final exam",language="English",style="Explain from first principles",goals="Understand ATP")
        val prefs=Preferences(aiStudyProfile=profile);prefs.validate();assertEquals(profile,Portability.decode(Portability.encode(pack.copy(preferences=prefs))).preferences!!.aiStudyProfile)
        assertFalse(AiAuthoring.outgoing(request()).contains("University"))
        val included=request().copy(profileText=profile.text());assertTrue(AiAuthoring.outgoing(included).contains("Learning level: University"))
        assertNotEquals(request().digest(),included.digest());assertEquals("",AiStudyProfile().text())
        assertThrows(IllegalArgumentException::class.java){profile.copy(instructions="x".repeat(1501)).validate()}
    }
}
