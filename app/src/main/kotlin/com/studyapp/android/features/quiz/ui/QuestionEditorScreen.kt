package com.studyapp.android.features.quiz.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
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

@Composable fun QuestionEditorScreen(quizId:String,questionId:String,state:AppState,vm:AppViewModel,draftId:String?=null,openCopy:((String)->Unit)?=null,back:()->Unit){
    val target=rememberSaveable(quizId,questionId,draftId){if(questionId=="new")newId() else questionId}
    var journalId by rememberSaveable(target,draftId){mutableStateOf(draftId)}
    var session by remember(target,draftId){mutableStateOf<AuthoringDraftSession?>(null)}
    var error by remember {mutableStateOf<String?>(null)};var retry by remember {mutableIntStateOf(0)}
    LaunchedEffect(quizId,target,draftId,retry){try{
        when(val opened=vm.editors.openQuestion(quizId,target,questionId=="new",journalId)){
            is DraftOpen.Ready->{journalId=opened.session.state.value.record.id;session=opened.session}
            is DraftOpen.Finished->{if(opened.target!=null && opened.target!=target && opened.parent!=null && openCopy!=null)openCopy(opened.parent.id) else back()}
        }
    }catch(cancelled:CancellationException){throw cancelled}catch(failure:Exception){error=failure.message ?: "Could not open this draft. Existing work has been kept."}}
    val active=session
    if(active==null){Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        PageTitle("Opening draft");if(error==null)LinearProgressIndicator(Modifier.fillMaxWidth()) else {Text(error!!);Button({error=null;retry++}){Text("Retry draft")}};TextButton(back){Text("Back")}
    };return}
    QuestionEditorContent(active,target,state,vm,openCopy,back)
}
@Composable private fun QuestionEditorContent(session:AuthoringDraftSession,target:String,state:AppState,vm:AppViewModel,openCopy:((String)->Unit)?,back:()->Unit){
    val status by session.state.collectAsStateWithLifecycle();val busy by vm.busy.collectAsStateWithLifecycle()
    val form=remember(status.record.text.digest){QuestionEditorDrafts.form(status.record.text.current)};val question=form.question
    val quiz=state.library.quizzes.find {it.id==form.quizId}
    var preview by rememberSaveable(status.record.id){mutableStateOf(false)};var typeMenu by remember {mutableStateOf(false)}
    var pendingType by rememberSaveable(status.record.id){mutableStateOf<String?>(null)}
    var leaving by rememberSaveable(status.record.id){mutableStateOf(false)};var copying by rememberSaveable(status.record.id){mutableStateOf(false)}
    val focus=LocalFocusManager.current;val keyboard=LocalSoftwareKeyboardController.current
    fun update(next:Question){session.editQuestion("answer"){current->current.copy(question=next,blankTexts=current.blankTexts.filterKeys {id->next.blanks.any {it.id==id}})}}
    fun type(value:QuestionType){session.editQuestion("type"){QuestionEditorDrafts.changeType(it,value)}}
    LaunchedEffect(status.completed){if(status.completed){status.error?.let {vm.message.value=it};if(status.savedTarget!=null && status.savedTarget!=target && status.savedParent!=null && openCopy!=null)openCopy(status.savedParent!!.id) else back()}}
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE){session.flush()}
    BackHandler {if(!status.working && !busy)leaving=true}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        PageTitle(if(status.record.sourceVersion==null)"New question" else "Edit question","Keep the question clear. Give every option room to read.")
        DraftControls(status,session)
        Box {OutlinedButton({typeMenu=true},enabled=!status.working){Text("Question type: ${question.type.label}")};DropdownMenu(typeMenu,{typeMenu=false}){QuestionType.entries.forEach {value->DropdownMenuItem(text={Text(value.label)},onClick={typeMenu=false;if(value!=question.type && (QuestionDrafts.hasAnswerSetup(question) || form.rubricEdited || form.wordTargetsEdited || form.blankTexts.isNotEmpty()))pendingType=value.name else type(value)})}}}
        OutlinedTextField(question.prompt,{value->session.editQuestion("prompt"){it.copy(question=it.question.copy(prompt=value))}},label={Text("Question")},enabled=!status.working,minLines=3,maxLines=10,isError=question.prompt.length>100000,supportingText=if(question.prompt.length>100000){{Text("Use at most 100,000 characters before saving. Your draft text is kept.")}}else null,modifier=Modifier.fillMaxWidth())
        if(!status.working){
            QuestionContextFields(question,quiz?.questions?.mapNotNull {it.context}.orEmpty(),::update)
            if(question.type.isChoice){
                Text("Options · select the correct answer(s)",style=MaterialTheme.typography.titleMedium)
                question.options.forEachIndexed {index,option->
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        Checkbox(option.id in question.correctIds,onCheckedChange={checked->update(question.copy(correctIds=if(question.type==QuestionType.MULTIPLE){if(checked)question.correctIds+option.id else question.correctIds-option.id}else if(checked)setOf(option.id) else emptySet()))},modifier=Modifier.semantics {contentDescription="Mark option ${index+1} correct"})
                        OutlinedTextField(option.text,{value->session.editQuestion("option:${option.id}"){current->current.copy(question=current.question.copy(options=current.question.options.map {if(it.id==option.id)it.copy(text=value) else it}))}},label={Text("Option ${index+1}")},readOnly=question.type==QuestionType.TRUE_FALSE,maxLines=8,isError=option.text.length>20000,modifier=Modifier.weight(1f))
                    }
                    if(question.type!=QuestionType.TRUE_FALSE && question.options.size>2)TextButton({update(question.copy(options=question.options.filterNot {it.id==option.id},correctIds=question.correctIds-option.id))}){Text("Remove option ${index+1}")}
                }
                if(question.type!=QuestionType.TRUE_FALSE && question.options.size<12)OutlinedButton({update(question.copy(options=question.options+Option(text="")))}){Text("Add option")}
            }else AdvancedQuestionFields(form,::update,session::editQuestion)
        }
        OutlinedTextField(question.explanation,{value->session.editQuestion("explanation"){it.copy(question=it.question.copy(explanation=value))}},label={Text("Explanation (optional)")},enabled=!status.working,minLines=2,maxLines=8,isError=question.explanation.length>100000,modifier=Modifier.fillMaxWidth())
        OutlinedTextField(question.hint,{value->session.editQuestion("hint"){it.copy(question=it.question.copy(hint=value))}},label={Text("Hint (optional)")},enabled=!status.working,maxLines=6,isError=question.hint.length>100000,modifier=Modifier.fillMaxWidth())
        PreviewContentButton {focus.clearFocus();preview=true}
        if(!status.working){
            val imageFields=listOf(ImageField("prompt","Question"),ImageField("explanation","Explanation"),ImageField("hint","Hint"))+listOfNotNull(question.context?.let {ImageField("context","Passage / case")},question.descriptive?.let {ImageField("model","Model answer")})+(if(question.type==QuestionType.TRUE_FALSE)emptyList() else question.options.mapIndexed {index,option->ImageField("option:${option.id}","Option ${index+1}")})+question.matching?.let {spec->spec.left.mapIndexed {index,option->ImageField("match-left:${option.id}","Matching prompt ${index+1}")}+spec.right.mapIndexed {index,option->ImageField("match-right:${option.id}","Matching answer ${index+1}")}}.orEmpty()
            AttachImageButton(imageFields,{uri->check(!session.closed && !session.state.value.working){"This editor is closing"};vm.importImage(uri,status.record.id)}){field,asset,description->session.editQuestion("image"){it.copy(question=QuestionImages.append(it.question,field,asset.id,description))}}
        }
        SwitchRow("Override marking",form.overrideEnabled,"Quiz defaults apply when this is off. Incomplete edits stay in your private draft."){value->session.editQuestion("override"){it.copy(overrideEnabled=value)}}
        if(form.overrideEnabled){
            NumberField("Correct points",form.correctText,{value->session.editQuestion("correct"){it.copy(correctText=value)}})
            NumberField("Wrong points",form.wrongText,{value->session.editQuestion("wrong"){it.copy(wrongText=value)}})
            NumberField("Hint penalty",form.hintPenaltyText,{value->session.editQuestion("penalty"){it.copy(hintPenaltyText=value)}})
        }
        status.error?.let {Text(it,color=MaterialTheme.colorScheme.error)}
        Button({focus.clearFocus();keyboard?.hide();session.save()},enabled=!status.working && !busy,modifier=Modifier.fillMaxWidth()){Text(if(status.working)"Saving…" else "Save question")}
        TextButton({copying=true},enabled=!status.working && !busy){Text("Save a copy")}
        TextButton({leaving=true},enabled=!status.working && !busy){Text("Cancel")}
    }
    if(leaving)DraftLeaveDialog(status,busy,session){leaving=false}
    pendingType?.let {value->ConfirmDialog("Change question type?","The question text, passage, hint and explanation stay. The current answer setup will be replaced. Undo can recover the previous draft.",{pendingType=null}){type(QuestionType.valueOf(value));pendingType=null}}
    if(copying)QuestionDraftCopyDialog(state,status.record.parent.id,status.working,{copying=false}){id->copying=false;session.saveCopy(ContentRef(ContentKind.QUIZ,id))}
    if(preview){
        val texts=QuestionEditorDrafts.fields(form)
        if(texts.all {it.length<=100000})RichPreviewDialog("Question preview",listOf("Question" to question.prompt,"Answer key" to QuestionText.correct(question))+listOfNotNull(question.context?.let {it.title to it.text})+question.options.mapIndexed {index,option->"Option ${index+1}" to option.text}+listOf("Hint" to question.hint,"Explanation" to question.explanation)){preview=false}
        else AlertDialog(onDismissRequest={preview=false},title={Text("Preview unavailable")},text={Text("Reduce oversized fields before previewing. All private draft text is kept.")},confirmButton={TextButton({preview=false}){Text("Continue editing")}})
    }
}
@Composable private fun QuestionDraftCopyDialog(state:AppState,source:String,busy:Boolean,dismiss:()->Unit,save:(String)->Unit){
    var selected by rememberSaveable {mutableStateOf(source.takeIf {id->state.library.quizzes.any {it.id==id}})}
    var search by rememberSaveable {mutableStateOf("")}
    val quizzes=state.library.quizzes.filter {it.title.contains(search,true)}
    AlertDialog(onDismissRequest=dismiss,title={Text("Save question as a copy")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text("The saved source stays unchanged. The new question starts its own study progress in the quiz you choose. Destination quiz defaults apply unless the question overrides marking.")
        OutlinedTextField(search,{if(it.length<=128)search=it},label={Text("Find quiz for copy")},singleLine=true,modifier=Modifier.fillMaxWidth())
        quizzes.take(50).forEach {quiz->val subject=state.library.subjects.find {it.id==quiz.subjectId}?.name.orEmpty();FilterChip(selected==quiz.id,{selected=quiz.id},label={Text("${quiz.title} · $subject")},modifier=Modifier.fillMaxWidth())}
        if(quizzes.size>50)Text("Showing 50 quizzes. Search to narrow the list.")
        if(state.library.quizzes.isEmpty())Text("Create a quiz from your library, then resume this draft.")
    }},confirmButton={TextButton({selected?.let(save)},enabled=!busy && state.library.quizzes.any {it.id==selected}){Text("Save question copy")}},dismissButton={TextButton(dismiss){Text("Cancel")}})
}
