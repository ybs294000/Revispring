package com.studyapp.engine

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable enum class EditorKind(val target:ContentKind,val parent:ContentKind) {
    NOTE(ContentKind.NOTE,ContentKind.SUBJECT),QUESTION(ContentKind.QUESTION,ContentKind.QUIZ),CARD(ContentKind.CARD,ContentKind.DECK),QA(ContentKind.QA_PROMPT,ContentKind.QA_BANK)
}
@Serializable data class EditorDraft(
    val id:String,val kind:EditorKind,val target:ContentRef,val parent:ContentRef,val sourceVersion:String?,val label:String,
    val createdAt:Long,val text:TextJournal,val version:Int=1,
) {
    fun validate(){
        require(version==1 && id.matches(Regex("[A-Za-z0-9_-]{1,100}")) && validId(id) && validTime(createdAt))
        target.validate();parent.validate();require(target.kind==kind.target && parent.kind==kind.parent)
        require(sourceVersion==null || validMediaId(sourceVersion));require(label.length<=300);TextEdits.checkText(label);text.validate()
    }
    fun sameEditor(other:EditorDraft)=kind==other.kind && target==other.target && parent==other.parent
    fun sameIdentity(other:EditorDraft)=sameEditor(other) && id==other.id && createdAt==other.createdAt && sourceVersion==other.sourceVersion
}
/** Separate private format; these records are not library/import/backup entities. */
object DraftFormat {
    const val MAX_FILE_BYTES=16*1024*1024
    val json=Json(Portability.json){prettyPrint=false}
    fun encode(draft:EditorDraft):ByteArray {
        draft.validate();return json.encodeToString(draft).toByteArray(Charsets.UTF_8).also {require(it.size<=MAX_FILE_BYTES){"Draft file exceeds its storage budget"}}
    }
    fun decode(bytes:ByteArray):EditorDraft {
        require(bytes.size in 1..MAX_FILE_BYTES)
        val text=Charsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT).onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT).decode(java.nio.ByteBuffer.wrap(bytes)).toString()
        return json.decodeFromString<EditorDraft>(text).also(EditorDraft::validate)
    }
}
