package com.studyapp.android.features.notes.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studyapp.android.core.ui.*
import com.studyapp.android.features.app.*
import com.studyapp.engine.*
import kotlinx.serialization.encodeToString

@OptIn(ExperimentalLayoutApi::class)
@Composable fun NoteScreen(id: String, state: AppState, vm: AppViewModel, open: (String) -> Unit, back: () -> Unit) {
    var delete by rememberSaveable(id) { mutableStateOf(false) }
    if(delete)com.studyapp.android.features.recovery.ui.TrashContentDialog(ContentRef(ContentKind.NOTE,id),vm,{delete=false}){delete=false;back()}
    val note = state.library.study.notes.find { it.id == id } ?: run { EmptyState("Note unavailable", "It may have been deleted."); return }
    var menu by remember { mutableStateOf(false) }
    val json = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let { uri -> vm.exportStudy(uri, id, note.kind) } }
    val markdown = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { it?.let { uri -> vm.exportStudy(uri, id, note.kind, "md") } }
    val item = state.library.study.items.find { it.itemId == id }
    val actionId = rememberSaveable(id, note.updatedAt) { newId() }
    var recorded by rememberSaveable(id, note.updatedAt) { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PageTitle(note.title, if (note.sheet) "Revision sheet" else "Note")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ open("note-edit/${note.subjectId}/$id?create=false") }) { Text("Edit") }
            ExportBundleButton(BundleSelection(collectionIds = setOf(id)), export = vm::exportSelection)
            StudyPrintButton(id,1,vm::preparePrint,assessmentControls=false)
            Box { TextButton({ menu = true }) { Text("Manage") }; DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem({ Text("Recall settings") }, { menu = false; open("recall-settings/NOTE/$id") })
                DropdownMenuItem({ Text("Export Markdown") }, { menu = false; markdown.launch("note-$id.md") })
                DropdownMenuItem({ Text("Export JSON") }, { menu = false; json.launch("note-$id.json") })
                DropdownMenuItem({ Text("Delete") }, { menu = false; delete = true })
            } }
        }
        if (note.markdown.isBlank()) EmptyState("A blank page", "Edit this note to add your ideas.") else MarkdownContent(note.markdown)
        if (item != null) {
            HorizontalDivider()
            Button({ vm.review(item, Rating.GOOD, "", false, null, actionId) { recorded = true } }, enabled = !recorded, modifier = Modifier.fillMaxWidth()) { Text(if (recorded) "Reading recorded" else "Record reading") }
            if (LearningPlanner.enabled(note.kind, state.preferences)) OutlinedButton({ vm.openReview(id) { open("learn/${note.kind.name}/$id?scheduled=true") } }, Modifier.fillMaxWidth()) { Text("Spaced review") }
        }
    }
}
