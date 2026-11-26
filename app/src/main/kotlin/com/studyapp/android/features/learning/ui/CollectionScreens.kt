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
    var rename by remember { mutableStateOf(false) }; var delete by remember { mutableStateOf(false) }; var chapter by remember { mutableStateOf(false) }
    var ankiExport by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }; var remove by remember { mutableStateOf<String?>(null) }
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
    if (rename) NameDialog("Rename collection", title, { rename = false }) { name -> if (kind == LearningKind.FLASHCARD) vm.save(deck!!.copy(title = name)) {} else vm.save(bank!!.copy(title = name)) {} }
    if (chapter) AlertDialog(onDismissRequest = { chapter = false }, title = { Text("Choose chapter") }, text = { ChapterPicker(state.library.chapters.filter { it.subjectId == subjectId }, chapterId) { selected ->
        if (kind == LearningKind.FLASHCARD) vm.save(deck!!.copy(chapterId = selected)) {} else vm.save(bank!!.copy(chapterId = selected)) {}; chapter = false
    } }, confirmButton = { TextButton({ chapter = false }) { Text("Close") } })
    if (delete) ConfirmDialog("Delete collection?", "Content and schedules will be removed. Completed review snapshots remain.", { delete = false }) { vm.deleteStudy(kind, id, back) }
    remove?.let { itemId -> ConfirmDialog("Delete item?", "Its schedule will be removed. Historical reviews remain.", { remove = null }) {
        if (kind == LearningKind.FLASHCARD) vm.save(deck!!.copy(cards = deck.cards.filter { it.id != itemId })) {} else vm.save(bank!!.copy(questions = bank.questions.filter { it.id != itemId })) {}
    } }
}
@Composable fun CardEditor(deckId: String, cardId: String, create: Boolean, state: AppState, vm: AppViewModel, back: () -> Unit) {
    val deck = state.library.study.decks.find { it.id == deckId } ?: return
    val original = deck.cards.find { it.id == cardId }
    if (!create && original == null) { EmptyState("Card unavailable", "It may have been deleted."); return }
    val mediaOwner = rememberSaveable(deckId, cardId) { newId() }
    val close = { vm.closeImageDraft(mediaOwner, back) }
    var encoded by rememberSaveable(deckId, cardId) { mutableStateOf(Portability.json.encodeToString(original ?: Flashcard(cardId, "", ""))) }
    val draft = Portability.json.decodeFromString<Flashcard>(encoded)
    fun update(card: Flashcard) { encoded = Portability.json.encodeToString(card) }
    var preview by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }; val saving by vm.busy.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageTitle(if (create) "New card" else "Edit card")
        OutlinedTextField(draft.front, { update(draft.copy(front = it.take(20_000))) }, label = { Text("Front") }, minLines = 3, maxLines = 8, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(draft.back, { update(draft.copy(back = it.take(40_000))) }, label = { Text("Back") }, minLines = 4, maxLines = 10, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(draft.hint, { update(draft.copy(hint = it.take(10_000))) }, label = { Text("Hint (optional)") }, modifier = Modifier.fillMaxWidth())
        PreviewContentButton { preview = true }
        AttachImageButton(listOf(ImageField("front", "Front"), ImageField("back", "Back"), ImageField("hint", "Hint")), { uri -> vm.importImage(uri, mediaOwner) }) { field, asset, description ->
            val current = Portability.json.decodeFromString<Flashcard>(encoded)
            update(when (field) {
                "front" -> current.copy(front = ImageMarkup.append(current.front, asset.id, description, 20_000))
                "back" -> current.copy(back = ImageMarkup.append(current.back, asset.id, description, 40_000))
                "hint" -> current.copy(hint = ImageMarkup.append(current.hint, asset.id, description, 10_000))
                else -> kotlin.error("Card field is unavailable")
            })
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        EditorActions(original != draft, saving, {
            runCatching { draft.validate() }.onSuccess { vm.save(deck.copy(cards = if (create) deck.cards + draft else deck.cards.map { if (it.id == cardId) draft else it }), { close() }) }.onFailure { error = it.message }
        }, { close() })
    }
    if (preview) RichPreviewDialog("Card preview", listOf("Front" to draft.front, "Back" to draft.back, "Hint" to draft.hint)) { preview = false }
}
@Composable fun RecallEditor(bankId: String, questionId: String, create: Boolean, state: AppState, vm: AppViewModel, back: () -> Unit) {
    val bank = state.library.study.qaBanks.find { it.id == bankId } ?: return
    val original = bank.questions.find { it.id == questionId }
    if (!create && original == null) { EmptyState("Prompt unavailable", "It may have been deleted."); return }
    val mediaOwner = rememberSaveable(bankId, questionId) { newId() }
    val close = { vm.closeImageDraft(mediaOwner, back) }
    var prompt by rememberSaveable(bankId, questionId) { mutableStateOf(original?.prompt ?: "") }
    var answer by rememberSaveable(bankId, questionId) { mutableStateOf(original?.answer ?: "") }
    var required by rememberSaveable(bankId, questionId) { mutableStateOf(original?.keywords?.required?.joinToString("\n") ?: "") }
    var supporting by rememberSaveable(bankId, questionId) { mutableStateOf(original?.keywords?.supporting?.joinToString("\n") ?: "") }
    var threshold by rememberSaveable(bankId, questionId) { mutableStateOf((original?.keywords?.threshold ?: 60).toString()) }
    var preview by rememberSaveable { mutableStateOf(false) }
    var guide by remember { mutableStateOf(false) }; var error by remember { mutableStateOf<String?>(null) }
    val saving by vm.busy.collectAsStateWithLifecycle()
    val baseline = original ?: RecallQuestion(questionId, "", "")
    val dirty = prompt != baseline.prompt || answer != baseline.answer || required != baseline.keywordsOrEmpty(true) || supporting != baseline.keywordsOrEmpty(false) || threshold != baseline.keywords.threshold.toString()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageTitle(if (create) "New recall prompt" else "Edit recall prompt")
        OutlinedTextField(prompt, { prompt = it.take(20_000) }, label = { Text("Recall question") }, minLines = 3, maxLines = 8, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(answer, { answer = it.take(40_000) }, label = { Text("Model answer") }, minLines = 5, maxLines = 10, modifier = Modifier.fillMaxWidth())
        PreviewContentButton { preview = true }
        AttachImageButton(listOf(ImageField("prompt", "Recall question"), ImageField("answer", "Model answer")), { uri -> vm.importImage(uri, mediaOwner) }) { field, asset, description ->
            when (field) {
                "prompt" -> prompt = ImageMarkup.append(prompt, asset.id, description, 20_000)
                "answer" -> answer = ImageMarkup.append(answer, asset.id, description, 40_000)
                else -> kotlin.error("Recall field is unavailable")
            }
        }
        TextButton({ guide = !guide }) { Text(if (guide) "Hide keyword guidance" else "Optional keyword guidance") }
        if (guide) {
            Text("Keywords guide recall; they cannot determine whether an explanation is semantically correct.")
            OutlinedTextField(required, { required = it }, label = { Text("Required keywords (one per line)") }, minLines = 2, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(supporting, { supporting = it }, label = { Text("Supporting keywords (one per line)") }, minLines = 2, modifier = Modifier.fillMaxWidth())
            NumberField("Coverage threshold (0–100)", threshold, { threshold = it })
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        EditorActions(dirty, saving, {
            runCatching { RecallQuestion(questionId, prompt, answer, KeywordPolicy(required.lines().map { it.trim() }.filter { it.isNotBlank() }, supporting.lines().map { it.trim() }.filter { it.isNotBlank() }, threshold.toInt())).also { it.validate() } }
                .onSuccess { draft -> vm.save(bank.copy(questions = if (create) bank.questions + draft else bank.questions.map { if (it.id == questionId) draft else it }), { close() }) }.onFailure { error = it.message ?: "Check the question and keywords" }
        }, { close() })
    }
    if (preview) RichPreviewDialog("Recall preview", listOf("Question" to prompt, "Model answer" to answer)) { preview = false }
}
private fun RecallQuestion?.keywordsOrEmpty(required: Boolean): String = (if (required) this?.keywords?.required else this?.keywords?.supporting)?.joinToString("\n") ?: ""
