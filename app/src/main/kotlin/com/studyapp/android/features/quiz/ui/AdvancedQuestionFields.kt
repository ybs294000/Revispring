package com.studyapp.android.features.quiz.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.studyapp.android.core.ui.SwitchRow
import com.studyapp.engine.*

@Composable private fun MatchPicker(label: String,options: List<Option>,selected: String?,choose: (String)->Unit) {
    var expanded by remember {mutableStateOf(false)}
    Box {
        OutlinedButton({expanded=true},Modifier.fillMaxWidth()){Text("$label: ${options.find {it.id==selected}?.text?.takeIf {it.isNotBlank()} ?: "Choose answer"}")}
        DropdownMenu(expanded,{expanded=false}) {options.forEachIndexed {index,option->DropdownMenuItem(text={Text(option.text.ifBlank {"Answer ${index+1}"})},onClick={expanded=false;choose(option.id)})}}
    }
}
@Composable fun AdvancedQuestionFields(q: Question,update: (Question)->Unit) {
    q.numerical?.let {spec ->
        Text("Numerical answer",style=MaterialTheme.typography.titleMedium)
        Text("Use a decimal point or scientific notation. Either the absolute or relative tolerance may accept an answer.",style=MaterialTheme.typography.bodySmall)
        OutlinedTextField(spec.expected,{update(q.copy(numerical=spec.copy(expected=it.take(128))))},label={Text("Correct numerical answer")},modifier=Modifier.fillMaxWidth())
        OutlinedTextField(spec.absoluteTolerance,{update(q.copy(numerical=spec.copy(absoluteTolerance=it.take(128))))},label={Text("Absolute tolerance")},modifier=Modifier.fillMaxWidth())
        OutlinedTextField(spec.relativeTolerancePercent,{update(q.copy(numerical=spec.copy(relativeTolerancePercent=it.take(128))))},label={Text("Relative tolerance (%)")},modifier=Modifier.fillMaxWidth())
    }
    if(q.type==QuestionType.FILL_BLANKS) {
        Text("Blanks",style=MaterialTheme.typography.titleMedium)
        Text("Give each blank a label and one or more accepted answers, one per line.",style=MaterialTheme.typography.bodySmall)
        q.blanks.forEachIndexed {index,blank->
            fun change(next: TextBlank){update(q.copy(blanks=q.blanks.map {if(it.id==blank.id)next else it}))}
            OutlinedTextField(blank.label,{change(blank.copy(label=it.take(100)))},label={Text("Blank ${index+1} label")},modifier=Modifier.fillMaxWidth())
            OutlinedTextField(blank.accepted.joinToString("\n"),{change(blank.copy(accepted=it.split('\n').take(100).map {a->a.take(1000)}))},label={Text("Accepted answers for blank ${index+1}")},minLines=2,modifier=Modifier.fillMaxWidth())
            SwitchRow("Case sensitive for blank ${index+1}",blank.caseSensitive){change(blank.copy(caseSensitive=it))}
            if(q.blanks.size>1)TextButton({update(q.copy(blanks=q.blanks.filterNot {it.id==blank.id}))}){Text("Remove blank ${index+1}")}
        }
        OutlinedButton({update(q.copy(blanks=q.blanks+TextBlank(label="Blank ${q.blanks.size+1}",accepted=listOf(""))))},enabled=q.blanks.size<12){Text("Add blank")}
    }
    q.matching?.let {spec->
        Text("Matching items",style=MaterialTheme.typography.titleMedium)
        Text("Write both lists, then choose the correct match for every prompt. A target may be reused.",style=MaterialTheme.typography.bodySmall)
        spec.right.forEachIndexed {index,option->
            OutlinedTextField(option.text,{text->update(q.copy(matching=spec.copy(right=spec.right.map {if(it.id==option.id)it.copy(text=text.take(20000)) else it})))},label={Text("Matching answer ${index+1}")},modifier=Modifier.fillMaxWidth())
            if(spec.right.size>2)TextButton({update(q.copy(matching=spec.copy(right=spec.right.filterNot {it.id==option.id},correct=spec.correct.filterValues {it!=option.id})))}){Text("Remove matching answer ${index+1}")}
        }
        OutlinedButton({update(q.copy(matching=spec.copy(right=spec.right+Option(text=""))))},enabled=spec.right.size<12){Text("Add matching answer")}
        spec.left.forEachIndexed {index,option->
            OutlinedTextField(option.text,{text->update(q.copy(matching=spec.copy(left=spec.left.map {if(it.id==option.id)it.copy(text=text.take(20000)) else it})))},label={Text("Matching prompt ${index+1}")},modifier=Modifier.fillMaxWidth())
            MatchPicker("Correct match ${index+1}",spec.right,spec.correct[option.id]){update(q.copy(matching=spec.copy(correct=spec.correct+(option.id to it))))}
            if(spec.left.size>2)TextButton({update(q.copy(matching=spec.copy(left=spec.left.filterNot {it.id==option.id},correct=spec.correct-option.id)))}){Text("Remove matching prompt ${index+1}")}
        }
        OutlinedButton({update(q.copy(matching=spec.copy(left=spec.left+Option(text=""))))},enabled=spec.left.size<12){Text("Add matching prompt")}
    }
    if(q.type==QuestionType.ORDERING) {
        Text("Correct order",style=MaterialTheme.typography.titleMedium)
        Text("Arrange the answer here. Study sessions shuffle the displayed items.",style=MaterialTheme.typography.bodySmall)
        q.correctOrder.forEachIndexed {index,id->val option=q.options.first {it.id==id}
            OutlinedTextField(option.text,{text->update(q.copy(options=q.options.map {if(it.id==id)it.copy(text=text.take(20000)) else it}))},label={Text("Item ${index+1}")},modifier=Modifier.fillMaxWidth())
            fun move(delta: Int){val ids=q.correctOrder.toMutableList();val target=(index+delta).coerceIn(ids.indices);ids.removeAt(index);ids.add(target,id);update(q.copy(correctOrder=ids))}
            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                TextButton({move(-1)},enabled=index>0){Text("Earlier item ${index+1}")}
                TextButton({move(1)},enabled=index<q.correctOrder.lastIndex){Text("Later item ${index+1}")}
                if(q.options.size>2)TextButton({update(q.copy(options=q.options.filterNot {it.id==id},correctOrder=q.correctOrder-id))}){Text("Remove item ${index+1}")}
            }
        }
        OutlinedButton({val option=Option(text="");update(q.copy(options=q.options+option,correctOrder=q.correctOrder+option.id))},enabled=q.options.size<12){Text("Add ordered item")}
    }
    q.descriptive?.let {spec->
        Text("Descriptive assessment",style=MaterialTheme.typography.titleMedium)
        Text("Students compare their response with the model and rubric, then record a self-assessment. This does not produce an objective correctness claim.",style=MaterialTheme.typography.bodySmall)
        OutlinedTextField(spec.modelAnswer,{update(q.copy(descriptive=spec.copy(modelAnswer=it.take(40000))))},label={Text("Model answer")},minLines=4,modifier=Modifier.fillMaxWidth())
        var rubric by rememberSaveable(q.id){mutableStateOf(spec.rubric.joinToString("\n"))}
        OutlinedTextField(rubric,{rubric=it;update(q.copy(descriptive=spec.copy(rubric=it.split('\n').filter {s->s.isNotBlank()}.take(30).map {s->s.take(500)})))},label={Text("Rubric (one criterion per line)")},minLines=2,modifier=Modifier.fillMaxWidth())
        var minimum by rememberSaveable(q.id){mutableStateOf(spec.minimumWords.toString())};var maximum by rememberSaveable(q.id){mutableStateOf(spec.maximumWords.toString())}
        OutlinedTextField(minimum,{minimum=it;update(q.copy(descriptive=spec.copy(minimumWords=it.toIntOrNull() ?: -1)))},label={Text("Minimum word target")})
        OutlinedTextField(maximum,{maximum=it;update(q.copy(descriptive=spec.copy(maximumWords=it.toIntOrNull() ?: -1)))},label={Text("Maximum word target")})
        Text("Word targets are guidance; they do not automatically grade an answer.",style=MaterialTheme.typography.bodySmall)
    }
}
@Composable fun QuestionContextFields(q: Question,available: List<QuestionContext>,update: (Question)->Unit) {
    SwitchRow("Include a passage or case study",q.context!=null){update(q.copy(context=if(it)QuestionContext(title="",text="") else null))}
    q.context?.let {context->
        fun change(next: QuestionContext){update(q.copy(context=next.copy(id=newId())))}
        var menu by remember {mutableStateOf(false)}
        if(available.isNotEmpty())Box {OutlinedButton({menu=true}){Text("Use a saved passage")};DropdownMenu(menu,{menu=false}){available.distinctBy {it.id}.forEach {value->DropdownMenuItem(text={Text(value.title)},onClick={menu=false;update(q.copy(context=value))})}}}
        FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)){QuestionContextKind.entries.forEach {kind->FilterChip(context.kind==kind,{change(context.copy(kind=kind))},label={Text(if(kind==QuestionContextKind.PASSAGE)"Passage" else "Case study")})}}
        OutlinedTextField(context.title,{change(context.copy(title=it.take(300)))},label={Text("Passage title")},modifier=Modifier.fillMaxWidth())
        OutlinedTextField(context.text,{change(context.copy(text=it.take(100000)))},label={Text("Passage or case text")},minLines=4,modifier=Modifier.fillMaxWidth())
    }
}
