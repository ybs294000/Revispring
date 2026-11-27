package com.studyapp.android.features.quiz.ui

import com.studyapp.android.features.app.*
import com.studyapp.android.core.ui.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studyapp.engine.*
import kotlinx.serialization.encodeToString

@Composable fun QuestionEditorScreen(quizId: String, questionId: String, state: AppState, vm: AppViewModel, back: () -> Unit) {
    val quiz = state.library.quizzes.find { it.id == quizId } ?: return
    val known=quiz.questions.find {it.id==questionId}
    val expectedJson by rememberSaveable(quizId,questionId){mutableStateOf(known?.let {Portability.json.encodeToString(it)})}
    val original=remember(expectedJson){expectedJson?.let {Portability.json.decodeFromString<Question>(it)}}
    val mediaOwner = rememberSaveable(quizId, questionId) { newId() }
    val close = { vm.closeImageDraft(mediaOwner, back) }
    var draftJson by rememberSaveable(quizId, questionId) { mutableStateOf(Portability.json.encodeToString(original ?: Question(prompt = "", options = listOf(Option(text = ""), Option(text = "")), correctIds = emptySet()))) }
    val draft = Portability.json.decodeFromString<Question>(draftJson)
    fun update(q: Question) { draftJson = Portability.json.encodeToString(q) }
    var error by remember { mutableStateOf<String?>(null) }
    var preview by rememberSaveable { mutableStateOf(false) }
    var pendingType by rememberSaveable {mutableStateOf<String?>(null)}
    var override by remember { mutableStateOf(false) }
    var exitConfirm by remember { mutableStateOf(false) }
    val dirty = original != draft
    val saving by vm.busy.collectAsStateWithLifecycle()
    val focus=androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard=androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    androidx.activity.compose.BackHandler(dirty) { exitConfirm = true }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageTitle(if (original == null) "New question" else "Edit question", "Keep the question clear. Give every option room to read.")
        var typeMenu by remember {mutableStateOf(false)}
        Box {OutlinedButton({typeMenu=true}){Text("Question type: ${draft.type.label}")};DropdownMenu(typeMenu,{typeMenu=false}){QuestionType.entries.forEach {type->DropdownMenuItem(text={Text(type.label)},onClick={typeMenu=false;if(type!=draft.type && QuestionDrafts.hasAnswerSetup(draft))pendingType=type.name else update(QuestionDrafts.type(draft,type))})}}}
        OutlinedTextField(draft.prompt, { update(draft.copy(prompt = it)) }, label = { Text("Question") }, minLines = 3, modifier = Modifier.fillMaxWidth())
        QuestionContextFields(draft,quiz.questions.mapNotNull {it.context},::update)
        if(draft.type.isChoice) {
        Text("Options · select the correct answer(s)", style = MaterialTheme.typography.titleMedium)
        draft.options.forEachIndexed { index, option ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Checkbox(option.id in draft.correctIds, modifier = Modifier.semantics { contentDescription = "Mark option ${index + 1} correct" }, onCheckedChange = { checked ->
                    update(draft.copy(correctIds = if (draft.type == QuestionType.MULTIPLE) { if (checked) draft.correctIds + option.id else draft.correctIds - option.id } else if (checked) setOf(option.id) else emptySet()))
                })
                OutlinedTextField(option.text, { text -> update(draft.copy(options = draft.options.map { if (it.id == option.id) it.copy(text = text) else it })) }, label = { Text("Option ${index + 1}") }, readOnly = draft.type == QuestionType.TRUE_FALSE, modifier = Modifier.weight(1f))
            }
            if (draft.type != QuestionType.TRUE_FALSE && draft.options.size > 2) TextButton({ update(draft.copy(options = draft.options.filter { it.id != option.id }, correctIds = draft.correctIds - option.id)) }) { Text("Remove option ${index + 1}") }
        }
        if (draft.type != QuestionType.TRUE_FALSE && draft.options.size < 12) OutlinedButton({ update(draft.copy(options = draft.options + Option(text = ""))) }) { Text("Add option") }
        } else AdvancedQuestionFields(draft,::update)
        OutlinedTextField(draft.explanation, { update(draft.copy(explanation = it)) }, label = { Text("Explanation (optional)") }, minLines = 2, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(draft.hint, { update(draft.copy(hint = it)) }, label = { Text("Hint (optional)") }, modifier = Modifier.fillMaxWidth())
        PreviewContentButton { preview = true }
        val imageFields=listOf(ImageField("prompt","Question"),ImageField("explanation","Explanation"),ImageField("hint","Hint"))+
            listOfNotNull(draft.context?.let {ImageField("context","Passage / case")},draft.descriptive?.let {ImageField("model","Model answer")})+
            (if(draft.type==QuestionType.TRUE_FALSE)emptyList() else draft.options.mapIndexed {index,option->ImageField("option:${option.id}","Option ${index+1}")})+
            draft.matching?.let {spec->spec.left.mapIndexed {index,option->ImageField("match-left:${option.id}","Matching prompt ${index+1}")}+spec.right.mapIndexed {index,option->ImageField("match-right:${option.id}","Matching answer ${index+1}")}}.orEmpty()
        AttachImageButton(imageFields,{uri->vm.importImage(uri,mediaOwner)}) {field,asset,description->
            update(QuestionImages.append(Portability.json.decodeFromString(draftJson),field,asset.id,description))
        }
        Text("Marking: ${draft.marking?.let { "${points(it.correct)} correct / ${points(it.wrong)} wrong" } ?: "Quiz defaults"}")
        Row { TextButton({ override = true }) { Text("Override marking") }; if (draft.marking != null) TextButton({ update(draft.copy(marking = null)) }) { Text("Use defaults") } }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(onClick = {
            runCatching { draft.validate() }.onSuccess {
                focus.clearFocus();keyboard?.hide();vm.saveQuestion(quiz.id,draft,original) {close()}
            }.onFailure { error = it.message }
        }, enabled = !saving, modifier = Modifier.fillMaxWidth()) { Text("Save question") }
        TextButton({ if (dirty) exitConfirm = true else close() }) { Text("Cancel") }
    }
    if (preview) RichPreviewDialog("Question preview", listOf("Question" to draft.prompt,"Answer key" to QuestionText.correct(draft)) + listOfNotNull(draft.context?.let {it.title to it.text}) + draft.options.mapIndexed { index, option -> "Option ${index + 1}" to option.text } + listOf("Hint" to draft.hint, "Explanation" to draft.explanation)) { preview = false }
    pendingType?.let {type->ConfirmDialog("Change question type?","The question text, passage, hint and explanation stay. The current answer setup will be replaced.",{pendingType=null},{update(QuestionDrafts.type(draft,QuestionType.valueOf(type)));pendingType=null})}
    if (override) MarkingEditor(draft.marking ?: quiz.config.marking, { override = false }) { update(draft.copy(marking = it)) }
    if (exitConfirm) ConfirmDialog("Discard changes?", "Your unsaved question changes will be lost.", { exitConfirm = false }, { close() })
}
