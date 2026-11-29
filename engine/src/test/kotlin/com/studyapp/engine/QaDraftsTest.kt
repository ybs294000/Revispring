package com.studyapp.engine

import org.junit.Assert.*
import org.junit.Test
import kotlinx.serialization.encodeToString

class QaDraftsTest {
    private val q=RecallQuestion("q","What transfers energy?","ATP transfers energy.",KeywordPolicy(listOf("ATP"),listOf("energy"),60))
    private val other=RecallQuestion("other","Explain diffusion","Particles move down a gradient.")
    private val bank=QaBank("bank","s",title="Cells",questions=listOf(q,other))
    private val pack=StudyPack(subjects=listOf(Subject("s","Biology")),qaBanks=listOf(bank,QaBank("dest","s",title="Rescued work")))
    private fun draft(form:QaEditorForm=QaEditorForm("bank",q),version:String?=QaDrafts.version(q))=EditorDraft("private-qa",EditorKind.QA,ContentRef(ContentKind.QA_PROMPT,form.question.id),ContentRef(ContentKind.QA_BANK,form.bankId),version,"Prompt",100,TextEdits.fresh(QaDrafts.encode(form),100))
    @Test fun rawNumbersAndKeywordSeparatorsRoundTripUndoAndRejectCanonicalSave(){
        val form=QaEditorForm("bank",q,requiredText="ATP\n\n",thresholdText="-",requiredEdited=true,thresholdEdited=true)
        val d=draft(form);assertEquals(form,QaDrafts.form(DraftFormat.decode(DraftFormat.encode(d)).text.current))
        assertThrows(IllegalStateException::class.java){QaDrafts.prepare(pack,d)}
        val changed=TextEdits.change(d.text,QaDrafts.encode(form.copy(thresholdText="75")),200,"threshold")
        assertEquals(form,QaDrafts.form(TextEdits.undo(changed,300).current))
        val saved=QaDrafts.prepare(pack,d.copy(text=changed));assertEquals(75,saved.questions.first().keywords.threshold);assertEquals(listOf("ATP"),saved.questions.first().keywords.required)
    }
    @Test fun targetUpdateRetainsUnrelatedConcurrentChangesAndOrdering(){
        val concurrent=bank.copy(title="Renamed bank",questions=listOf(other.copy(answer="Later saved answer"),q))
        val latest=pack.copy(qaBanks=listOf(concurrent));val d=draft(QaEditorForm("bank",q.copy(answer="My edited answer")))
        val saved=QaDrafts.prepare(latest,d);assertEquals("Renamed bank",saved.title);assertEquals(listOf("other","q"),saved.questions.map {it.id});assertEquals("Later saved answer",saved.questions.first().answer);assertEquals("My edited answer",saved.questions.last().answer)
    }
    @Test fun sourceConflictRemovalAndMissingParentRejectWithoutLosingTheForm(){
        val d=draft();val conflicting=pack.copy(qaBanks=listOf(bank.copy(questions=listOf(q.copy(answer="Changed"),other))))
        assertThrows(IllegalArgumentException::class.java){QaDrafts.prepare(conflicting,d)}
        assertThrows(IllegalArgumentException::class.java){QaDrafts.prepare(pack.copy(qaBanks=listOf(bank.copy(questions=listOf(other)))),d)}
        assertThrows(IllegalStateException::class.java){QaDrafts.prepare(pack.copy(qaBanks=emptyList()),d)}
        assertEquals(q,QaDrafts.decode(d));assertEquals(q,QaDrafts.form(d.text.current).question)
    }
    @Test fun copyRescuesWorkIntoAnExplicitBankWithFreshIdentityAndPreservesTheSource(){
        val d=draft(QaEditorForm("bank",q.copy(answer="Unfinished answer")))
        val copied=QaDrafts.copy(pack,d,ContentRef(ContentKind.QA_BANK,"dest"),"new-q")
        assertEquals("new-q",copied.questions.single().id);assertEquals("Unfinished answer",copied.questions.single().answer);assertEquals(q,pack.qaBanks.first().questions.first())
        assertThrows(IllegalArgumentException::class.java){QaDrafts.copy(pack,d,ContentRef(ContentKind.QA_BANK,"dest"),"other")}
        assertThrows(IllegalStateException::class.java){QaDrafts.copy(pack,d,ContentRef(ContentKind.QA_BANK,"missing"),"new-q")}
        assertEquals("new-q",QaDrafts.copy(pack.copy(qaBanks=pack.qaBanks.filter {it.id!="bank"}),d,ContentRef(ContentKind.QA_BANK,"dest"),"new-q").questions.single().id)
    }
    @Test fun unchangedMultilineKeywordsArePreservedWhenEditingOnlyTheAnswerOrThreshold(){
        val initial=q.copy(keywords=KeywordPolicy(listOf("ATP\ntransfer"),listOf("energy"),60))
        val body=draft(QaEditorForm("bank",initial.copy(answer="Changed explanation")),QaDrafts.version(initial))
        assertEquals(listOf("ATP\ntransfer"),QaDrafts.decode(body).keywords.required)
        val threshold=QaEditorForm("bank",initial,thresholdText="75",thresholdEdited=true)
        assertEquals(listOf("ATP\ntransfer"),QaDrafts.decode(draft(threshold)).keywords.required)
        assertEquals(75,QaDrafts.decode(draft(threshold)).keywords.threshold)
        assertThrows(IllegalArgumentException::class.java){QaDrafts.form(QaDrafts.encode(threshold.copy(formVersion=2)))}
        assertThrows(IllegalArgumentException::class.java){QaDrafts.decode(body.copy(parent=ContentRef(ContentKind.QA_BANK,"wrong")))}
    }
    @Test fun genericCopyReceiptsValidateDestinationAndRoundTripWithoutChangingLegacyNoteReceipts(){
        val d=draft();val receipt=EditorSaveReceipt("op",d.id,d.kind,d.target,d.parent,0,d.text.digest,d.sourceVersion,"a".repeat(64),200,ContentRef(ContentKind.QA_PROMPT,"new-q"),copyParent=ContentRef(ContentKind.QA_BANK,"dest"))
        receipt.validate();assertEquals(receipt,DraftFormat.json.decodeFromString<EditorSaveReceipt>(DraftFormat.json.encodeToString(receipt)))
        assertThrows(IllegalArgumentException::class.java){receipt.copy(copyParent=null).validate()}
        assertThrows(IllegalArgumentException::class.java){receipt.copy(copyParent=ContentRef(ContentKind.SUBJECT,"s")).validate()}
        assertThrows(IllegalArgumentException::class.java){receipt.copy(created=d.target).validate()}
        assertTrue(receipt.matches(d));assertTrue(SelectedBundle.select(pack.copy(workspace=StudyWorkspace(editorSaves=listOf(receipt))),BundleSelection(subjectIds=setOf("s"))).workspace.editorSaves.isEmpty())
    }
    @Test fun sharedDraftMediaPreservesUndoRedoAndRejectsHistoryIdentityChanges(){
        val image="a".repeat(64);val first=QaEditorForm("bank",q.copy(answer="![Figure](media:$image)"));val d=draft(first)
        val text=TextEdits.change(d.text,QaDrafts.encode(first.copy(question=first.question.copy(answer="Removed image"))),200,"answer")
        assertEquals(setOf(image),DraftForms.media(d.copy(text=text)));assertEquals(setOf(image),DraftForms.media(d.copy(text=TextEdits.undo(text,300))))
        val bad=TextEdits.change(d.text,QaDrafts.encode(first.copy(bankId="other-bank")),200,"bad")
        assertThrows(IllegalArgumentException::class.java){DraftForms.media(d.copy(text=bad))}
        assertEquals("Prompt",DraftForms.label(EditorKind.QA,QaDrafts.encode(first.copy(question=q.copy(prompt="Prompt")))))
    }
    @Test fun conservativeMediaScannerKeepsRepairableOversizedAndEscapedContent(){
        val image="a".repeat(64);val source=("\u0024x\u0024 ").repeat(501)+"![Figure](media:$image)"
        assertEquals(setOf(image),DraftMedia.references(source))
        assertEquals(setOf(image),DraftMedia.references("![Figure](media\\:$image)"))
        assertEquals(setOf(image),DraftMedia.references("<img src=\"m&#101;dia&#58;$image\">"))
        assertEquals(setOf(image),DraftMedia.references("x".repeat(210000)+"![Figure](media:$image)"))
        assertTrue(DraftMedia.references("No local images here").isEmpty())
        assertEquals("x",DraftForms.label("x😀",2))
    }
    @Test fun explicitCopyRequestsValidateTheirKindAndOptionalNoteTitle(){
        EditorCopy(ContentRef(ContentKind.QA_BANK,"dest")).validate(EditorKind.QA)
        EditorCopy(ContentRef(ContentKind.SUBJECT,"s"),"Rescued note").validate(EditorKind.NOTE)
        assertThrows(IllegalArgumentException::class.java){EditorCopy(ContentRef(ContentKind.QA_BANK,"dest"),"Not a prompt title").validate(EditorKind.QA)}
        assertThrows(IllegalArgumentException::class.java){EditorCopy(ContentRef(ContentKind.SUBJECT,"s")).validate(EditorKind.NOTE)}
        assertThrows(IllegalArgumentException::class.java){EditorCopy(ContentRef(ContentKind.SUBJECT,"s")).validate(EditorKind.QA)}
    }
}
