package com.studyapp.android.features.library.ui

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

@Composable fun LibraryScreen(state: AppState, vm: AppViewModel, open: (String) -> Unit) {
    var search by rememberSaveable { mutableStateOf("") }
    var archived by rememberSaveable { mutableStateOf(false) }
    var add by remember { mutableStateOf(false) }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::previewImport) }
    val subjects = state.library.subjects.filter { it.archived == archived && it.name.contains(search, true) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { PageTitle("Your library", "Make room for what you want to learn.") }
        item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { add = true }) { Text("New subject") }
            OutlinedButton(onClick = { import.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) { Text("Import") }
        } }
        item { OutlinedTextField(search, { search = it }, label = { Text("Search subjects") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilterChip(!archived, { archived = false }, label = { Text("Active") }); FilterChip(archived, { archived = true }, label = { Text("Archived") }) } }
        if (subjects.isEmpty()) item {
            EmptyState(if (search.isBlank()) "A fresh page" else "No matching subjects", "Create a subject, import a study pack, or explore a sample quiz.", if (!archived && search.isBlank()) "Try a sample quiz" else null) { vm.demo() }
        }
        items(subjects, key = { it.id }) { s ->
            val quizzes = state.library.quizzes.filter { it.subjectId == s.id }
            ElevatedCard(onClick = { open("subject/${s.id}") }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(s.name, style = MaterialTheme.typography.titleLarge)
                    Text("${quizzes.size} quizzes · ${quizzes.sumOf { it.questions.size }} questions", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    if (add) NameDialog("New subject", onDismiss = { add = false }) { name -> vm.task { vm.repository.save(Subject(name = name)) } }
}

@Composable fun SubjectScreen(id: String, state: AppState, vm: AppViewModel, open: (String) -> Unit, back: () -> Unit) {
    val subject = state.library.subjects.find { it.id == id }
    if (subject == null) { EmptyState("Subject unavailable", "It may have been deleted."); return }
    var edit by remember { mutableStateOf(false) }; var delete by remember { mutableStateOf(false) }
    var chapterDialog by remember { mutableStateOf(false) }; var chapterEdit by remember { mutableStateOf<Chapter?>(null) }
    var chapterDelete by remember { mutableStateOf<Chapter?>(null) }
    var quizDialog by remember { mutableStateOf(false) }; var selectedChapter by rememberSaveable { mutableStateOf<String?>(null) }
    var search by rememberSaveable { mutableStateOf("") }
    val chapters = state.library.chapters.filter { it.subjectId == id }
    val quizzes = state.library.quizzes.filter { it.subjectId == id && (selectedChapter == null || it.chapterId == selectedChapter) && it.title.contains(search, true) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { PageTitle(subject.name, if (subject.archived) "Archived subject" else "Your quizzes, organized your way.") }
        item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { TextButton({ edit = true }) { Text("Rename") }; TextButton({ vm.task { vm.repository.save(subject.copy(archived = !subject.archived)) } }) { Text(if (subject.archived) "Unarchive" else "Archive") }; TextButton({ delete = true }) { Text("Delete") } } }
        item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button({ quizDialog = true }) { Text("New quiz") }; OutlinedButton({ chapterDialog = true }) { Text("New chapter") } } }
        item { OutlinedTextField(search, { search = it }, label = { Text("Search quizzes") }, modifier = Modifier.fillMaxWidth()) }
        item { TextButton({ selectedChapter = null }) { Text(if (selectedChapter == null) "All chapters ✓" else "Show all chapters") } }
        items(chapters, key = { it.id }) { c ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                FilterChip(selectedChapter == c.id, { selectedChapter = if (selectedChapter == c.id) null else c.id }, label = { Text(c.name) }, modifier = Modifier.weight(1f))
                TextButton({ chapterEdit = c }) { Text("Edit") }; TextButton({ chapterDelete = c }) { Text("Delete") }
            }
        }
        if (quizzes.isEmpty()) item { EmptyState("Ready when you are", "Create a quiz, then add questions or import a CSV file.") }
        items(quizzes, key = { it.id }) { q ->
            ElevatedCard(onClick = { open("quiz/${q.id}") }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(q.title, style = MaterialTheme.typography.titleLarge)
                    Text("${q.questions.size} questions" + (q.chapterId?.let { cid -> chapters.find { it.id == cid }?.let { " · ${it.name}" } } ?: ""), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (q.description.isNotBlank()) Text(q.description, maxLines = 3)
                }
            }
        }
    }
    if (edit) NameDialog("Rename subject", subject.name, { edit = false }) { vm.task { vm.repository.save(subject.copy(name = it)) } }
    if (delete) ConfirmDialog("Delete subject?", "Its chapters and quizzes will be deleted. Historical attempts remain. Export a backup first if needed.", { delete = false }) { vm.task { vm.repository.deleteSubject(id) }; back() }
    if (chapterDialog) NameDialog("New chapter", onDismiss = { chapterDialog = false }) { vm.task { vm.repository.save(Chapter(subjectId = id, name = it)) } }
    chapterEdit?.let { c -> NameDialog("Rename chapter", c.name, { chapterEdit = null }) { vm.task { vm.repository.save(c.copy(name = it)) } } }
    chapterDelete?.let { c -> ConfirmDialog("Delete chapter?", "Quizzes will remain in the subject without a chapter.", { chapterDelete = null }) { vm.task { vm.repository.deleteChapter(c.id) }; if (selectedChapter == c.id) selectedChapter = null } }
    if (quizDialog) NameDialog("New quiz", onDismiss = { quizDialog = false }) { name ->
        val quiz = Quiz(subjectId = id, chapterId = selectedChapter, title = name, config = state.preferences.defaults)
        vm.saveQuiz(quiz) { open("quiz/${quiz.id}") }
    }
}
