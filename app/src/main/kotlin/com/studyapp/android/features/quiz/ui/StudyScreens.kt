package com.studyapp.android.features.quiz.ui

import com.studyapp.android.features.app.*
import com.studyapp.android.core.ui.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.serialization.encodeToString
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.studyapp.engine.*
import java.time.Instant
import java.time.ZoneId

@Composable fun AttemptScreen(id: String, state: AppState, vm: AppViewModel, now: Long, open: (String) -> Unit) {
    val a = state.library.attempts.find { it.id == id }
    if (a == null) { EmptyState("Loading attempt", "Your saved progress will appear here."); return }
    if (a.finishedAt != null) { ResultScreen(a,state,vm,open); return }
    val q = a.questions[a.index]
    val answer = a.answers[q.id] ?: Answer()
    val focus=androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard=androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val locked = q.id in a.locked
    var responseJson by rememberSaveable(id,q.id){mutableStateOf(Portability.json.encodeToString(vm.pendingAnswer(id,q.id) ?: answer))}
    val response=if(q.type.isChoice)answer else Portability.json.decodeFromString<Answer>(responseJson)
    LaunchedEffect(q.id,locked){if(locked)responseJson=Portability.json.encodeToString(answer)}
    val savingAnswers by vm.savingAnswers.collectAsStateWithLifecycle()
    val answerSaveError by vm.answerSaveError.collectAsStateWithLifecycle()
    var confirm by rememberSaveable(id) { mutableStateOf(false) }
    var overview by rememberSaveable(id) { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        LinearProgressIndicator(progress = { (a.index + 1f) / a.questions.size }, modifier = Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton({ overview = true }) { Text("Question ${a.index + 1} / ${a.questions.size}") }
            Column {
                if(savingAnswers)Text(if(answerSaveError==null)"Saving answer…" else "Answer not saved",style=MaterialTheme.typography.labelSmall)
                if(answerSaveError!=null)TextButton({vm.flushAnswers()}){Text("Retry answer save")}
                QuizEngine.totalDeadline(a)?.let { Text("Exam ${seconds(it - now)}", style = MaterialTheme.typography.labelLarge) }
                QuizEngine.questionDeadline(a, q.id)?.let { Text(if (locked && now >= it) "Question time expired" else "Question ${seconds(it - now)}", style = MaterialTheme.typography.labelLarge) }
            }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item { Text(when(q.type) { QuestionType.SINGLE -> "CHOOSE ONE"; QuestionType.MULTIPLE -> "CHOOSE ALL THAT APPLY"; QuestionType.TRUE_FALSE -> "TRUE OR FALSE";else->q.type.label.uppercase(java.util.Locale.ROOT) }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
            q.context?.let {context->item {OutlinedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){Text(context.title,style=MaterialTheme.typography.titleMedium);RichContent(context.text)}}}}
            item { RichContent(q.prompt, style = MaterialTheme.typography.headlineSmall) }
            if(q.type.isChoice)items(q.options, key = { it.id }) { option ->
                val selected = option.id in answer.selected
                Surface(shape = MaterialTheme.shapes.medium, color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.selectable(selected = selected, enabled = !locked, role = if (q.type == QuestionType.MULTIPLE) Role.Checkbox else Role.RadioButton, onClick = { vm.change(id) { current, time -> QuizEngine.select(current, option.id, time) } }).semantics { if (RichDocument.needsWebRenderer(option.text)) contentDescription = "Answer option ${q.options.indexOf(option) + 1}" }.padding(16.dp).heightIn(min = 32.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (q.type == QuestionType.MULTIPLE) Checkbox(selected, null) else RadioButton(selected, null)
                        RichContent(option.text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f), onContentTap = if (locked) null else { { vm.change(id) { current, time -> QuizEngine.select(current, option.id, time) } } })
                    }
                }
            }
            if(!q.type.isChoice)item {AdvancedAnswerFields(q,response,locked){next->if(vm.answer(id,q.id,next))responseJson=Portability.json.encodeToString(next)}}
            if(!locked && response.hasResponse)item {TextButton({responseJson=Portability.json.encodeToString(Answer(hinted=answer.hinted));vm.change(id){current,time->QuizEngine.clear(current,time)}}){Text("Clear answer")}}
            if (a.config.hints && q.hint.isNotBlank()) item {
                if (answer.hinted) RichContent("Hint: ${q.hint}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else TextButton(onClick = { vm.change(id) { current, time -> QuizEngine.hint(current, time) } }, enabled = !locked) { Text(if ((q.marking ?: a.config.marking).hintPenalty == 0L) "Show hint" else "Show hint (−${points((q.marking ?: a.config.marking).hintPenalty)} points)") }
            }
            if(locked && a.config.immediateFeedback)item {
                AnswerFeedback(q,answer,a.config)
                if(q.type==QuestionType.DESCRIPTIVE && answer.text.isNotBlank())PracticeAssessment(q,answer){score->vm.change(id){current,time->QuizEngine.selfAssess(current,score,time)}}
            }
            if (locked && !a.config.immediateFeedback) item { Text("Answer locked. Review will be available after submission.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Surface(tonalElevation = 2.dp) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (a.config.immediateFeedback && !locked) Button(onClick = { vm.change(id) { current, time -> QuizEngine.check(current, time) } }, modifier = Modifier.fillMaxWidth()) { Text(if (!response.hasResponse) "Check skipped answer" else "Check answer") }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { focus.clearFocus();keyboard?.hide();vm.change(id) { current, time -> QuizEngine.navigate(current, current.index - 1, time) } }, enabled = a.index > 0, modifier = Modifier.weight(1f)) { Text("Previous") }
                    if (a.index < a.questions.lastIndex) Button(onClick = { focus.clearFocus();keyboard?.hide();vm.change(id) { current, time -> QuizEngine.navigate(current, current.index + 1, time) } }, modifier = Modifier.weight(1f)) { Text("Next") }
                    else Button(onClick = {focus.clearFocus();keyboard?.hide();confirm=true}, modifier = Modifier.weight(1f)) { Text("Finish quiz") }
                }
            }
        }
    }
    if (confirm) ConfirmDialog("Submit quiz?", "${a.questions.count {if(it.id==q.id)response.hasResponse else a.answers[it.id]?.hasResponse==true}} of ${a.questions.size} questions answered. You can review all answers after submission.", { confirm = false }) { vm.change(id) { current, time -> QuizEngine.finish(current, time) } }
    if (overview) AlertDialog(onDismissRequest = { overview = false }, title = { Text("Question overview") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) { a.questions.forEachIndexed { index, question ->
            TextButton(onClick = { focus.clearFocus();keyboard?.hide();vm.change(id) { current, time -> QuizEngine.navigate(current, index, time) }; overview = false }, modifier = Modifier.fillMaxWidth()) {
                Text("${index + 1}. ${if (question.id in a.locked) "Locked" else if (a.answers[question.id]?.hasResponse == true) "Answered" else "Unanswered"}")
            }
        } }
    }, confirmButton = { TextButton({ overview = false }) { Text("Close") } }, dismissButton = { TextButton({ overview = false; confirm = true }) { Text("Submit quiz") } })
}
@Composable fun AnswerFeedback(q: Question,answer: Answer,config: QuizConfig,snapshot: Grade?=null) {
    val grade=snapshot ?: Grading.question(q,answer,config)
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        val label=when {grade.pending->"Awaiting self-assessment";grade.skipped->"Skipped";grade.selfAssessed->"Self-assessed";grade.correct->"Correct";else->"Incorrect"}
        Text("$label · ${points(grade.earned)} / ${points(grade.maximum)} points",style=MaterialTheme.typography.titleMedium,color=if(grade.correct || grade.pending || grade.selfAssessed)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
        RichContent((if(q.type==QuestionType.DESCRIPTIVE)"Model answer: " else "Correct: ")+QuestionText.correct(q))
        q.descriptive?.rubric?.forEach {Text("• $it")}
        if(q.explanation.isNotBlank())RichContent(q.explanation)
        if(answer.hinted && config.hints && !grade.pending && !grade.skipped)Text("Hint used · penalty ${points((q.marking ?: config.marking).hintPenalty)}",style=MaterialTheme.typography.bodySmall)
    }
}
