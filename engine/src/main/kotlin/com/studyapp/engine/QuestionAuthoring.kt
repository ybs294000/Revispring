package com.studyapp.engine

/** Drafts can be incomplete; repository publication always calls Question.validate. */
object QuestionDrafts {
    fun hasAnswerSetup(q: Question): Boolean=q.options.any {it.text.isNotBlank()} || q.numerical?.let {it.expected.isNotBlank() || it.absoluteTolerance!="0" || it.relativeTolerancePercent!="0"}==true || q.blanks.any {b->b.accepted.any {it.isNotBlank()} || b.caseSensitive} || q.matching?.let {it.left.any {v->v.text.isNotBlank()} || it.right.any {v->v.text.isNotBlank()} || it.correct.isNotEmpty()}==true || q.descriptive?.modelAnswer?.isNotBlank()==true

    fun type(q: Question,type: QuestionType): Question {
        if(type==q.type)return q
        val options=when {type==QuestionType.TRUE_FALSE->listOf(Option(text="True"),Option(text="False"));type.isChoice || type==QuestionType.ORDERING->if(q.options.size>=2)q.options else listOf(Option(text=""),Option(text=""));else->emptyList()}
        return q.copy(type=type,options=options,correctIds=emptySet(),numerical=if(type==QuestionType.NUMERICAL)NumericalSpec("") else null,
            blanks=if(type==QuestionType.FILL_BLANKS)listOf(TextBlank(label="Answer",accepted=listOf(""))) else emptyList(),
            matching=if(type==QuestionType.MATCHING)MatchingSpec(listOf(Option(text=""),Option(text="")),listOf(Option(text=""),Option(text="")),emptyMap()) else null,
            correctOrder=if(type==QuestionType.ORDERING)options.map {it.id} else emptyList(),descriptive=if(type==QuestionType.DESCRIPTIVE)DescriptiveSpec("") else null)
    }
}
object QuestionText {
    fun correct(q: Question): String = when(q.type) {
        QuestionType.SINGLE,QuestionType.MULTIPLE,QuestionType.TRUE_FALSE->q.options.filter {it.id in q.correctIds}.joinToString("; "){it.text}
        QuestionType.NUMERICAL->q.numerical?.let {"${it.expected} (absolute tolerance ${it.absoluteTolerance}; relative tolerance ${it.relativeTolerancePercent}%)"}.orEmpty()
        QuestionType.FILL_BLANKS->q.blanks.joinToString("\n"){"${it.label}: ${it.accepted.joinToString(" / ")}"}
        QuestionType.MATCHING->q.matching?.let {spec->spec.left.joinToString("\n"){left->"${left.text} → ${spec.right.find {it.id==spec.correct[left.id]}?.text.orEmpty()}"}}.orEmpty()
        QuestionType.ORDERING->q.correctOrder.mapIndexed {index,id->"${index+1}. ${q.options.find {it.id==id}?.text.orEmpty()}"}.joinToString("\n")
        QuestionType.DESCRIPTIVE->q.descriptive?.modelAnswer.orEmpty()
    }
    fun response(q: Question,a: Answer): String {
        if(!a.hasResponse)return "Skipped"
        return when(q.type) {
            QuestionType.SINGLE,QuestionType.MULTIPLE,QuestionType.TRUE_FALSE->q.options.filter {it.id in a.selected}.joinToString("; "){it.text}
            QuestionType.NUMERICAL,QuestionType.DESCRIPTIVE->a.text
            QuestionType.FILL_BLANKS->q.blanks.joinToString("\n"){"${it.label}: ${a.blanks[it.id].orEmpty()}"}
            QuestionType.MATCHING->q.matching?.let {spec->spec.left.joinToString("\n"){left->"${left.text} → ${spec.right.find {it.id==a.matches[left.id]}?.text ?: "Unanswered"}"}}.orEmpty()
            QuestionType.ORDERING->a.order.mapIndexed {index,id->"${index+1}. ${q.options.find {it.id==id}?.text.orEmpty()}"}.joinToString("\n")
        }
    }
}

/** Re-check the current draft when an asynchronous image picker returns. */
object QuestionImages {
    fun append(q: Question,field: String,id: String,description: String): Question {
        fun text(value: String,limit: Int)=ImageMarkup.append(value,id,description,limit)
        fun options(rows: List<Option>,key: String): List<Option> {require(rows.any {it.id==key}) {"This answer item is no longer available"};return rows.map {if(it.id==key)it.copy(text=text(it.text,20000)) else it}}
        return when(field) {
            "prompt"->q.copy(prompt=text(q.prompt,100000))
            "explanation"->q.copy(explanation=text(q.explanation,100000))
            "hint"->q.copy(hint=text(q.hint,100000))
            "context"->q.copy(context=requireNotNull(q.context) {"The passage is no longer available"}.let {it.copy(id=newId(),text=text(it.text,100000))})
            "model"->q.copy(descriptive=requireNotNull(q.descriptive) {"The model answer is no longer available"}.let {it.copy(modelAnswer=text(it.modelAnswer,40000))})
            else->when {
                field.startsWith("option:")-> {require(q.type.isChoice || q.type==QuestionType.ORDERING);q.copy(options=options(q.options,field.removePrefix("option:")))}
                field.startsWith("match-left:")->q.copy(matching=requireNotNull(q.matching).let {it.copy(left=options(it.left,field.removePrefix("match-left:")))})
                field.startsWith("match-right:")->q.copy(matching=requireNotNull(q.matching).let {it.copy(right=options(it.right,field.removePrefix("match-right:")))})
                else->error("This image field is unavailable")
            }
        }
    }
}
