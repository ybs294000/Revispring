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
    val original = quiz.questions.find { it.id == questionId }
    val mediaOwner = rememberSaveable(quizId, questionId) { newId() }
    val close = { vm.closeImageDraft(mediaOwner, back) }
    var draftJson by rememberSaveable(quizId, questionId) { mutableStateOf(Portability.json.encodeToString(original ?: Question(prompt = "", options = listOf(Option(text = ""), Option(text = "")), correctIds = emptySet()))) }
    val draft = Portability.json.decodeFromString<Question>(draftJson)
    fun update(q: Question) { draftJson = Portability.json.encodeToString(q) }
    var error by remember { mutableStateOf<String?>(null) }
    var preview by rememberSaveable { mutableStateOf(false) }
    var override by remember { mutableStateOf(false) }
    var exitConfirm by remember { mutableStateOf(false) }
    val dirty = original != draft
    val saving by vm.busy.collectAsStateWithLifecycle()
    androidx.activity.compose.BackHandler(dirty) { exitConfirm = true }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageTitle(if (original == null) "New question" else "Edit question", "Keep the question clear. Give every option room to read.")
        QuestionType.entries.forEach { type ->
            FilterChip(draft.type == type, onClick = {
                val options = if (type == QuestionType.TRUE_FALSE) listOf(Option(text = "True"), Option(text = "False")) else draft.options
                update(draft.copy(type = type, options = options, correctIds = emptySet()))
            }, label = { Text(when(type) { QuestionType.SINGLE -> "Single choice"; QuestionType.MULTIPLE -> "Multiple choice"; QuestionType.TRUE_FALSE -> "True / false" }) })
        }
        OutlinedTextField(draft.prompt, { update(draft.copy(prompt = it)) }, label = { Text("Question") }, minLines = 3, modifier = Modifier.fillMaxWidth())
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
        OutlinedTextField(draft.explanation, { update(draft.copy(explanation = it)) }, label = { Text("Explanation (optional)") }, minLines = 2, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(draft.hint, { update(draft.copy(hint = it)) }, label = { Text("Hint (optional)") }, modifier = Modifier.fillMaxWidth())
        PreviewContentButton { preview = true }
        AttachImageButton(listOf(ImageField("prompt", "Question"), ImageField("explanation", "Explanation"), ImageField("hint", "Hint")) +
            if (draft.type == QuestionType.TRUE_FALSE) emptyList() else draft.options.mapIndexed { index, option -> ImageField("option:${option.id}", "Option ${index + 1}") }, { uri -> vm.importImage(uri, mediaOwner) }) { field, asset, description ->
            val current = Portability.json.decodeFromString<Question>(draftJson)
            update(when (field) {
                "prompt" -> current.copy(prompt = ImageMarkup.append(current.prompt, asset.id, description, 100_000))
                "explanation" -> current.copy(explanation = ImageMarkup.append(current.explanation, asset.id, description, 100_000))
                "hint" -> current.copy(hint = ImageMarkup.append(current.hint, asset.id, description, 100_000))
                else -> {
                    val id = field.removePrefix("option:")
                    require(current.type != QuestionType.TRUE_FALSE && current.options.any { it.id == id }) { "That answer option is no longer available" }
                    current.copy(options = current.options.map { if (it.id == id) it.copy(text = ImageMarkup.append(it.text, asset.id, description, 20_000)) else it })
                }
            })
        }
        Text("Marking: ${draft.marking?.let { "${points(it.correct)} correct / ${points(it.wrong)} wrong" } ?: "Quiz defaults"}")
        Row { TextButton({ override = true }) { Text("Override marking") }; if (draft.marking != null) TextButton({ update(draft.copy(marking = null)) }) { Text("Use defaults") } }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(onClick = {
            runCatching { draft.validate() }.onSuccess {
                val questions = if (original == null) quiz.questions + draft else quiz.questions.map { if (it.id == draft.id) draft else it }
                vm.saveQuiz(quiz.copy(questions = questions)) { close() }
            }.onFailure { error = it.message }
        }, enabled = !saving, modifier = Modifier.fillMaxWidth()) { Text("Save question") }
        TextButton({ if (dirty) exitConfirm = true else close() }) { Text("Cancel") }
    }
    if (preview) RichPreviewDialog("Question preview", listOf("Question" to draft.prompt) + draft.options.mapIndexed { index, option -> "Option ${index + 1}" to option.text } + listOf("Hint" to draft.hint, "Explanation" to draft.explanation)) { preview = false }
    if (override) MarkingEditor(draft.marking ?: quiz.config.marking, { override = false }) { update(draft.copy(marking = it)) }
    if (exitConfirm) ConfirmDialog("Discard changes?", "Your unsaved question changes will be lost.", { exitConfirm = false }, { close() })
}
