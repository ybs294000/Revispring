package com.studyapp.android.features.learning.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import kotlinx.serialization.encodeToString

@OptIn(ExperimentalLayoutApi::class)
@Composable fun CollectionScreen(kind: LearningKind, id: String, state: AppState, vm: AppViewModel, now: Long, open: (String) -> Unit, back: () -> Unit) {
    var delete by rememberSaveable(id) { mutableStateOf(false) }
    var remove by rememberSaveable(id) { mutableStateOf<String?>(null) }
    if(delete)com.studyapp.android.features.recovery.ui.TrashContentDialog(ContentRef(if(kind==LearningKind.FLASHCARD)ContentKind.DECK else ContentKind.QA_BANK,id),vm,{delete=false}){delete=false;back()}
    remove?.let {child->com.studyapp.android.features.recovery.ui.TrashContentDialog(ContentRef(if(kind==LearningKind.FLASHCARD)ContentKind.CARD else ContentKind.QA_PROMPT,child),vm,{remove=null}){remove=null}}

    val deck = state.library.study.decks.find { it.id == id }
    val bank = state.library.study.qaBanks.find { it.id == id }
    if ((kind == LearningKind.FLASHCARD && deck == null) || (kind == LearningKind.QA && bank == null)) { EmptyState("Collection unavailable", "It may have been deleted."); return }
    val title = if (kind == LearningKind.FLASHCARD) deck!!.title else bank!!.title
    val subjectId = if (kind == LearningKind.FLASHCARD) deck!!.subjectId else bank!!.subjectId
    val chapterId = if (kind == LearningKind.FLASHCARD) deck!!.chapterId else bank!!.chapterId
    val content = state.library.study.items.filter { it.sourceId == id }
    val schedules = state.library.study.learningStates.filter { it.sourceId == id }
    val byId = content.associateBy { it.itemId }
    val archived = state.library.subjects.find { it.id == subjectId }?.archived != false
    val due = schedules.count { saved -> byId[saved.itemId]?.let { item ->
        val target = state.library.recallContext.target(item, archived)
        state.library.recallContext.resolve(target, state.preferences).included && state.library.recallContext.due(target, saved.dueAt, saved.lastReviewedAt, state.preferences, java.time.ZoneId.systemDefault(), saved.intervalDays == 0 && saved.lastReviewedAt != null) <= now
    } == true }
    var rename by remember { mutableStateOf(false) }; var chapter by remember { mutableStateOf(false) }
    var ankiExport by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val jsonExport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let { uri -> vm.exportStudy(uri, id, kind) } }
    val csvExport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { it?.let { uri -> vm.exportStudy(uri, id, kind, "csv") } }
    val csvImport = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let { uri -> vm.importCards(uri, id) } }
    fun edit(item: String, create: Boolean = false) { open("${if (kind == LearningKind.FLASHCARD) "card-edit" else "recall-edit"}/$id/$item?create=$create") }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { PageTitle(title, "${content.size} ${if (kind == LearningKind.FLASHCARD) "cards" else "prompts"} · $due due") }
        item { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ vm.openReview(id) { open("learn/${kind.name}/$id?scheduled=true") } }, enabled = content.isNotEmpty() && LearningPlanner.enabled(kind, state.preferences)) { Text("Review due") }
            OutlinedButton({ open("learn/${kind.name}/$id?scheduled=false") }, enabled = content.isNotEmpty()) { Text("Practice all") }
        } }
        item { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ edit(newId(), true) }) { Text(if (kind == LearningKind.FLASHCARD) "Add card" else "Add prompt") }
            ExportBundleButton(BundleSelection(collectionIds = setOf(id)), export = vm::exportSelection)
            StudyPrintButton(id,content.size,vm::preparePrint)
            Box { TextButton({ menu = true }) { Text("Manage") }; DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem({ Text("Recall settings") }, { menu = false; open("recall-settings/${if (kind == LearningKind.FLASHCARD) "DECK" else "QA_BANK"}/$id") })
                DropdownMenuItem({ Text("Rename") }, { menu = false; rename = true })
                DropdownMenuItem({ Text("Choose chapter") }, { menu = false; chapter = true })
                DropdownMenuItem({ Text("Export JSON") }, { menu = false; jsonExport.launch("study-$id.json") })
                if (kind == LearningKind.FLASHCARD) {
                    DropdownMenuItem({ Text("Export Anki package") }, { menu = false; ankiExport = true })
                    DropdownMenuItem({ Text("Export card CSV") }, { menu = false; csvExport.launch("cards-$id.csv") })
                    DropdownMenuItem({ Text("Import card CSV") }, { menu = false; csvImport.launch(arrayOf("text/*", "application/octet-stream")) })
                }
                DropdownMenuItem({ Text("Delete collection") }, { menu = false; delete = true })
            } }
        } }
        if (!LearningPlanner.enabled(kind, state.preferences)) item { Text("Spaced revision is paused. Free practice remains available.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (content.isEmpty()) item { EmptyState("Start with one useful idea", if (kind == LearningKind.FLASHCARD) "Write a clear front and a concise back." else "Add a question and a model answer. Keywords are optional guidance.") }
        items(content, key = { it.itemId }) { item -> OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            RichContent(item.prompt, style = MaterialTheme.typography.titleMedium, maxLines = 4, maxHeightDp = 240)
            Row { TextButton({ edit(item.itemId) }) { Text("Edit") }; TextButton({ remove = item.itemId }) { Text("Delete") } }
        } } }
    }
    if (ankiExport) AnkiExportDialog(id, { ankiExport = false }, vm::exportAnki)
    if (rename) NameDialog("Rename collection", title, { rename = false }) { name -> vm.renameCollection(kind,id,name,title) }
    if (chapter) AlertDialog(onDismissRequest = { chapter = false }, title = { Text("Choose chapter") }, text = { ChapterPicker(state.library.chapters.filter { it.subjectId == subjectId }, chapterId) { selected ->
        vm.changeCollectionChapter(kind,id,selected,chapterId);chapter = false
    } }, confirmButton = { TextButton({ chapter = false }) { Text("Close") } })

}
