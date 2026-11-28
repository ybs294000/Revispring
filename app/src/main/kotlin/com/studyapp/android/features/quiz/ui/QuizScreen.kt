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
import com.studyapp.engine.*
import kotlinx.serialization.encodeToString

@Composable fun QuizScreen(id: String, state: AppState, vm: AppViewModel, open: (String) -> Unit, back: () -> Unit) {
    val q = state.library.quizzes.find { it.id == id }
    if (q == null) { EmptyState("Quiz unavailable", "It may have been deleted."); return }
    var rename by remember { mutableStateOf(false) }; var delete by remember { mutableStateOf(false) }
    var presetPicker by rememberSaveable { mutableStateOf(false) }
    var configuration by remember { mutableStateOf(false) }; var startConfig by remember { mutableStateOf(false) }
    var chapterPicker by remember { mutableStateOf(false) }; var removeQuestion by remember { mutableStateOf<Question?>(null) }
    val importCsv = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let { uri -> vm.importCsv(uri, id) } }
    val exportJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let { uri -> vm.export(uri, id) } }
    val exportCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { it?.let { uri -> vm.export(uri, id, true) } }
    val active = state.library.attempts.firstOrNull { it.quizId == id && it.finishedAt == null }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { PageTitle(q.title, "${q.questions.size} questions · ${if (q.config.immediateFeedback) "Practice feedback" else "Review after submission"}") }
        item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { TextButton({ rename = true }) { Text("Rename") }; TextButton({ chapterPicker = true }) { Text("Chapter") }; TextButton({ delete = true }) { Text("Delete") } } }
        if (active != null) item { Button({ open("attempt/${active.id}") }, Modifier.fillMaxWidth()) { Text("Resume unfinished attempt") } }
        item { Button(onClick = { vm.start(q, q.config) { open("attempt/$it") } }, enabled = q.questions.isNotEmpty(), modifier = Modifier.fillMaxWidth()) { Text("Start quiz") } }
        item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { OutlinedButton({ startConfig = true }, enabled = q.questions.isNotEmpty()) { Text("Custom session") }; OutlinedButton({ configuration = true }) { Text("Quiz defaults") } } }
        item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button({ open("question/$id/new") }) { Text("Add question") }; TextButton({ importCsv.launch(arrayOf("text/*", "application/octet-stream")) }) { Text("Import CSV") } } }
        item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { TextButton({ exportJson.launch("quiz-$id.json") }) { Text("Export JSON") }; TextButton({ exportCsv.launch("questions-$id.csv") }) { Text("Export CSV") } } }
        if (state.library.study.examPresets.isNotEmpty()) item { OutlinedButton({ presetPicker = true }) { Text("Start with preset") } }
        item { TextButton({ open("recall-settings/QUIZ/$id") }) { Text("Recall settings") } }
        item { ExportBundleButton(BundleSelection(collectionIds = setOf(id)), export = vm::exportSelection) }
        item { StudyPrintButton(id,q.questions.size,vm::preparePrint) }
        if (state.preferences.revisionEnabled) item { TextButton({ vm.task("Questions added to revision") { vm.repository.scheduleQuiz(id, System.currentTimeMillis()) } }, enabled = q.questions.isNotEmpty()) { Text("Add questions to revision queue") } }
        if (q.questions.isEmpty()) item { EmptyState("Start with one good question", "Write your first question, or export an empty CSV template to prepare questions elsewhere.") }
        items(q.questions, key = { it.id }) { question ->
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(question.type.name.replace('_', ' '), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    RichContent(question.prompt, style = MaterialTheme.typography.titleMedium, maxLines = 4, maxHeightDp = 240)
                    Row { TextButton({ open("question/$id/${question.id}") }) { Text("Edit") }; TextButton({ removeQuestion = question }) { Text("Delete") } }
                }
            }
        }
    }
    if (rename) NameDialog("Rename quiz", q.title, { rename = false }) { vm.saveQuiz(q.copy(title = it)) {} }
    if (delete) ConfirmDialog("Delete quiz?", "Questions and schedules move to Trash and can be restored. Attempt history remains.", { delete = false }) { vm.trashCurrent(ContentRef(ContentKind.QUIZ,id),back) }
    if (configuration) ConfigEditor(q.config, onDismiss = { configuration = false }) { vm.saveQuiz(q.copy(config = it)) {} }
    if (startConfig) ConfigEditor(q.config, "Custom session", { startConfig = false }) { config -> vm.start(q, config) { open("attempt/$it") } }
    removeQuestion?.let { question -> ConfirmDialog("Delete question?", "The question and schedule can be restored from Trash. Historical answers remain unchanged.", { removeQuestion = null }) { vm.trashCurrent(ContentRef(ContentKind.QUESTION,question.id)){removeQuestion=null} } }
    if (chapterPicker) AlertDialog(onDismissRequest = { chapterPicker = false }, title = { Text("Choose chapter") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            TextButton({ vm.saveQuiz(q.copy(chapterId = null)) {}; chapterPicker = false }) { Text("No chapter") }
            state.library.chapters.filter { it.subjectId == q.subjectId }.forEach { c -> TextButton({ vm.saveQuiz(q.copy(chapterId = c.id)) {}; chapterPicker = false }) { Text(c.name) } }
        }
    }, confirmButton = { TextButton({ chapterPicker = false }) { Text("Close") } })
    if (presetPicker) AlertDialog(onDismissRequest = { presetPicker = false }, title = { Text("Choose exam preset") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            state.library.study.examPresets.sortedBy { it.name.lowercase(java.util.Locale.ROOT) }.forEach { preset ->
                OutlinedButton({ presetPicker = false; vm.start(q, preset.config) { open("attempt/$it") } }, Modifier.fillMaxWidth(), enabled = q.questions.isNotEmpty()) { Text(preset.name) }
            }
        }
    }, confirmButton = { TextButton({ presetPicker = false }) { Text("Cancel") } })
}
