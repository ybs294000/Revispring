package com.studyapp.android.features.quiz.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studyapp.android.core.ui.*
import com.studyapp.android.features.app.*
import com.studyapp.engine.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable fun PracticeAssessment(q: Question,answer: Answer,save: (Int)->Unit) {
    var percent by rememberSaveable(q.id){mutableStateOf(answer.selfMarkPermille?.let {AssessmentScores.percent(it)}.orEmpty())}
    OutlinedTextField(percent,{percent=it.take(6)},label={Text("Self-assessment percent (0–100)")},supportingText={Text("Compare your response with the model and rubric. This is your own assessment.")},modifier=Modifier.fillMaxWidth())
    Button({AssessmentScores.parsePercent(percent)?.let(save)},enabled=AssessmentScores.parsePercent(percent)!=null){Text("Record practice self-assessment")}
}
private data class ResultView(val result: Result,val answers: Map<String,Answer>,val grades: Map<String,Grade>)
@Composable fun ResultScreen(a: Attempt,state: AppState,vm: AppViewModel,open: (String)->Unit) {
    val revisions=state.library.workspace.assessments.filter {it.attemptId==a.id}
    var original by rememberSaveable(a.id){mutableStateOf(false)}
    var assessing by rememberSaveable(a.id){mutableStateOf<String?>(null)}
    var calculationError by remember {mutableStateOf(false)}
    val computed by produceState<ResultView?>(null,a,revisions,original) {
        calculationError=false;value=null
        try {value=withContext(Dispatchers.Default) {
            if(original || revisions.isEmpty())ResultView(Grading.result(a),a.answers,a.gradeSnapshots.ifEmpty {a.questions.associate {it.id to Grading.question(it,a.answers[it.id] ?: Answer(),a.config)}})
            else ResultView(AssessmentHistory.result(a,revisions),AssessmentHistory.answers(a,revisions),AssessmentHistory.grades(a,revisions))
        }}catch(cancelled: kotlinx.coroutines.CancellationException){throw cancelled}catch(_: Exception){calculationError=true;value=null}
    }
    val view=computed
    if(view==null){Column(Modifier.padding(20.dp)){PageTitle("Quiz complete",a.title);if(calculationError)Text("Could not calculate this review. Your saved attempt has not been changed.") else CircularProgressIndicator()};return}
    val result=view.result
    val retry=view.grades.values.any {!it.correct && !it.pending}
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        item {PageTitle("Quiz complete",a.title)}
        item {Surface(color=MaterialTheme.colorScheme.primaryContainer,shape=MaterialTheme.shapes.large) {Column(Modifier.fillMaxWidth().padding(20.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Text("${points(result.earned)} / ${points(result.maximum)} points",style=MaterialTheme.typography.headlineSmall)
            Text("${"%.1f".format(result.percent)}% · ${if(result.pending>0)"Pending self-assessment" else if(result.selfAssessed>0){if(result.passed)"Passes threshold with self-assessment" else "Below threshold including self-assessment"} else if(result.passed)"Passed" else "Below passing score"}")
            if(result.pending==0 && result.selfAssessed==0)Text("${result.correct} correct · ${a.questions.size-result.correct-result.skipped} incorrect · ${result.skipped} skipped")
            else Text("${result.correct} full credit · ${result.skipped} skipped · ${result.pending} pending · ${result.selfAssessed} self-assessed")
        }}}
        if(result.selfAssessed>0)item {Text("Includes your own descriptive assessments; these are separate from objective quiz accuracy.",style=MaterialTheme.typography.bodySmall)}
        item {Text("Completed ${date(a.finishedAt ?: a.startedAt)}",style=MaterialTheme.typography.bodySmall)}
        if(revisions.isNotEmpty())item {OutlinedButton({original=!original}){Text(if(original)"Show latest self-assessed result" else "View original completion result")};Text(if(original)"Original immutable completion snapshot" else "Includes appended self-assessment history",style=MaterialTheme.typography.bodySmall)}
        if(retry && !original)item {Button({vm.retry(a.id){open("attempt/$it")}},Modifier.fillMaxWidth()){Text("Retry incorrect & skipped")}}
        if(result.pending>0)item {Text("Written responses below are waiting for your assessment. Their original completion snapshot stays unchanged.")}
        item {Text("Answer review",style=MaterialTheme.typography.titleLarge)}
        items(a.questions,key={it.id}) {q->OutlinedCard(Modifier.fillMaxWidth()) {Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            q.context?.let {Text(it.title,style=MaterialTheme.typography.labelLarge);RichContent(it.text)}
            RichContent(q.prompt,style=MaterialTheme.typography.titleMedium)
            val answer=view.answers[q.id] ?: Answer()
            RichContent("Your answer: "+QuestionText.response(q,answer))
            AnswerFeedback(q,answer,a.config,view.grades[q.id])
            if(q.type==QuestionType.DESCRIPTIVE && answer.text.isNotBlank()) {
                OutlinedButton({assessing=q.id}){Text("Assess written response")}
                val history=revisions.filter {it.questionId==q.id}.sortedByDescending {it.sequence}
                if(history.isNotEmpty())Text("Self-assessment history",style=MaterialTheme.typography.titleSmall)
                history.forEach {record->Text("Revision ${record.sequence} · ${AssessmentScores.percent(record.scorePermille)}% · ${date(record.at)}");if(record.comment.isNotBlank())Text(record.comment)}
            }
        }}}
    }
    assessing?.let {id->a.questions.find {it.id==id}?.let {q->AssessmentDialog(a,q,revisions.filter {it.questionId==id},vm){assessing=null}}}
}
@Composable private fun AssessmentDialog(a: Attempt,q: Question,history: List<AssessmentRevision>,vm: AppViewModel,dismiss: ()->Unit) {
    val expected=rememberSaveable(a.id,q.id){history.maxOfOrNull {it.sequence} ?: 0}
    var percent by rememberSaveable(a.id,q.id){mutableStateOf("")};var comment by rememberSaveable(a.id,q.id){mutableStateOf("")}
    val busy by vm.busy.collectAsStateWithLifecycle()
    AlertDialog(onDismissRequest={if(!busy)dismiss()},title={Text("Assess written response")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text("Record your own score after comparing the response with the model and rubric. Saving appends a history entry; the original attempt is preserved.")
        RichContent(q.descriptive?.modelAnswer.orEmpty());q.descriptive?.rubric?.forEach {Text("• $it")}
        OutlinedTextField(percent,{percent=it.take(6)},label={Text("Self-assessment percent (0–100)")},modifier=Modifier.fillMaxWidth())
        OutlinedTextField(comment,{comment=it.take(5000)},label={Text("Assessment note (optional)")},minLines=2,modifier=Modifier.fillMaxWidth())
    }},confirmButton={TextButton({AssessmentScores.parsePercent(percent)?.let {vm.assess(a,q.id,it,expected,comment,dismiss)}},enabled=!busy && AssessmentScores.parsePercent(percent)!=null){Text("Save assessment")}},dismissButton={TextButton(dismiss,enabled=!busy){Text("Cancel")}})
}
