package com.studyapp.engine

import org.jsoup.parser.Parser

/** Private form inspection never canonicalises incomplete user fields. */
object DraftForms {
    fun label(value:String,limit:Int=300):String {
        require(limit>=0);var end=minOf(value.length,limit)
        if(end>0 && end<value.length && Character.isHighSurrogate(value[end-1]) && Character.isLowSurrogate(value[end]))end--
        return value.substring(0,end)
    }
    fun label(kind:EditorKind,text:String):String=when(kind){
        EditorKind.NOTE->label(NoteDrafts.form(text).note.title)
        EditorKind.QA->label(QaDrafts.form(text).question.prompt)
        EditorKind.QUESTION->label(QuestionEditorDrafts.form(text).question.prompt)
        EditorKind.CARD->label(CardEditorDrafts.form(text).source.front)
    }
    fun checkIdentity(kind:EditorKind,text:String,target:ContentRef,parent:ContentRef){
        require(target.kind==kind.target && parent.kind==kind.parent)
        when(kind){
            EditorKind.NOTE->NoteDrafts.form(text).note.let {require(it.id==target.id && it.subjectId==parent.id){"Draft note identity changed"}}
            EditorKind.QUESTION->QuestionEditorDrafts.form(text).let {require(it.question.id==target.id && it.quizId==parent.id){"Draft question identity changed"}}
            EditorKind.QA->QaDrafts.form(text).let {require(it.question.id==target.id && it.bankId==parent.id){"Draft prompt identity changed"}}
            EditorKind.CARD->CardEditorDrafts.form(text).let {require(it.cardId==target.id && it.deckId==parent.id){"Draft card identity changed"}}
        }
    }
    fun media(record:EditorDraft):Set<String> {
        record.validate();val refs=linkedSetOf<String>()
        fun inspect(text:String){
            checkIdentity(record.kind,text,record.target,record.parent)
            val fields=when(record.kind){
                EditorKind.NOTE->listOf(NoteDrafts.form(text).note.markdown)
                EditorKind.QA->QaDrafts.form(text).question.let {listOf(it.prompt,it.answer)}
                EditorKind.QUESTION->QuestionEditorDrafts.fields(QuestionEditorDrafts.form(text))
                EditorKind.CARD->CardEditorDrafts.fields(CardEditorDrafts.form(text))
            }
            fields.forEach {refs+=DraftMedia.references(it)};require(refs.size<=10000){"Draft references too many images"}
        }
        inspect(record.text.current);var text=record.text.current
        record.text.undo.asReversed().forEach {text=it.backward(text);inspect(text)}
        text=record.text.current;record.text.redo.asReversed().forEach {text=it.forward(text);inspect(text)}
        return refs
    }
}

/** Conservative reachability: even malformed/renderer-oversized work must remain repairable. */
object DraftMedia {
    private val reference=Regex("media:([a-f0-9]{64})(?![a-f0-9])",RegexOption.IGNORE_CASE)
    private val escapedPunctuation=Regex("\\\\([!\"#$%&'()*+,./:;<=>?@\\[\\]\\^_`{|}~\\\\-])")
    fun references(source:String):Set<String> {
        if(!source.contains("media",true) && !source.contains("&#"))return emptySet()
        val result=linkedSetOf<String>()
        // Over-retain literal/code references until close rather than imposing rendering limits on unfinished work.
        var plain=source
        repeat(2){plain=Parser.unescapeEntities(escapedPunctuation.replace(plain){it.groupValues[1]},false)}
        reference.findAll(plain).forEach {result+=it.groupValues[1].lowercase();require(result.size<=10000){"Draft references too many images"}}
        return result
    }
}
