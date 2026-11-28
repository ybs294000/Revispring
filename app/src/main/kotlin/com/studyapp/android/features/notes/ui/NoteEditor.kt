package com.studyapp.android.features.notes.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studyapp.android.core.ui.*
import com.studyapp.android.data.*
import com.studyapp.android.features.app.*
import com.studyapp.engine.*
import kotlinx.coroutines.CancellationException

@Composable fun NoteEditor(subjectId:String,noteId:String,create:Boolean,sheet:Boolean,chapterId:String?,state:AppState,vm:AppViewModel,draftId:String?=null,openCopy:((String)->Unit)?=null,back:()->Unit){
    var journalId by rememberSaveable(noteId,draftId){mutableStateOf(draftId)}
    var session by remember(noteId,draftId){mutableStateOf<NoteDraftSession?>(null)}
    var loadError by remember {mutableStateOf<String?>(null)};var retry by remember {mutableIntStateOf(0)}
    LaunchedEffect(noteId,draftId,retry){try {
        when(val opened=vm.noteEditors.open(subjectId,noteId,create,sheet,chapterId,journalId,vm.noteDrafts[noteId])){
            is NoteDraftOpen.Ready->{journalId=opened.session.state.value.record.id;session=opened.session;vm.noteDrafts.remove(noteId)}
            is NoteDraftOpen.Finished->{if(opened.target!=null && opened.target!=noteId && openCopy!=null)openCopy(opened.target) else back()}
        }
    }catch(cancelled:CancellationException){throw cancelled}catch(error:Exception){loadError=error.message ?: "Could not open this draft. Existing work has been kept."}}
    val active=session
    if(active==null){Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){PageTitle("Opening draft");if(loadError==null)LinearProgressIndicator(Modifier.fillMaxWidth()) else {Text(loadError!!);Button({loadError=null;retry++}){Text("Retry draft")}};TextButton(back){Text("Back")}};return}
    NoteEditorContent(active,noteId,state,vm,openCopy,back)
}

