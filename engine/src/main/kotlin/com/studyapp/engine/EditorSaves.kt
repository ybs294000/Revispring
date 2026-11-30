package com.studyapp.engine

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*

@Serializable data class EditorSaveReceipt(
    val id:String,val draftId:String,val kind:EditorKind,val target:ContentRef,val parent:ContentRef,
    val revision:Long,val payloadDigest:String,val sourceVersion:String?,val savedVersion:String,val at:Long,
    val created:ContentRef=target,val copyTitle:String?=null,val copySubject:String?=null,val copyParent:ContentRef?=null,
) {
    fun validate(){
        copyTitle?.let(TextEdits::checkText);created.validate();target.validate();parent.validate();copyParent?.validate()
        require(created.kind==kind.target && target.kind==kind.target && parent.kind==kind.parent)
        if(created==target)require(copyTitle==null && copySubject==null && copyParent==null)
        else if(kind==EditorKind.NOTE){
            require(copyTitle!=null && copyTitle.isNotBlank() && copyTitle.length<=300 && copySubject?.let(::validId)==true)
            require(copyParent==null || copyParent==ContentRef(ContentKind.SUBJECT,copySubject))
        }else if(kind==EditorKind.CARD && copyParent==null)require(copyTitle==null && copySubject==null)
        else require(copyTitle==null && copySubject==null && copyParent?.kind==kind.parent)
        require(validId(id) && validId(draftId) && revision>=0 && validTime(at))
        require(validMediaId(payloadDigest) && validMediaId(savedVersion) && (sourceVersion==null || validMediaId(sourceVersion)))
    }
    fun matches(draft:EditorDraft)=draftId==draft.id && kind==draft.kind && target==draft.target && parent==draft.parent && revision==draft.text.revision && payloadDigest==draft.text.digest && sourceVersion==draft.sourceVersion
}
object EditorSaves {
    fun merge(left:List<EditorSaveReceipt>,right:List<EditorSaveReceipt>):List<EditorSaveReceipt>{
        require(left.size<=1000 && left.map {it.id}.distinct().size==left.size && right.map {it.id}.distinct().size==right.size);left.forEach {it.validate()}
        val result=left.associateBy {it.id}.toMutableMap();right.forEach {it.validate();require(result[it.id]==null || result[it.id]==it){"Conflicting editor save acknowledgement"};result[it.id]=it};return result.values.toList().takeLast(1000)
    }
}
@Serializable data class NoteEditorForm(val note:Note,val tagsText:String=note.tags.joinToString(", "),val formVersion:Int=1,val tagsEdited:Boolean=tagsText!=note.tags.joinToString(", "))
object NoteDrafts {
    fun form(text:String):NoteEditorForm {
        val value=DraftFormat.json.parseToJsonElement(text).jsonObject
        return (if("formVersion" in value || "note" in value)DraftFormat.json.decodeFromJsonElement<NoteEditorForm>(value) else NoteEditorForm(DraftFormat.json.decodeFromJsonElement<Note>(value))).also {require(it.formVersion==1){"Unsupported note draft form"}}
    }
    fun encode(form:NoteEditorForm)=DraftFormat.json.encodeToString(form)

    fun version(note:Note)=RecoveryDefinitions.hash(Portability.json.encodeToString(note))
    fun decode(draft:EditorDraft):Note {
        draft.validate();require(draft.kind==EditorKind.NOTE)
        val form=form(draft.text.current)
        return form.note.copy(tags=if(form.tagsEdited)form.tagsText.split(',').map(String::trim).filter(String::isNotBlank) else form.note.tags).also {require(it.id==draft.target.id && it.subjectId==draft.parent.id){"Draft note identity changed"}}
    }
    fun prepare(pack:StudyPack,draft:EditorDraft,now:Long):Note {
        Portability.validate(pack);require(validTime(now));val note=decode(draft);val current=pack.notes.find {it.id==note.id}
        require(if(draft.sourceVersion==null)current==null else current!=null && version(current)==draft.sourceVersion){"Saved note changed or was removed. Your draft is kept; save a copy or review the saved version."}
        if(draft.sourceVersion==null){val ref=draft.target
            require(pack.workspace.trash.none {ref in it.removed} && pack.workspace.editorSaves.none {it.created==ref} && pack.workspace.recoveryEvents.none {it.root==ref} && pack.learningEvents.none {it.snapshot.itemId==ref.id && it.snapshot.kind in listOf(LearningKind.NOTE,LearningKind.SHEET)}){"This note identity is retained in Trash/history. Save a copy with a new identity."}
        }
        return note.copy(updatedAt=now).also {it.validate();require(pack.subjects.any {s->s.id==it.subjectId}){"The subject is missing. Choose a new subject for a copy."};require(it.chapterId==null || pack.chapters.any {u->u.id==it.chapterId && u.subjectId==it.subjectId}){"The chapter is missing or moved. Review the draft chapter before saving."}}
    }
}

/** An explicit copy destination; only note copies accept a replacement title. */
data class EditorCopy(val parent:ContentRef,val title:String?=null){
    fun validate(kind:EditorKind){parent.validate();require(parent.kind==kind.parent);if(kind==EditorKind.NOTE){require(title!=null && title.isNotBlank() && title.length<=300);TextEdits.checkText(title)}else require(title==null)}
}
