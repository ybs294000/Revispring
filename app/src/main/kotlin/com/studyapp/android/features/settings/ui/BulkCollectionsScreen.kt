package com.studyapp.android.features.settings.ui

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
import com.studyapp.android.core.ui.*
import com.studyapp.android.features.app.*
import com.studyapp.engine.*
import kotlinx.serialization.encodeToString

private data class ManageCollection(val key: CollectionKey, val title: String, val kind: String)
@Composable fun BulkCollectionsScreen(subjectId: String, state: AppState, vm: AppViewModel) {
    val subject = state.library.subjects.find { it.id == subjectId } ?: run { EmptyState("Subject unavailable", "Return to your library."); return }
    val library = state.library
    val collections = library.quizzes.filter { it.subjectId == subjectId }.map { ManageCollection(CollectionKey(CollectionKind.QUIZ,it.id),it.title,"Quiz") } +
        library.study.decks.filter { it.subjectId == subjectId }.map { ManageCollection(CollectionKey(CollectionKind.DECK,it.id),it.title,"Flashcards") } +
        library.study.notes.filter { it.subjectId == subjectId }.map { ManageCollection(CollectionKey(CollectionKind.NOTE,it.id),it.title,if(it.sheet) "Revision sheet" else "Note") } +
        library.study.qaBanks.filter { it.subjectId == subjectId }.map { ManageCollection(CollectionKey(CollectionKind.QA,it.id),it.title,"Q&A") }
    var selectedJson by rememberSaveable(subjectId) { mutableStateOf("[]") }
    var receipt by rememberSaveable(subjectId) { mutableStateOf<String?>(null) }
    var mode by rememberSaveable(subjectId) { mutableStateOf("") }
    var destination by rememberSaveable(subjectId) { mutableStateOf(subjectId) }
    var unit by rememberSaveable(subjectId) { mutableStateOf<String?>(null) }
    var search by rememberSaveable(subjectId) { mutableStateOf("") }
    val selected = Portability.json.decodeFromString<List<CollectionKey>>(selectedJson).toSet()
    val pack = remember(library) { StudyPack(subjects = library.subjects, chapters = library.chapters, quizzes = library.quizzes, decks = library.study.decks, notes = library.study.notes, qaBanks = library.study.qaBanks) }
    fun confirm(nextMode: String) {
        runCatching { Portability.json.encodeToString(BulkCollections.versions(pack, selected)) }
            .onSuccess { receipt = it; mode = nextMode }
            .onFailure { vm.message.value = it.message ?: "Selection changed. Choose the collections again." }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { PageTitle("Manage collections", subject.name) }
        item { OutlinedTextField(search, { search = it }, label = { Text("Search collections") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        item { Text("${selected.size} selected · select up to 1000", style = MaterialTheme.typography.titleSmall) }
        item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ confirm("move") }, enabled = selected.isNotEmpty()) { Text("Move selected") }
            OutlinedButton({ confirm("delete") }, enabled = selected.isNotEmpty()) { Text("Delete selected") }
        } }
        if (collections.isEmpty()) item { EmptyState("No collections here", "Add quizzes, decks, notes or Q&A first.") }
        items(collections.filter { it.title.contains(search,true) }, key = { "${it.key.kind}:${it.key.id}" }) { item ->
            OutlinedCard(onClick = {
                if (item.key in selected) selectedJson = Portability.json.encodeToString((selected - item.key).toList())
                else if (selected.size < 1000) selectedJson = Portability.json.encodeToString((selected + item.key).toList())
            }, modifier = Modifier.fillMaxWidth()) { Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Checkbox(item.key in selected, null)
                Column { Text(item.title,style = MaterialTheme.typography.titleMedium); Text(item.kind,style = MaterialTheme.typography.bodySmall) }
            } }
        }
    }
    val expected = receipt?.let { Portability.json.decodeFromString<List<CollectionVersion>>(it) }
    if (mode == "delete" && expected != null) ConfirmDialog("Delete ${expected.size} collections?", "Content and schedules move to Trash and can be restored. Completed attempts, review snapshots and study history remain. Trash holds up to 100 deletions; if the selection exceeds the remaining capacity, nothing is deleted.", { mode = ""; receipt = null }) {
        vm.bulk(expected,null,true) { mode = ""; receipt = null; selectedJson = "[]" }
    }
    if (mode == "move" && expected != null) AlertDialog(onDismissRequest = { mode = ""; receipt = null }, title = { Text("Move ${expected.size} collections") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Progress and history keep their identifiers. Recall settings inherit from the destination subject/unit; item overrides stay attached.")
            Text("Destination subject",style = MaterialTheme.typography.titleSmall)
            library.subjects.filter { !it.archived }.forEach { target -> FilterChip(destination == target.id, { destination = target.id; unit = null },label = { Text(target.name) }) }
            Text("Destination unit",style = MaterialTheme.typography.titleSmall)
            ChapterPicker(library.chapters.filter { it.subjectId == destination },unit) { unit = it }
        }
    }, confirmButton = { TextButton({ vm.bulk(expected,CollectionDestination(destination,unit),false) { mode = ""; receipt = null; selectedJson = "[]" } }) { Text("Move") } }, dismissButton = { TextButton({ mode = ""; receipt = null }) { Text("Cancel") } })
}
