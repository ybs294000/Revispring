package com.studyapp.android.features.ai.ui

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studyapp.android.core.ui.*
import com.studyapp.android.data.asPack
import com.studyapp.android.features.ai.*
import com.studyapp.android.features.app.*
import com.studyapp.engine.*
import kotlinx.coroutines.*

@Composable fun AiScreen(app:AppState,vm:AppViewModel,open:(String)->Unit){
    val ai by vm.ai.state.collectAsStateWithLifecycle();var setup by rememberSaveable {mutableStateOf(true)};var reset by rememberSaveable {mutableStateOf(false)}
    LaunchedEffect(Unit){vm.ai.initialize()};LifecycleEventEffect(Lifecycle.Event.ON_PAUSE){vm.ai.flush()}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        PageTitle("AI study assistant","Optional online help. Ordinary study stays offline.")
        Text("AI can make mistakes. Review generated material before saving; answer feedback never changes quiz scores.",style=MaterialTheme.typography.bodySmall)
        if(!ai.loaded){LinearProgressIndicator(Modifier.fillMaxWidth());return@Column}
        OutlinedButton({setup=!setup}){Text(if(setup)"Hide AI settings" else "AI settings")}
        if(setup)AiSetup(ai,vm)
        ai.error?.let {Text(it,color=MaterialTheme.colorScheme.error,modifier=Modifier.semantics {liveRegion=LiveRegionMode.Polite})}
        ai.diskError?.let {Text(it,color=MaterialTheme.colorScheme.error);TextButton(vm.ai::flush){Text("Retry private save")}}
        val record=ai.record
        if(record==null){Text("The retained private workspace needs attention.");Button({reset=true}){Text("Discard AI workspace")};return@Column}
        when(record.phase){
            AiPhase.DRAFT,AiPhase.INTERRUPTED->AiComposer(app,ai,vm)
            AiPhase.REVIEW->{
                Text("Review what will be sent",style=MaterialTheme.typography.titleLarge)
                Text("Provider: Groq · Model: ${record.request?.model}")
                Text("The study text below is sent to Groq; no other library content is included. Your provider's quota, billing and data controls apply.")
                SelectionText(AiAuthoring.outgoing(requireNotNull(record.request)))
                Button(vm.ai::send,enabled=ai.settings.enabled && !ai.working,modifier=Modifier.fillMaxWidth()){Text("Send reviewed request")}
                TextButton(vm.ai::returnToEditor,enabled=!ai.working){Text("Back to request")}
            }
            AiPhase.REQUESTING->{LinearProgressIndicator(Modifier.fillMaxWidth());Text("Requesting study material from Groq…");OutlinedButton(vm.ai::stop){Text("Stop request")};Text("Stopping prevents an automatic retry; a provider may already have received the reviewed text.",style=MaterialTheme.typography.bodySmall)}
            AiPhase.RESULT,AiPhase.SAVING->AiResult(app,ai,vm)
            AiPhase.SAVED->{Text("Saved to your library",style=MaterialTheme.typography.titleLarge);Text("${record.saved.size} collection or note saved. Existing attempts and scores were not changed.")
                record.saved.forEach {ref->
                    val destination=when(ref.kind){
                        ContentKind.NOTE->"note" to "note"
                        ContentKind.QUIZ->"quiz" to "quiz"
                        ContentKind.DECK->"deck" to "flashcard deck"
                        ContentKind.QA_BANK->"qa" to "Q&A bank"
                        else->null
                    }
                    val exists=when(ref.kind){ContentKind.NOTE->app.library.study.notes.any {it.id==ref.id};ContentKind.QUIZ->app.library.quizzes.any {it.id==ref.id};ContentKind.DECK->app.library.study.decks.any {it.id==ref.id};ContentKind.QA_BANK->app.library.study.qaBanks.any {it.id==ref.id};else->false}
                    destination?.let {(route,label)->Button({open("$route/${android.net.Uri.encode(ref.id)}")},enabled=exists,modifier=Modifier.fillMaxWidth()){Text("Open saved $label")}}
                    if(!exists)Text("The saved item is not currently available in your active library.",style=MaterialTheme.typography.bodySmall)
                }
            }
        }
        record.error?.takeIf {it!=ai.error}?.let {Text(it,color=MaterialTheme.colorScheme.error)}
        TextButton({reset=true},enabled=!ai.working){Text("Start a new AI request")}
        Text("Private AI requests and unfinished results stay on this device and are excluded from library backups. Save accepted results to your library first.",style=MaterialTheme.typography.bodySmall)
    }
    if(reset)ConfirmDialog("Discard private AI workspace?","The current request/result is removed from this device. Saved library content and your separately stored key stay unchanged.",{reset=false}){vm.ai.newWorkspace()}
}
@Composable private fun SelectionText(value:String){androidx.compose.foundation.text.selection.SelectionContainer {Text(value)}}
@Composable private fun AiSetup(ai:AiState,vm:AppViewModel){
    val context=LocalContext.current
    var linkError by remember {mutableStateOf<String?>(null)}
    fun openProviderPage(url:String){
        linkError=null
        runCatching {context.startActivity(Intent(Intent.ACTION_VIEW,url.toUri()))}.onFailure {linkError="A browser could not open this page. Copy this address into your browser: $url"}
    }
    val key = remember {TextFieldState()}
    var enabled by rememberSaveable {mutableStateOf(ai.settings.enabled)};var adult by rememberSaveable {mutableStateOf(ai.settings.adult)};var terms by rememberSaveable {mutableStateOf(ai.settings.terms)}
    var model by rememberSaveable {mutableStateOf(ai.settings.model)};var forget by rememberSaveable {mutableStateOf(false)}
    Text(if(ai.settings.enabled)"Online AI is enabled" else "Online AI is off",style=MaterialTheme.typography.titleMedium)
    Text("Use your own Groq API key. A Free account has provider-set limits; a paid account can incur provider charges. Revispring does not upgrade your account or switch models automatically.")
    OutlinedButton({openProviderPage("https://console.groq.com/keys")}){Text("Open Groq key setup")}
    TextButton({openProviderPage("https://console.groq.com/docs/your-data")}){Text("Provider privacy & data controls")}
    linkError?.let {SelectionText(it)}
    SwitchRow("I am 18 or older and eligible to use Groq",adult){value->adult=value;if(!value){enabled=false;vm.ai.configure(false,false,terms,model)}}
    SwitchRow("I accept the provider terms and selected-text processing",terms){value->terms=value;if(!value){enabled=false;vm.ai.configure(false,adult,false,model)}}
    TextButton({openProviderPage("https://console.groq.com/docs/legal/services-agreement")}){Text("Read Groq provider terms")}
    OutlinedSecureTextField(state=key,label={Text(if(ai.settings.hasKey)"Replacement API key (optional)" else "Groq API key")},textObfuscationMode=TextObfuscationMode.Hidden,keyboardOptions=KeyboardOptions(autoCorrectEnabled=false,keyboardType=KeyboardType.Password),enabled=!ai.working,modifier=Modifier.fillMaxWidth())
    Text(if(ai.settings.hasKey)"A key is saved with Android Keystore encryption. Keys are excluded from backups." else "No provider key saved.",style=MaterialTheme.typography.bodySmall)
    listOf("openai/gpt-oss-20b" to "GPT-OSS 20B","openai/gpt-oss-120b" to "GPT-OSS 120B").forEach {(id,label)->FilterChip(model==id,{model=id},enabled=!ai.working,label={Text(label)})}
    SwitchRow("Enable online AI",enabled){value->enabled=value;if(!value)vm.ai.configure(false,adult,terms,model)}
    Button({val submitted=key.text.toString().takeIf {it.isNotBlank()};key.edit {replace(0,length,"")};vm.ai.configure(enabled,adult,terms,model,submitted)},enabled=!ai.working && (!enabled || adult && terms && (ai.settings.hasKey || key.text.isNotBlank())),modifier=Modifier.fillMaxWidth()){Text("Apply AI settings")}
    TextButton({forget=true},enabled=!ai.working || ai.record?.phase==AiPhase.REQUESTING){Text("Forget AI key")}
    if(forget)ConfirmDialog("Forget AI key?","AI is disabled and its encrypted key/settings are removed. Your study library and private AI result stay unchanged.",{forget=false}){key.edit {replace(0,length,"")};enabled=false;adult=false;terms=false;vm.ai.forgetKey()}
}
@Composable private fun AiComposer(app:AppState,ai:AiState,vm:AppViewModel){
    val record=ai.record ?: return
    var taskMenu by remember {mutableStateOf(false)};var sources by rememberSaveable {mutableStateOf(false)};var noteTarget by rememberSaveable {mutableStateOf(false)}
    Box {OutlinedButton({taskMenu=true},enabled=!ai.working){Text(record.task.label)};DropdownMenu(taskMenu,{taskMenu=false}){AiTask.entries.forEach {task->DropdownMenuItem(text={Text(task.label)},onClick={taskMenu=false;vm.ai.edit {it.copy(task=task,targetNote=null)}})}}}
    AiDestination(app,record,ai.working){subject,chapter->vm.ai.edit {it.copy(subject=subject,chapter=chapter)}}
    if(record.task==AiTask.REVISE_NOTE){
        OutlinedButton({noteTarget=true},enabled=!ai.working){Text(app.library.study.notes.find {it.id==record.targetNote}?.title?.let {"Revise: $it"} ?: "Choose note to revise")}
        Text("The chosen note's text will be included in the send preview. A changed source is protected at Save.",style=MaterialTheme.typography.bodySmall)
    }
    OutlinedTextField(record.instruction,{value->vm.ai.edit {it.copy(instruction=value)}},label={Text(if(record.task==AiTask.EVALUATE)"Your answer and what to review" else "What should the AI help with?")},enabled=!ai.working,minLines=3,maxLines=8,supportingText={Text("Up to 4,000 characters. Include your answer here for advisory evaluation.")},modifier=Modifier.fillMaxWidth())
    if(record.task in listOf(AiTask.QUIZ,AiTask.CARDS,AiTask.QA))OutlinedTextField(record.countText,{value->vm.ai.edit {it.copy(countText=value)}},label={Text("Number of items (1–10)")},enabled=!ai.working,singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth())
    SwitchRow("Include my study profile",record.includeProfile,"Only the saved profile text you can review is added; no inferred study history is sent."){value->vm.ai.edit {it.copy(includeProfile=value)}}
    if(record.includeProfile && app.preferences.aiStudyProfile.text().isBlank())Text("Your study profile is empty. Configure it from Settings if you want persistent learning preferences.")
    OutlinedButton({sources=true},enabled=!ai.working){Text("Choose source text · ${record.selected.size}/5")}
    record.selected.forEach {ref->Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text("${ref.kind.label} selected",Modifier.weight(1f));TextButton({vm.ai.edit {it.copy(selected=it.selected-ref)}}){Text("Remove source")}}}
    Button({vm.ai.prepare(app.preferences.defaults,app.preferences.aiStudyProfile)},enabled=ai.settings.enabled && !ai.working && record.instruction.isNotBlank(),modifier=Modifier.fillMaxWidth()){Text(if(ai.working)"Preparing…" else "Review request before sending")}
    if(!ai.settings.enabled)Text("Enable eligible user-key AI in the settings above. Ordinary study remains available.")
    if(sources || noteTarget)AiSourceDialog(app,record.subject,noteTarget,{sources=false;noteTarget=false}){ref->
        if(noteTarget){val note=app.library.study.notes.find {it.id==ref.id};vm.ai.edit {it.copy(targetNote=ref.id,subject=note?.subjectId ?: it.subject,chapter=note?.chapterId)}}else vm.ai.edit {it.copy(selected=(it.selected+ref).distinct())}
        sources=false;noteTarget=false
    }
}
@Composable private fun AiDestination(app:AppState,record:AiRecord,busy:Boolean,select:(String,String?)->Unit){
    var choosing by rememberSaveable {mutableStateOf(false)}
    OutlinedButton({choosing=true},enabled=!busy){Text(app.library.subjects.find {it.id==record.subject}?.name?.let {"Destination: $it"} ?: "Choose destination subject")}
    record.subject?.let {subject->ChapterPicker(app.library.chapters.filter {it.subjectId==subject},record.chapter){select(subject,it)}}
    if(choosing)AlertDialog(onDismissRequest={choosing=false},title={Text("Destination subject")},text={Column(Modifier.verticalScroll(rememberScrollState())){
        app.library.subjects.forEach {subject->TextButton({select(subject.id,null);choosing=false}){Text(subject.name)}}
        if(app.library.subjects.isEmpty())Text("Create a subject in your library first.")
    }},confirmButton={TextButton({choosing=false}){Text("Close")}})
}
@Composable private fun AiSourceDialog(app:AppState,subject:String?,notesOnly:Boolean,dismiss:()->Unit,select:(ContentRef)->Unit){
    var query by remember {mutableStateOf("")};var values by remember {mutableStateOf<List<Pair<ContentRef,String>>>(emptyList())};var more by remember {mutableStateOf(false)}
    LaunchedEffect(app.library,subject,query,notesOnly){val job=currentCoroutineContext();val result=withContext(Dispatchers.Default){AiAuthoring.choices(app.library.asPack(),subject,query,notesOnly){job.ensureActive()}};values=result.first;more=result.second}
    AlertDialog(onDismissRequest=dismiss,title={Text(if(notesOnly)"Choose note to revise" else "Choose individual source")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
        OutlinedTextField(query,{if(it.length<=128)query=it},label={Text("Find source titles")},singleLine=true,modifier=Modifier.fillMaxWidth())
        values.forEach {(ref,label)->TextButton({select(ref)},modifier=Modifier.fillMaxWidth()){Text("${ref.kind.label}: $label")}}
        if(more)Text("Showing 100 matches. Refine the search.")
        if(values.isEmpty())Text("No matching individual study content in this subject.")
    }},confirmButton={TextButton(dismiss){Text("Close")}})
}
@Composable private fun AiResult(app:AppState,ai:AiState,vm:AppViewModel){
    val record=ai.record ?: return;var raw by rememberSaveable {mutableStateOf(false)}
    Text("Review generated result",style=MaterialTheme.typography.titleLarge)
    val preview=ai.preview
    if(preview!=null){
        Text(preview.title,style=MaterialTheme.typography.titleMedium)
        if(preview.text.isNotBlank())RichContent(preview.text)
        if(preview.feedback.isNotBlank()){Text("AI suggestion: ${preview.suggestedPercent}% · advisory only");RichContent(preview.feedback)}
        preview.items.forEachIndexed {i,item->OutlinedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text("Item ${i+1}");if(record.task==AiTask.QUIZ)Text(item.type.label);if(record.task==AiTask.CARDS)Text("Card mode: ${item.cardMode.name.lowercase()}");RichContent(item.prompt)
            item.options.forEachIndexed {index,text->Text("${index+1}. $text${if(index in item.correct)" · answer" else ""}")}
            if(item.answer.isNotBlank())RichContent(item.answer)
            if(item.hint.isNotBlank())Text("Hint: ${item.hint}")
            if(item.explanation.isNotBlank())RichContent(item.explanation)
            if(record.task==AiTask.QUIZ && item.type==QuestionType.NUMERICAL)Text("Absolute tolerance: ${item.absoluteTolerance} · Relative tolerance: ${item.relativeTolerance}")
            if(record.task==AiTask.QUIZ && item.type==QuestionType.DESCRIPTIVE)Text("Word guidance: ${item.minimumWords}–${item.maximumWords} · self-assessed")
            if(item.typedAnswers.isNotEmpty())Text("Typed answers: ${item.typedAnswers.joinToString(" / ")} · case ${if(item.caseSensitive)"sensitive" else "insensitive"}")
            if(record.task==AiTask.CARDS && item.cardMode==NativeCardMode.TEMPLATE){Text("Front template: ${item.frontTemplate}");Text("Back template: ${item.backTemplate}")}
            if(record.task==AiTask.QA){Text("Required keywords: ${item.requiredKeywords.joinToString(", ").ifBlank {"None"}}");Text("Supporting keywords: ${item.supportingKeywords.joinToString(", ").ifBlank {"None"}}");Text("Keyword guidance threshold: ${item.threshold}%")}
            item.blanks.forEach {Text("${it.label}: ${it.accepted.joinToString(" / ")} · case ${if(it.caseSensitive)"sensitive" else "insensitive"}")}
            if(item.left.isNotEmpty())item.left.forEachIndexed {index,left->Text("$left → ${item.matches.getOrNull(index)?.let {item.right.getOrNull(it)} ?: "Missing match"}")}
            if(item.order.isNotEmpty())Text("Correct order: "+item.order.mapNotNull {item.options.getOrNull(it)}.joinToString(" → "))
            if(item.passageText.isNotBlank())RichContent(item.passageText)
            if(item.rubric.isNotEmpty())Text("Rubric: ${item.rubric.joinToString("; ")}")
        }}}
    }else Text("Validate the edited JSON to restore the preview and enable Save.")
    TextButton({raw=!raw}){Text(if(raw)"Hide generated JSON" else "Edit generated JSON")}
    if(raw){OutlinedTextField(record.outputText,vm.ai::editOutput,label={Text("Generated JSON")},enabled=!ai.working,minLines=4,maxLines=12,modifier=Modifier.fillMaxWidth());OutlinedButton(vm.ai::validateOutput,enabled=!ai.working){Text("Validate edited result")}}
    AiDestination(app,record,ai.working,vm.ai::destination)
    if(record.task==AiTask.REVISE_NOTE)Text("Save revision updates the originally selected note if it is unchanged. Save as a new note uses the destination above.")
    Button({vm.ai.save()},enabled=preview!=null && !ai.working,modifier=Modifier.fillMaxWidth()){Text(if(ai.working)"Saving…" else if(record.task==AiTask.REVISE_NOTE)"Save revision" else "Save result to library")}
    if(record.task==AiTask.REVISE_NOTE)OutlinedButton({vm.ai.save(true)},enabled=preview!=null && !ai.working,modifier=Modifier.fillMaxWidth()){Text("Save as a new note")}
}
