package com.studyapp.engine

import java.math.BigDecimal
import java.math.RoundingMode
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

/** Incomplete input belongs to a private form, never an invented canonical numeric value. */
@Serializable data class QuestionEditorForm(
    val quizId:String,val question:Question,
    val overrideEnabled:Boolean=question.marking!=null,
    val correctText:String=QuestionEditorDrafts.points(question.marking?.correct ?: 1000),
    val wrongText:String=QuestionEditorDrafts.points(question.marking?.wrong ?: 0),
    val hintPenaltyText:String=QuestionEditorDrafts.points(question.marking?.hintPenalty ?: 0),
    val blankTexts:Map<String,String> = emptyMap(),
    val rubricText:String=question.descriptive?.rubric?.joinToString("\n").orEmpty(),val rubricEdited:Boolean=false,
    val minimumText:String=(question.descriptive?.minimumWords ?: 0).toString(),
    val maximumText:String=(question.descriptive?.maximumWords ?: 10000).toString(),
    val wordTargetsEdited:Boolean=false,val formVersion:Int=1,
) {
    fun blankText(id:String)=blankTexts[id] ?: question.blanks.single {it.id==id}.accepted.joinToString("\n")
}

object QuestionEditorDrafts {
    fun points(value:Long)=BigDecimal.valueOf(value,3).stripTrailingZeros().toPlainString()
    fun version(question:Question)=RecoveryDefinitions.hash(Portability.json.encodeToString(question))
    fun initial(quiz:Quiz,question:Question)=QuestionEditorForm(quiz.id,question).let {form->
        val marking=question.marking ?: quiz.config.marking
        form.copy(correctText=points(marking.correct),wrongText=points(marking.wrong),hintPenaltyText=points(marking.hintPenalty))
    }
    fun form(text:String)=DraftFormat.json.decodeFromString<QuestionEditorForm>(text).also(::checkForm)
    fun encode(form:QuestionEditorForm):String {checkForm(form);return DraftFormat.json.encodeToString(form)}
    fun fields(form:QuestionEditorForm):List<String> {
        val q=form.question
        return listOf(form.correctText,form.wrongText,form.hintPenaltyText,form.rubricText,form.minimumText,form.maximumText)+form.blankTexts.values+
            listOf(q.prompt,q.explanation,q.hint)+q.options.map {it.text}+q.blanks.flatMap {listOf(it.label)+it.accepted}+
            q.matching?.let {it.left.map {o->o.text}+it.right.map {o->o.text}}.orEmpty()+
            q.context?.let {listOf(it.title,it.text)}.orEmpty()+q.descriptive?.let {listOf(it.modelAnswer)+it.rubric}.orEmpty()+
            q.numerical?.let {listOf(it.expected,it.absoluteTolerance,it.relativeTolerancePercent)}.orEmpty()
    }
    private fun checkForm(form:QuestionEditorForm){
        require(form.formVersion==1){"Unsupported question draft form"};require(validId(form.quizId) && validId(form.question.id))
        require(form.blankTexts.size<=12 && form.blankTexts.keys.all {id->form.question.blanks.any {it.id==id}})
        fields(form).forEach(TextEdits::checkText)
    }
    fun changeType(form:QuestionEditorForm,type:QuestionType):QuestionEditorForm {
        if(type==form.question.type)return form
        val next=QuestionDrafts.type(form.question,type)
        return form.copy(question=next,blankTexts=emptyMap(),rubricText=next.descriptive?.rubric?.joinToString("\n").orEmpty(),rubricEdited=false,
            minimumText=(next.descriptive?.minimumWords ?: 0).toString(),maximumText=(next.descriptive?.maximumWords ?: 10000).toString(),wordTargetsEdited=false)
    }
    fun decode(draft:EditorDraft):Question {
        draft.validate();require(draft.kind==EditorKind.QUESTION)
        val form=form(draft.text.current);require(form.quizId==draft.parent.id && form.question.id==draft.target.id){"Draft question identity changed"}
        fun points(text:String,label:String):Long=runCatching {require(text.length<=64);requireNotNull(boundedDecimal(text)).setScale(3,RoundingMode.UNNECESSARY).movePointRight(3).longValueExact()}.getOrElse {error("Enter valid $label with at most three decimal places")}
        fun whole(text:String,label:String)=text.toIntOrNull() ?: error("Enter a whole-number $label")
        fun lines(text:String)=text.lines().map(String::trim).filter(String::isNotBlank)
        val marking=if(form.overrideEnabled)Marking(points(form.correctText,"correct points"),points(form.wrongText,"wrong points"),points(form.hintPenaltyText,"hint penalty")) else null
        return form.question.copy(marking=marking,
            blanks=form.question.blanks.map {blank->form.blankTexts[blank.id]?.let {blank.copy(accepted=lines(it))} ?: blank},
            descriptive=form.question.descriptive?.let {spec->spec.copy(rubric=if(form.rubricEdited)lines(form.rubricText) else spec.rubric,
                minimumWords=if(form.wordTargetsEdited)whole(form.minimumText,"minimum word target") else spec.minimumWords,
                maximumWords=if(form.wordTargetsEdited)whole(form.maximumText,"maximum word target") else spec.maximumWords)},
        ).also {it.validate()}
    }
    fun prepare(pack:StudyPack,draft:EditorDraft):Quiz {
        Portability.validate(pack);val question=decode(draft)
        val quiz=pack.quizzes.find {it.id==draft.parent.id} ?: error("The quiz is missing. Your draft is kept; save a copy into an available quiz.")
        val current=quiz.questions.find {it.id==question.id}
        require(if(draft.sourceVersion==null)current==null else current!=null && version(current)==draft.sourceVersion){"Saved question changed or was removed. Your draft is kept; save a copy or review the saved version."}
        if(draft.sourceVersion==null)require(!reserved(pack,question.id)){"This question identity is retained in Trash/history. Save a copy with a new identity."}
        val next=quiz.copy(questions=if(current==null)quiz.questions+question else quiz.questions.map {if(it.id==question.id)question else it})
        Portability.validate(pack.copy(quizzes=pack.quizzes.map {if(it.id==next.id)next else it}));return next
    }
    fun copy(pack:StudyPack,draft:EditorDraft,destination:ContentRef,id:String,nextId:()->String=::newId):Quiz {
        Portability.validate(pack);destination.validate();require(destination.kind==ContentKind.QUIZ && validId(id) && id!=draft.target.id)
        require(pack.quizzes.none {q->q.questions.any {it.id==id}} && !reserved(pack,id)){"Choose a new question identity"}
        val quiz=pack.quizzes.find {it.id==destination.id} ?: error("Choose an available quiz")
        val original=decode(draft)
        fun ids(q:Question)=listOf(q.id)+q.options.map {it.id}+q.blanks.map {it.id}+q.matching?.let {it.left.map {o->o.id}+it.right.map {o->o.id}}.orEmpty()+listOfNotNull(q.context?.id)
        val used=(pack.quizzes.flatMap {it.questions.flatMap(::ids)}+pack.attempts.flatMap {it.questions.flatMap(::ids)}+
            pack.workspace.trash.flatMap {snapshot->snapshot.content.quizzes.flatMap {it.questions.flatMap(::ids)}}).toMutableSet()
        require(used.add(id)){"Choose a fresh question identity"}
        // Child identities are fresh too: answers, history and shared passages must not alias the source.
        fun fresh()=nextId().also {require(validId(it) && used.add(it)){"Choose fresh answer identities"}}
        val options=original.options.associate {it.id to fresh()}
        val matching=original.matching?.let {spec->
            val left=spec.left.associate {it.id to fresh()};val right=spec.right.associate {it.id to fresh()}
            spec.copy(left=spec.left.map {it.copy(id=left.getValue(it.id))},right=spec.right.map {it.copy(id=right.getValue(it.id))},correct=spec.correct.map {left.getValue(it.key) to right.getValue(it.value)}.toMap())
        }
        val question=original.copy(id=id,options=original.options.map {it.copy(id=options.getValue(it.id))},correctIds=original.correctIds.map {options.getValue(it)}.toSet(),
            correctOrder=original.correctOrder.map {options.getValue(it)},blanks=original.blanks.map {it.copy(id=fresh())},matching=matching,context=original.context?.let {it.copy(id=fresh())})
        return quiz.copy(questions=quiz.questions+question).also {next->Portability.validate(pack.copy(quizzes=pack.quizzes.map {if(it.id==next.id)next else it}))}
    }
    private fun reserved(pack:StudyPack,id:String):Boolean {
        val ref=ContentRef(ContentKind.QUESTION,id)
        return pack.attempts.any {a->a.questions.any {it.id==id}} || pack.workspace.trash.any {ref in it.removed} ||
            pack.workspace.editorSaves.any {it.created==ref} || pack.workspace.recoveryEvents.any {it.root==ref}
    }
}
