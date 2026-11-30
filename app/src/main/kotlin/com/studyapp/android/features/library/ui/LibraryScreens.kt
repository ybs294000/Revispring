@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
        if(!state.preferences.onboardingComplete)item {OutlinedCard(Modifier.fillMaxWidth()) {Column(Modifier.padding(12.dp)){
            Text("Start with a small study session",style=MaterialTheme.typography.titleMedium)
            Text("Explore the tools, optional permissions and backup choices.")
            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                TextButton({open("getting-started")}){Text("Quick tour & examples")}
                TextButton({vm.preferences {it.copy(onboardingComplete=true)}}){Text("Dismiss welcome")}
            }
        }}}

        item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { add = true }) { Text("New subject") }
            OutlinedButton(onClick = { import.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) { Text("Import") }
        } }
        item { OutlinedTextField(search, { search = it }, label = { Text("Search subjects") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        item { TextButton({open("knowledge")}){Text("Search all content & shortcuts")} }
        item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilterChip(!archived, { archived = false }, label = { Text("Active") }); FilterChip(archived, { archived = true }, label = { Text("Archived") }) } }
        if (subjects.isEmpty()) item {
            EmptyState(if (search.isBlank()) "A fresh page" else "No matching subjects", "Create a subject, import a study pack, or explore a sample quiz.", if (!archived && search.isBlank()) "Try a sample quiz" else null) { vm.demo() }
        }
        items(subjects, key = { it.id }) { s ->
            val quizzes = state.library.quizzes.filter { it.subjectId == s.id }
            val decks = state.library.study.decks.filter { it.subjectId == s.id }
            val notes = state.library.study.notes.filter { it.subjectId == s.id }
            val banks = state.library.study.qaBanks.filter { it.subjectId == s.id }
            val count = quizzes.size + decks.size + notes.size + banks.size
            val itemCount = quizzes.sumOf { it.questions.size } + decks.sumOf { it.cards.size } + banks.sumOf { it.questions.size } + notes.size
            ElevatedCard(onClick = { open("subject/${s.id}") }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(s.name, style = MaterialTheme.typography.titleLarge)
                    Text("$count study collections · $itemCount items", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    if (add) NameDialog("New subject", onDismiss = { add = false }) { name -> vm.task { vm.repository.save(Subject(name = name)) } }
}

enum class StudyCategory(val label: String) { QUIZZES("Quizzes"), DECKS("Flashcards"), NOTES("Notes"), QA("Q&A"), SHEETS("Revision sheets") }

@OptIn(ExperimentalLayoutApi::class)
@Composable fun SubjectScreen(id: String, state: AppState, vm: AppViewModel, open: (String) -> Unit, back: () -> Unit, initialChapter:String?=null,onChapterSelected:((String?)->Unit)?=null) {

    var delete by rememberSaveable(id) { mutableStateOf(false) }
    var chapterDelete by rememberSaveable(id) { mutableStateOf<String?>(null) }
    var selectedChapter by rememberSaveable(id,initialChapter) { mutableStateOf(initialChapter) }
    if(delete)com.studyapp.android.features.recovery.ui.TrashContentDialog(ContentRef(ContentKind.SUBJECT,id),vm,{delete=false}){delete=false;back()}
    chapterDelete?.let {child->com.studyapp.android.features.recovery.ui.TrashContentDialog(ContentRef(ContentKind.UNIT,child),vm,{chapterDelete=null}){
        chapterDelete=null;if(selectedChapter==child){selectedChapter=null;onChapterSelected?.invoke(null)}
    }}
    val subject = state.library.subjects.find { it.id == id }
    if (subject == null) { EmptyState("Subject unavailable", "It may have been deleted."); return }
    var category by rememberSaveable(id) { mutableStateOf(StudyCategory.QUIZZES.name) }
    val tab = StudyCategory.valueOf(category)
    var edit by remember { mutableStateOf(false) }
    var chapterDialog by remember { mutableStateOf(false) }; var chapterEdit by remember { mutableStateOf<Chapter?>(null) }
    var manageChapters by remember { mutableStateOf(false) }
    var create by remember { mutableStateOf(false) }; var generate by rememberSaveable(id) { mutableStateOf(false) }
    var generatedTarget by rememberSaveable(id){mutableStateOf<String?>(null)}
    val generating by vm.busy.collectAsStateWithLifecycle()
    val draftsChanged by vm.editors.changes.collectAsStateWithLifecycle()
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateAsState()
    LaunchedEffect(generatedTarget,draftsChanged,generating,lifecycleState){
        val target=generatedTarget ?: return@LaunchedEffect
        if(lifecycleState!=Lifecycle.State.RESUMED)return@LaunchedEffect
        try {
            val ready=vm.editors.list().drafts.singleOrNull {it.draft.kind==com.studyapp.engine.EditorKind.NOTE && it.draft.target.id==target}
            if(ready!=null){
                generatedTarget=null;generate=false
                val draft=ready.draft
                open("note-edit/${android.net.Uri.encode(draft.parent.id)}/${android.net.Uri.encode(draft.target.id)}?create=true&draft=${android.net.Uri.encode(draft.id)}")
            }else if(!generating){generatedTarget=null;if(vm.message.value==null)vm.message.value="Sheet generation was interrupted. Try again or check Saved drafts."}
        }catch(cancelled:kotlinx.coroutines.CancellationException){throw cancelled}catch(_:Exception){
            generatedTarget=null;vm.message.value="Could not open the prepared sheet. Its private draft was kept; check Saved drafts."
        }
    }
    var search by rememberSaveable(id, category) { mutableStateOf("") }
    val chapters = state.library.chapters.filter { it.subjectId == id }
    val study = state.library.study
    val importMd = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let { uri -> vm.importNote(uri, id, selectedChapter, tab == StudyCategory.SHEETS) } }
    val importNotes = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let { uri -> vm.previewMarkdownBundle(uri, id, selectedChapter) } }
    var ankiOptions by rememberSaveable { mutableStateOf(false) }
    var keepAnkiSchedule by rememberSaveable { mutableStateOf(false) }
    var ankiUnit by rememberSaveable { mutableStateOf<String?>(null) }
    val importAnki = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let { uri -> vm.previewAnki(uri, id, ankiUnit, keepAnkiSchedule) } }
    fun matches(subjectId: String, chapterId: String?, text: String) = subjectId == id && (selectedChapter == null || chapterId == selectedChapter) && text.contains(search, true)
    fun addNote(sheet: Boolean) { open("note-edit/$id/${newId()}?create=true&sheet=$sheet&chapter=${selectedChapter.orEmpty()}") }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { PageTitle(subject.name, if (subject.archived) "Archived subject" else "Choose what you want to study.") }
        item { Row { TextButton({ edit = true }) { Text("Rename") }; TextButton({ vm.task { vm.repository.save(subject.copy(archived = !subject.archived)) } }) { Text(if (subject.archived) "Unarchive" else "Archive") }; TextButton({ delete = true }) { Text("Delete") } } }
        item { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { StudyCategory.entries.forEach { c -> FilterChip(tab == c, { category = c.name }, label = { Text(c.label) }) } } }
        item { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ when (tab) { StudyCategory.NOTES -> addNote(false); StudyCategory.SHEETS -> addNote(true); else -> create = true } }) { Text(when(tab) { StudyCategory.QUIZZES -> "New quiz"; StudyCategory.DECKS -> "New deck"; StudyCategory.NOTES -> "New note"; StudyCategory.QA -> "New Q&A bank"; StudyCategory.SHEETS -> "New sheet" }) }
            if (tab == StudyCategory.SHEETS) OutlinedButton({ generate = true }) { Text("Generate from content") }
            TextButton({ chapterDialog = true }) { Text("New chapter") }
            TextButton({ open("recall-settings/SUBJECT/$id") }) { Text("Recall settings") }
            TextButton({ open("documents/$id") }) {Text("PDF documents")}
            TextButton({ open("audio/$id") }) { Text("Audio notes & playlists") }
            TextButton({ open("manage-collections/$id") }) { Text("Manage collections") }
            ExportBundleButton(
                if (selectedChapter == null) BundleSelection(subjectIds = setOf(id)) else BundleSelection(chapterIds = setOf(selectedChapter!!)),
                label = if (selectedChapter == null) "Export subject bundle" else "Export chapter bundle", export = vm::exportSelection,
            )
            if (tab in listOf(StudyCategory.NOTES, StudyCategory.SHEETS)) TextButton({ importMd.launch(arrayOf("text/*", "application/octet-stream")) }) { Text("Import Markdown") }
            if (tab == StudyCategory.NOTES) TextButton({ importNotes.launch(arrayOf("application/zip", "application/octet-stream")) }) { Text("Import Markdown bundle") }
            if (tab == StudyCategory.DECKS) TextButton({ ankiOptions = true }) { Text("Import Anki package") }
        } }
        if (chapters.isNotEmpty()) item { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ manageChapters = true }) { Text("Chapters") }
            FilterChip(selectedChapter == null, { selectedChapter = null;onChapterSelected?.invoke(null) }, label = { Text("All") })
            chapters.forEach { c -> FilterChip(selectedChapter == c.id, { selectedChapter = c.id;onChapterSelected?.invoke(c.id) }, label = { Text(c.name) }) }
        } }
        item { OutlinedTextField(search, { search = it }, label = { Text("Search ${tab.label.lowercase()}") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        when (tab) {
            StudyCategory.QUIZZES -> {
                val list = state.library.quizzes.filter { matches(it.subjectId, it.chapterId, it.title) }
                if (list.isEmpty()) item { EmptyState("Ready when you are", "Create a quiz, then add questions or import a CSV file.") }
                items(list, key = { it.id }) { q -> StudySourceCard(q.title, "${q.questions.size} questions") { open("quiz/${q.id}") } }
            }
            StudyCategory.DECKS -> {
                val list = study.decks.filter { matches(it.subjectId, it.chapterId, it.title) }
                if (list.isEmpty()) item { EmptyState("Build a little recall", "Create a deck and add cards with a front, back and optional hint.") }
                items(list, key = { it.id }) { d -> StudySourceCard(d.title, "${d.cards.size} cards") { open("deck/${d.id}") } }
            }
            StudyCategory.QA -> {
                val list = study.qaBanks.filter { matches(it.subjectId, it.chapterId, it.title + " " + it.questions.joinToString(" ") { q -> q.prompt }) }
                if (list.isEmpty()) item { EmptyState("Explain it in your own words", "Collect questions, model answers and optional keyword guidance.") }
                items(list, key = { it.id }) { q -> StudySourceCard(q.title, "${q.questions.size} recall prompts") { open("qa/${q.id}") } }
            }
            else -> {
                val list = study.notes.filter { it.sheet == (tab == StudyCategory.SHEETS) && matches(it.subjectId, it.chapterId, it.title + " " + it.markdown + " " + it.tags.joinToString(" ")) }
                if (list.isEmpty()) item { EmptyState("Space for the important ideas", "Write a Markdown ${if (tab == StudyCategory.SHEETS) "revision sheet" else "note"}, or import one from a file.") }
                items(list, key = { it.id }) { n -> StudySourceCard(n.title, n.tags.joinToString(" · ").ifBlank { if (n.sheet) "Revision sheet" else "Note" }) { open("note/${n.id}") } }
            }
        }
    }
    if (edit) NameDialog("Rename subject", subject.name, { edit = false }) { vm.task { vm.repository.save(subject.copy(name = it)) } }
    if (chapterDialog) NameDialog("New chapter", onDismiss = { chapterDialog = false }) { vm.task { vm.repository.save(Chapter(subjectId = id, name = it)) } }
    chapterEdit?.let { c -> NameDialog("Rename chapter", c.name, { chapterEdit = null }) { vm.task { vm.repository.save(c.copy(name = it)) } } }
    if (manageChapters) AlertDialog(onDismissRequest = { manageChapters = false }, title = { Text("Manage chapters") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) { chapters.forEach { c -> Text(c.name); Row { TextButton({ manageChapters = false; chapterEdit = c }) { Text("Rename") }; TextButton({ manageChapters = false; chapterDelete = c.id }) { Text("Delete") } } } }
    }, confirmButton = { TextButton({ manageChapters = false }) { Text("Close") } })
    if (create) NameDialog(when(tab) { StudyCategory.DECKS -> "New deck"; StudyCategory.QA -> "New Q&A bank"; else -> "New quiz" }, onDismiss = { create = false }) { name -> when(tab) {
        StudyCategory.DECKS -> { val d = Deck(subjectId = id, chapterId = selectedChapter, title = name); vm.save(d) { open("deck/${d.id}") } }
        StudyCategory.QA -> { val q = QaBank(subjectId = id, chapterId = selectedChapter, title = name); vm.save(q) { open("qa/${q.id}") } }
        else -> { val q = Quiz(subjectId = id, chapterId = selectedChapter, title = name, config = state.preferences.defaults); vm.saveQuiz(q) { open("quiz/${q.id}") } }
    } }
    if (ankiOptions) AlertDialog(onDismissRequest = { ankiOptions = false }, title = { Text("Import Anki package") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Choose an .apkg file. Decks become self-rated flashcards. Original notes/templates are retained for compatibility; scripts, players and unsupported content are listed in the preview.")
            SwitchRow("Import existing due dates", keepAnkiSchedule, "Off starts a fresh native schedule. On maps common due dates/intervals; Revispring does not run Anki's FSRS algorithm. Existing local progress is never reset by reimport.") { keepAnkiSchedule = it }
        }
    }, confirmButton = { TextButton({ ankiUnit = selectedChapter; ankiOptions = false; importAnki.launch(arrayOf("*/*")) }) { Text("Choose .apkg file") } }, dismissButton = { TextButton({ ankiOptions = false }) { Text("Cancel") } })
    if(generate)SheetGenerator(subject.name,generating,{generate=false}){title,notes,cards,qa,quizzes->
        val target=com.studyapp.engine.newId();generatedTarget=target
        vm.generateSheet(target,id,selectedChapter,title,notes,cards,qa,quizzes)
    }
}
@Composable private fun StudySourceCard(title: String, detail: String, onClick: () -> Unit) {
    ElevatedCard(onClick, Modifier.fillMaxWidth()) { Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { Text(title, style = MaterialTheme.typography.titleLarge); Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
}
@Composable private fun SheetGenerator(subject: String,busy:Boolean, dismiss: () -> Unit, generate: (String, Boolean, Boolean, Boolean, Boolean) -> Unit) {
    var title by rememberSaveable { mutableStateOf(com.studyapp.engine.DraftForms.label("Revision · $subject",300)) }
    var notes by rememberSaveable { mutableStateOf(true) }; var cards by rememberSaveable { mutableStateOf(true) }; var qa by rememberSaveable { mutableStateOf(true) }; var quizzes by rememberSaveable { mutableStateOf(true) }
    var inputError by remember {mutableStateOf<String?>(null)}
    AlertDialog(onDismissRequest = {if(!busy)dismiss()}, title = { Text("Build a revision sheet") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            OutlinedTextField(title, {if(it.length<=4096){title=it;inputError=null}else inputError="Title input is too long. Your previous text was kept."}, enabled=!busy,label = { Text("Sheet title") },isError=title.length>300 || inputError!=null)
            if(title.length>300)Text("Use at most 300 characters for the sheet title.",color=MaterialTheme.colorScheme.error)
            inputError?.let {Text(it,color=MaterialTheme.colorScheme.error)}
            Text("Creates an editable snapshot from this subject and selected chapter. Review the generated text before saving.")
            SwitchRow("Notes", notes) { notes = it }; SwitchRow("Flashcards", cards) { cards = it }; SwitchRow("Q&A model answers", qa) { qa = it }; SwitchRow("Quiz answers & explanations", quizzes) { quizzes = it }
        }
    }, confirmButton = { TextButton({ generate(title.trim(), notes, cards, qa, quizzes) }, enabled = !busy && title.isNotBlank() && title.length<=300 && (notes || cards || qa || quizzes)) { Text("Generate") } }, dismissButton = { TextButton(dismiss,enabled=!busy) { Text("Cancel") } })
}
