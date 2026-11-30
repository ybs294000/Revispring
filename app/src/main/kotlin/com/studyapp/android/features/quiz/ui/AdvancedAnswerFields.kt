package com.studyapp.android.features.quiz.ui

import com.studyapp.android.core.ui.BoundedTextField
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.studyapp.android.core.ui.RichContent
import com.studyapp.android.core.ui.RichPreviewDialog
import com.studyapp.engine.*

@Composable fun AdvancedAnswerFields(q: Question,answer: Answer,locked: Boolean,change: (Answer)->Unit) {
    var choices by remember(q.id){mutableStateOf<List<Pair<String,String>>?>(null)}
    when(q.type) {
        QuestionType.NUMERICAL -> BoundedTextField(answer.text,{change(answer.copy(text=it))},label={Text("Numerical response")},supportingText={Text("Use a decimal point or scientific notation; enter the number only.")},readOnly=locked,modifier=Modifier.fillMaxWidth(),maxCharacters=128)
        QuestionType.FILL_BLANKS -> q.blanks.forEach {blank->BoundedTextField(answer.blanks[blank.id].orEmpty(),{change(answer.copy(blanks=answer.blanks+(blank.id to it)))},label={Text(blank.label)},readOnly=locked,modifier=Modifier.fillMaxWidth(),maxCharacters=1000)}
        QuestionType.MATCHING -> q.matching?.let {spec->
            val formatted=spec.right.any {RichDocument.needsWebRenderer(it.text)}
            if(formatted)OutlinedButton({choices=spec.right.mapIndexed {index,item->"Answer ${index+1}" to item.text}}){Text("Preview matching answers")}
            spec.left.forEachIndexed {index,left->
                RichContent(left.text)
                var expanded by remember(left.id){mutableStateOf(false)}
                val selected=spec.right.indexOfFirst {it.id==answer.matches[left.id]}
                val selectedOption=spec.right.getOrNull(selected)
                val label=selectedOption?.let {if(RichDocument.needsWebRenderer(it.text))"Answer ${selected+1}" else it.text} ?: "Choose answer"
                Box {OutlinedButton({expanded=true},enabled=!locked,modifier=Modifier.fillMaxWidth()){Text("Match ${index+1}: $label")}
                    DropdownMenu(expanded,{expanded=false}){
                        DropdownMenuItem(text={Text("Unanswered")},onClick={expanded=false;change(answer.copy(matches=answer.matches-left.id))})
                        spec.right.forEachIndexed {rightIndex,right->DropdownMenuItem(text={Text(if(RichDocument.needsWebRenderer(right.text))"Answer ${rightIndex+1} (formatted)" else right.text)},onClick={expanded=false;change(answer.copy(matches=answer.matches+(left.id to right.id)))})}
                    }
                }
                selectedOption?.takeIf {RichDocument.needsWebRenderer(it.text)}?.let {RichContent(it.text)}
            }
        }
        QuestionType.ORDERING -> {
            val order=answer.order.ifEmpty {q.options.map {it.id}}
            Text("Arrange the items, then confirm this order. You can change it until the answer is locked.")
            order.forEachIndexed {index,id->
                Column(Modifier.fillMaxWidth().testTag("order-slot:$id:$index")) {
                Text("Position ${index+1}",style=MaterialTheme.typography.labelLarge)
                RichContent(q.options.find {it.id==id}?.text.orEmpty())
                fun move(delta: Int){val next=order.toMutableList();next.removeAt(index);next.add((index+delta).coerceIn(0,next.size),id);change(answer.copy(order=next))}
                FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {OutlinedButton({move(-1)},enabled=!locked && index>0,modifier=Modifier.testTag("order-up:$id").semantics {contentDescription="Move item ${index+1} earlier"}){Text("Move item ${index+1} earlier")};OutlinedButton({move(1)},enabled=!locked && index<order.lastIndex,modifier=Modifier.testTag("order-down:$id").semantics {contentDescription="Move item ${index+1} later"}){Text("Move item ${index+1} later")}}
                }
            }
            OutlinedButton({change(answer.copy(order=order))},enabled=!locked){Text(if(answer.order.isEmpty())"Use this order" else "Order confirmed")}
        }
        QuestionType.DESCRIPTIVE -> {
            BoundedTextField(answer.text,{change(answer.copy(text=it))},label={Text("Written response")},minLines=6,readOnly=locked,modifier=Modifier.fillMaxWidth(),maxCharacters=20000)
            val words=answer.text.trim().split(Regex("\\s+")).count {it.isNotBlank()}
            q.descriptive?.let {Text("$words whitespace-separated words · target ${it.minimumWords}–${it.maximumWords}",style=MaterialTheme.typography.bodySmall)}
            Text("This answer is self-assessed against a model and rubric. Unassessed written responses remain pending after submission.",style=MaterialTheme.typography.bodySmall)
        }
        else -> Unit
    }
    choices?.let {RichPreviewDialog("Matching answers",it){choices=null}}
}
