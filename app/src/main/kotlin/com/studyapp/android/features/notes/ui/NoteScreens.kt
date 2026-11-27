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

@Composable fun NoteEditor(subjectId: String, noteId: String, create: Boolean, sheet: Boolean, chapterId: String?, state: AppState, vm: AppViewModel, back: () -> Unit) {
    val original = state.library.study.notes.find { it.id == noteId }
    if (!create && original == null) { EmptyState("Note unavailable", "It may have been deleted."); return }
    if (state.library.subjects.none { it.id == subjectId }) { EmptyState("Subject unavailable", "Return to your library."); return }
    val mediaOwner = rememberSaveable(noteId) { newId() }
    val close = { vm.closeImageDraft(mediaOwner) { vm.noteDrafts.remove(noteId); back() } }
    var encoded by rememberSaveable(noteId) { mutableStateOf(Portability.json.encodeToString(original ?: vm.noteDrafts[noteId] ?: Note(id = noteId, subjectId = subjectId, chapterId = chapterId, title = "", sheet = sheet))) }
    val draft = Portability.json.decodeFromString<Note>(encoded)
    fun update(note: Note) { encoded = Portability.json.encodeToString(note) }
    var preview by rememberSaveable { mutableStateOf(false) }; var metadata by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }; val saving by vm.busy.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageTitle(if (draft.sheet) "Revision sheet" else "Note")
        OutlinedTextField(draft.title, { update(draft.copy(title = it.take(300))) }, label = { Text("Title") }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilterChip(!preview, { preview = false }, label = { Text("Write") }); FilterChip(preview, { focus.clearFocus(); preview = true }, label = { Text("Preview") }) }
        if (preview) MarkdownContent(draft.markdown)
        else OutlinedTextField(draft.markdown, { update(draft.copy(markdown = it.take(80_000))) }, label = { Text("Markdown content") }, minLines = 10, maxLines = 20, modifier = Modifier.fillMaxWidth())
        AttachImageButton(listOf(ImageField("body", "Note")), { uri -> vm.importImage(uri, mediaOwner) }) { _, asset, description ->
            val current = Portability.json.decodeFromString<Note>(encoded)
            update(current.copy(markdown = ImageMarkup.append(current.markdown, asset.id, description, 80_000)))
        }
        Text("Markdown, offline maths and local images. Executable HTML and remote resources are disabled.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton({ metadata = !metadata }) { Text("Chapter & tags") }
        if (metadata) {
            ChapterPicker(state.library.chapters.filter { it.subjectId == subjectId }, draft.chapterId) { update(draft.copy(chapterId = it)) }
            OutlinedTextField(draft.tags.joinToString(", "), { text -> update(draft.copy(tags = text.split(',').map { it.trim() }.filter { it.isNotBlank() })) }, label = { Text("Tags (comma separated)") }, modifier = Modifier.fillMaxWidth())
            SwitchRow("Revision sheet", draft.sheet, "Sheets appear separately in the subject workspace.") { update(draft.copy(sheet = it)) }
        }
        if (draft.sourceIds.isNotEmpty()) Text("Snapshot from ${draft.sourceIds.size} local source item(s). Changes to sources do not rewrite this sheet.", style = MaterialTheme.typography.bodySmall)
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        EditorActions(original != draft, saving, {
            focus.clearFocus()
            runCatching { draft.validate() }.onSuccess { vm.save(draft) { close() } }.onFailure { error = it.message }
        }, { close() })
    }
}
@OptIn(ExperimentalLayoutApi::class)
@Composable fun NoteScreen(id: String, state: AppState, vm: AppViewModel, open: (String) -> Unit, back: () -> Unit) {
    val note = state.library.study.notes.find { it.id == id } ?: run { EmptyState("Note unavailable", "It may have been deleted."); return }
    var delete by remember { mutableStateOf(false) }; var menu by remember { mutableStateOf(false) }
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
    if (delete) ConfirmDialog("Delete ${if (note.sheet) "sheet" else "note"}?", "Its schedule will be removed. Historical review snapshots remain.", { delete = false }) { vm.deleteStudy(note.kind, id, back) }
}
