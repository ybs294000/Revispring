package com.studyapp.android.features.learning.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studyapp.android.core.ui.*
import com.studyapp.android.data.*
import com.studyapp.android.features.app.*
import com.studyapp.android.features.authoring.ui.*
import com.studyapp.engine.*
import kotlinx.coroutines.CancellationException

@Composable fun RecallEditor(bankId:String,questionId:String,create:Boolean,state:AppState,vm:AppViewModel,draftId:String?=null,openCopy:((String)->Unit)?=null,back:()->Unit){
    var journalId by rememberSaveable(questionId,draftId){mutableStateOf(draftId)}
    var session by remember(questionId,draftId){mutableStateOf<AuthoringDraftSession?>(null)}
    var error by remember {mutableStateOf<String?>(null)};var retry by remember {mutableIntStateOf(0)}
    LaunchedEffect(bankId,questionId,draftId,retry){try{
        when(val opened=vm.editors.openQa(bankId,questionId,create,journalId)){
            is DraftOpen.Ready->{journalId=opened.session.state.value.record.id;session=opened.session}
            is DraftOpen.Finished->{if(opened.target!=null && opened.target!=questionId && opened.parent!=null && openCopy!=null)openCopy(opened.parent.id) else back()}
        }
    }catch(cancelled:CancellationException){throw cancelled}catch(failure:Exception){error=failure.message ?: "Could not open this draft. Existing work has been kept."}}
    val active=session
    if(active==null){Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        PageTitle("Opening draft");if(error==null)LinearProgressIndicator(Modifier.fillMaxWidth()) else {Text(error!!);Button({error=null;retry++}){Text("Retry draft")}};TextButton(back){Text("Back")}
    };return}
    RecallEditorContent(active,questionId,create,state,vm,openCopy,back)
}
@Composable private fun RecallEditorContent(session:AuthoringDraftSession,questionId:String,create:Boolean,state:AppState,vm:AppViewModel,openCopy:((String)->Unit)?,back:()->Unit){
    val status by session.state.collectAsStateWithLifecycle();val busy by vm.busy.collectAsStateWithLifecycle()
    val form=remember(status.record.text.digest){QaDrafts.form(status.record.text.current)};val question=form.question
    var guide by rememberSaveable(status.record.id){mutableStateOf(false)};var preview by rememberSaveable(status.record.id){mutableStateOf(false)}
    var leaving by rememberSaveable(status.record.id){mutableStateOf(false)};var copying by rememberSaveable(status.record.id){mutableStateOf(false)}
    val focus=LocalFocusManager.current
    LaunchedEffect(status.completed){if(status.completed){status.error?.let {vm.message.value=it};if(status.savedTarget!=null && status.savedTarget!=questionId && status.savedParent!=null && openCopy!=null)openCopy(status.savedParent!!.id) else back()}}
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE){session.flush()}
    BackHandler {if(!status.working && !busy)leaving=true}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        PageTitle(if(create)"New recall prompt" else "Edit recall prompt")
        DraftControls(status,session)
        OutlinedTextField(question.prompt,{value->session.editQa("prompt"){it.copy(question=it.question.copy(prompt=value))}},label={Text("Recall question")},enabled=!status.working,minLines=3,maxLines=8,modifier=Modifier.fillMaxWidth(),isError=question.prompt.length>20000,supportingText=if(question.prompt.length>20000){{Text("Use at most 20,000 characters before saving. Your draft text is kept.")}}else null)
        OutlinedTextField(question.answer,{value->session.editQa("answer"){it.copy(question=it.question.copy(answer=value))}},label={Text("Model answer")},enabled=!status.working,minLines=5,maxLines=10,modifier=Modifier.fillMaxWidth(),isError=question.answer.length>40000,supportingText=if(question.answer.length>40000){{Text("Use at most 40,000 characters before saving. Your draft text is kept.")}}else null)
        PreviewContentButton {focus.clearFocus();preview=true}
        if(!status.working)AttachImageButton(listOf(ImageField("prompt","Recall question"),ImageField("answer","Model answer")),{uri->check(!session.closed && !session.state.value.working){"This editor is closing"};vm.importImage(uri,status.record.id)}){field,asset,description->
            session.editQa("image"){current->current.copy(question=when(field){
                "prompt"->current.question.copy(prompt=ImageMarkup.append(current.question.prompt,asset.id,description,20000))
                "answer"->current.question.copy(answer=ImageMarkup.append(current.question.answer,asset.id,description,40000))
                else->error("Recall field is unavailable")
            })}
        }
        TextButton({guide=!guide}){Text(if(guide)"Hide keyword guidance" else "Optional keyword guidance")}
        if(guide){
            Text("Keywords guide recall; they cannot determine whether an explanation is semantically correct.")
            OutlinedTextField(form.requiredText,{value->session.editQa("required"){it.copy(requiredText=value,requiredEdited=true)}},label={Text("Required keywords (one per line)")},enabled=!status.working,minLines=2,modifier=Modifier.fillMaxWidth())
            OutlinedTextField(form.supportingText,{value->session.editQa("supporting"){it.copy(supportingText=value,supportingEdited=true)}},label={Text("Supporting keywords (one per line)")},enabled=!status.working,minLines=2,modifier=Modifier.fillMaxWidth())
            OutlinedTextField(form.thresholdText,{value->session.editQa("threshold"){it.copy(thresholdText=value,thresholdEdited=true)}},label={Text("Coverage threshold (0–100)")},enabled=!status.working,singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth())
        }
        status.error?.let {Text(it,color=MaterialTheme.colorScheme.error,modifier=Modifier.semantics {liveRegion=LiveRegionMode.Polite})}
        Button({focus.clearFocus();session.save()},enabled=!status.working && !busy,modifier=Modifier.fillMaxWidth()){Text(if(status.working)"Saving…" else "Save")}
        TextButton({copying=true},enabled=!status.working && !busy){Text("Save a copy")}
        TextButton({leaving=true},enabled=!status.working && !busy){Text("Cancel")}
    }
    if(leaving)DraftLeaveDialog(status,busy,session){leaving=false}
    if(copying)QaDraftCopyDialog(state,status.record.parent.id,status.working,{copying=false}){destination->copying=false;session.saveCopy(ContentRef(ContentKind.QA_BANK,destination))}
    if(preview){
        if(question.prompt.length<=20000 && question.answer.length<=40000)RichPreviewDialog("Recall preview",listOf("Question" to question.prompt,"Model answer" to question.answer)){preview=false}
        else AlertDialog(onDismissRequest={preview=false},title={Text("Preview unavailable")},text={Text("Reduce the prompt to 20,000 characters and the answer to 40,000 characters. Your draft text is kept.")},confirmButton={TextButton({preview=false}){Text("Continue editing")}})
    }
}
@Composable private fun QaDraftCopyDialog(state:AppState,source:String,busy:Boolean,dismiss:()->Unit,save:(String)->Unit){
    var selected by rememberSaveable {mutableStateOf(source.takeIf {id->state.library.study.qaBanks.any {it.id==id}})}
    var search by remember {mutableStateOf("")}
    val banks=state.library.study.qaBanks.filter {it.title.contains(search,true)}
    AlertDialog(onDismissRequest=dismiss,title={Text("Save prompt as a copy")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text("The saved source stays unchanged. The new prompt starts its own study progress in the bank you choose.")
        OutlinedTextField(search,{search=it},label={Text("Find Q&A bank for copy")},singleLine=true,modifier=Modifier.fillMaxWidth())
        banks.take(50).forEach {bank->val subject=state.library.subjects.find {it.id==bank.subjectId}?.name.orEmpty();FilterChip(selected==bank.id,{selected=bank.id},label={Text("${bank.title} · $subject")},modifier=Modifier.fillMaxWidth())}
        if(banks.size>50)Text("Showing 50 banks. Search to narrow the list.")
        if(state.library.study.qaBanks.isEmpty())Text("Create a Q&A bank from your library, then resume this draft.")
    }},confirmButton={TextButton({selected?.let(save)},enabled=!busy && state.library.study.qaBanks.any {it.id==selected}){Text("Save prompt copy")}},dismissButton={TextButton(dismiss){Text("Cancel")}})
}