@Composable private fun NoteEditorContent(session:NoteDraftSession,noteId:String,state:AppState,vm:AppViewModel,openCopy:((String)->Unit)?,back:()->Unit){
    val status by session.state.collectAsStateWithLifecycle();val busy by vm.busy.collectAsStateWithLifecycle()
    val form=remember(status.record.text.digest){NoteDrafts.form(status.record.text.current)};val note=form.note
    var preview by rememberSaveable(status.record.id){mutableStateOf(false)};var metadata by rememberSaveable(status.record.id){mutableStateOf(false)}
    var leaving by rememberSaveable(status.record.id){mutableStateOf(false)};var copying by rememberSaveable(status.record.id){mutableStateOf(false)}
    val focus=LocalFocusManager.current
    LaunchedEffect(status.completed){if(status.completed){status.error?.let {vm.message.value=it};val target=status.savedTarget;if(target!=null && target!=noteId && openCopy!=null)openCopy(target) else back()}}
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE){session.flush()}
    BackHandler {if(!status.working && !busy)leaving=true}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        PageTitle(if(note.sheet)"Revision sheet" else "Note")
        Text(if(status.diskError!=null)"Draft not yet saved on this device" else if(status.persistedRevision==status.record.text.revision)"Draft saved on this device" else "Saving draft…",style=MaterialTheme.typography.bodySmall)
        status.diskError?.let {Text(it,color=MaterialTheme.colorScheme.error,modifier=Modifier.semantics {liveRegion=LiveRegionMode.Polite});TextButton(session::flush,enabled=!status.working){Text("Retry draft save")}}
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            OutlinedButton(session::undo,enabled=!status.working && status.record.text.undo.isNotEmpty()){Text("Undo")}
            OutlinedButton(session::redo,enabled=!status.working && status.record.text.redo.isNotEmpty()){Text("Redo")}
        }
        if(status.record.text.dropped>0)Text("Older undo steps have reached the history limit. Current text is kept.",style=MaterialTheme.typography.bodySmall)
        OutlinedTextField(note.title,{text->session.edit("title"){it.copy(title=text)}},label={Text("Title")},enabled=!status.working,modifier=Modifier.fillMaxWidth(),isError=note.title.length>300,supportingText=if(note.title.length>300){{Text("Use at most 300 characters before saving")}}else null)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){FilterChip(!preview,{preview=false},label={Text("Write")});FilterChip(preview,{focus.clearFocus();preview=true},label={Text("Preview")})}
        if(preview){if(note.markdown.length<=80000)MarkdownContent(note.markdown) else Text("Preview is available after reducing the note to 80,000 characters. Your draft text is kept.")} else OutlinedTextField(note.markdown,{text->session.edit("body"){it.copy(markdown=text)}},label={Text("Markdown content")},enabled=!status.working,minLines=10,maxLines=20,modifier=Modifier.fillMaxWidth(),isError=note.markdown.length>80000,supportingText=if(note.markdown.length>80000){{Text("Use at most 80,000 characters before saving. Your accepted draft text is kept.")}}else null)
        if(!status.working)AttachImageButton(listOf(ImageField("body","Note")),{uri->check(!session.closed && !session.state.value.working){"This editor is closing"};vm.importImage(uri,status.record.id)}){_,asset,description->session.edit("image"){current->current.copy(markdown=ImageMarkup.append(current.markdown,asset.id,description,80000))}}
        Text("Markdown, offline maths and local images. Executable HTML and remote resources are disabled.",style=MaterialTheme.typography.bodySmall)
        TextButton({metadata=!metadata}){Text("Chapter & tags")}
        if(metadata){ChapterPicker(state.library.chapters.filter {it.subjectId==note.subjectId},note.chapterId){chapter->session.edit("chapter"){it.copy(chapterId=chapter)}}
            OutlinedTextField(form.tagsText,session::editTags,label={Text("Tags (comma separated)")},enabled=!status.working,modifier=Modifier.fillMaxWidth())
            SwitchRow("Revision sheet",note.sheet,"Sheets appear separately in the subject workspace."){value->session.edit("sheet"){it.copy(sheet=value)}}
        }
        if(note.sourceIds.isNotEmpty())Text("Snapshot from ${note.sourceIds.size} local source item(s). Changes to sources do not rewrite this sheet.",style=MaterialTheme.typography.bodySmall)
        status.error?.let {Text(it,color=MaterialTheme.colorScheme.error,modifier=Modifier.semantics {liveRegion=LiveRegionMode.Polite})}
        Button({focus.clearFocus();session.save()},enabled=!status.working && !busy,modifier=Modifier.fillMaxWidth()){Text(if(status.working)"Saving…" else "Save")}
        TextButton({copying=true},enabled=!status.working && !busy){Text("Save a copy")}
        TextButton({leaving=true},enabled=!status.working && !busy){Text("Cancel")}
    }
    if(leaving)AlertDialog(onDismissRequest={if(!status.working)leaving=false},title={Text("Leave editor?")},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text("Keep this private draft to resume later, or discard it. Saved library content stays unchanged.")
        OutlinedButton({leaving=false;session.keep()},enabled=!status.working && !busy,modifier=Modifier.fillMaxWidth()){Text("Keep draft")}
        TextButton({leaving=false;session.discard()},enabled=!status.working && !busy,modifier=Modifier.fillMaxWidth()){Text("Discard changes")}
    }},confirmButton={TextButton({leaving=false}){Text("Continue editing")}})
    if(copying)NoteDraftCopyDialog(note,state,status.working,{copying=false}){title,subject->copying=false;session.save(title,subject)}
}

@Composable private fun NoteDraftCopyDialog(note:Note,state:AppState,busy:Boolean,dismiss:()->Unit,save:(String,String)->Unit){
    var title by remember {mutableStateOf(draftLabel(note.title,295)+" copy")}
    var subject by rememberSaveable {mutableStateOf(note.subjectId.takeIf {id->state.library.subjects.any {it.id==id}})}
    var search by remember {mutableStateOf("")}
    val matches=state.library.subjects.filter {it.name.contains(search,true)}
    AlertDialog(onDismissRequest=dismiss,title={Text("Save draft as a copy")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text("The saved source stays unchanged. The copy starts its own study progress; embedded links keep their current targets.")
        OutlinedTextField(title,{title=it},label={Text("Copy title")},singleLine=true,modifier=Modifier.fillMaxWidth())
        OutlinedTextField(search,{search=it},label={Text("Find subject for copy")},singleLine=true,modifier=Modifier.fillMaxWidth())
        matches.take(50).forEach {item->FilterChip(subject==item.id,{subject=item.id},label={Text(item.name)},modifier=Modifier.fillMaxWidth())}
        if(matches.size>50)Text("Showing 50 subjects. Search to narrow the list.")
        if(state.library.subjects.isEmpty())Text("Create a subject from your library, then resume this draft.")
    }},confirmButton={TextButton({subject?.let {save(title,it)}},enabled=!busy && title.isNotBlank() && title.length<=300 && state.library.subjects.any {it.id==subject}){Text("Save draft copy")}},dismissButton={TextButton(dismiss){Text("Cancel")}})
}
