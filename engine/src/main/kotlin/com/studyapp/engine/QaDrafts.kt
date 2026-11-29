package com.studyapp.engine

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

/** Raw authoring fields are private draft state, not canonical keyword/number values. */
@Serializable data class QaEditorForm(
    val bankId:String,
    val question:RecallQuestion,
    val requiredText:String=question.keywords.required.joinToString("\n"),
    val supportingText:String=question.keywords.supporting.joinToString("\n"),
    val thresholdText:String=question.keywords.threshold.toString(),
    val requiredEdited:Boolean=false,
    val supportingEdited:Boolean=false,
    val thresholdEdited:Boolean=false,
    val formVersion:Int=1,
)

object QaDrafts {
    fun version(question:RecallQuestion)=RecoveryDefinitions.hash(Portability.json.encodeToString(question))
    fun form(text:String)=DraftFormat.json.decodeFromString<QaEditorForm>(text).also {require(it.formVersion==1){"Unsupported Q&A draft form"}}
    fun encode(form:QaEditorForm)=DraftFormat.json.encodeToString(form)
    fun decode(draft:EditorDraft):RecallQuestion {
        draft.validate();require(draft.kind==EditorKind.QA)
        val form=form(draft.text.current);require(form.bankId==draft.parent.id && form.question.id==draft.target.id){"Draft prompt identity changed"}
        fun terms(text:String)=text.lines().map(String::trim).filter(String::isNotBlank)
        val keywords=form.question.keywords
        val threshold=if(form.thresholdEdited)form.thresholdText.toIntOrNull() ?: error("Enter a whole-number coverage threshold from 0 to 100") else keywords.threshold
        return form.question.copy(keywords=KeywordPolicy(
            if(form.requiredEdited)terms(form.requiredText) else keywords.required,
            if(form.supportingEdited)terms(form.supportingText) else keywords.supporting,
            threshold,
        ))
    }
    /** Apply only this prompt to the latest bank, retaining unrelated changes and child ordering. */
    fun prepare(pack:StudyPack,draft:EditorDraft):QaBank {
        Portability.validate(pack);val question=decode(draft)
        val bank=pack.qaBanks.find {it.id==draft.parent.id} ?: error("The Q&A bank is missing. Your draft is kept; save a copy into an available bank.")
        val current=bank.questions.find {it.id==question.id}
        require(if(draft.sourceVersion==null)current==null else current!=null && version(current)==draft.sourceVersion){"Saved prompt changed or was removed. Your draft is kept; save a copy or review the saved version."}
        if(draft.sourceVersion==null)require(!reserved(pack,draft.target)){"This prompt identity is retained in Trash/history. Save a copy with a new identity."}
        question.validate()
        return bank.copy(questions=if(current==null)bank.questions+question else bank.questions.map {if(it.id==question.id)question else it}).also {it.validate();Portability.validate(pack.copy(qaBanks=pack.qaBanks.map {old->if(old.id==it.id)it else old}))}
    }
    fun copy(pack:StudyPack,draft:EditorDraft,destination:ContentRef,id:String):QaBank {
        Portability.validate(pack);destination.validate();require(destination.kind==ContentKind.QA_BANK && validId(id) && id!=draft.target.id)
        require(pack.qaBanks.none {bank->bank.questions.any {it.id==id}} && !reserved(pack,ContentRef(ContentKind.QA_PROMPT,id))){"Choose a new prompt identity"}
        val bank=pack.qaBanks.find {it.id==destination.id} ?: error("Choose an available Q&A bank")
        val question=decode(draft).copy(id=id);question.validate()
        return bank.copy(questions=bank.questions+question).also {it.validate();Portability.validate(pack.copy(qaBanks=pack.qaBanks.map {old->if(old.id==it.id)it else old}))}
    }
    private fun reserved(pack:StudyPack,ref:ContentRef)=
        pack.workspace.trash.any {ref in it.removed} || pack.workspace.editorSaves.any {it.created==ref} || pack.workspace.recoveryEvents.any {it.root==ref} ||
            pack.learningEvents.any {it.snapshot.itemId==ref.id && it.snapshot.kind==LearningKind.QA}
}
