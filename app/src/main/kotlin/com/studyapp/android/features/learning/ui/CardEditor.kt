package com.studyapp.android.features.learning.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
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

private fun NativeCardMode.label()=when(this){NativeCardMode.BASIC->"Basic";NativeCardMode.REVERSED->"Forward and reverse";NativeCardMode.CLOZE->"Cloze deletions";NativeCardMode.TEMPLATE->"Custom template";NativeCardMode.IMAGE_OCCLUSION->"Image occlusion"}
@Composable fun CardEditor(deckId:String,cardId:String,create:Boolean,state:AppState,vm:AppViewModel,draftId:String?=null,openCopy:((String)->Unit)?=null,back:()->Unit){
    var journalId by rememberSaveable(cardId,draftId){mutableStateOf(draftId)}
    var session by remember(cardId,draftId){mutableStateOf<AuthoringDraftSession?>(null)}
    var error by remember {mutableStateOf<String?>(null)};var retry by remember {mutableIntStateOf(0)}
    LaunchedEffect(deckId,cardId,draftId,retry){try{
        when(val opened=vm.editors.openCard(deckId,cardId,create,journalId)){
            is DraftOpen.Ready->{journalId=opened.session.state.value.record.id;session=opened.session}
            is DraftOpen.Finished->{if(opened.target!=null && opened.target!=cardId && opened.parent!=null && openCopy!=null)openCopy(opened.parent.id) else back()}
        }
    }catch(cancelled:CancellationException){throw cancelled}catch(failure:Exception){error=failure.message ?: "Could not open this draft. Existing work has been kept."}}
    val active=session
    if(active==null){Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        PageTitle("Opening draft");if(error==null)LinearProgressIndicator(Modifier.fillMaxWidth()) else {Text(error!!);Button({error=null;retry++}){Text("Retry draft")}};TextButton(back){Text("Back")}
    };return}
    CardEditorContent(active,cardId,state,vm,openCopy,back)
}
@Composable private fun CardEditorContent(session:AuthoringDraftSession,cardId:String,state:AppState,vm:AppViewModel,openCopy:((String)->Unit)?,back:()->Unit){
    val status by session.state.collectAsStateWithLifecycle();val busy by vm.busy.collectAsStateWithLifecycle()
    val form=remember(status.record.text.digest){CardEditorDrafts.form(status.record.text.current)};val source=form.source
    val deck=state.library.study.decks.find {it.id==form.deckId}
    var modeMenu by remember {mutableStateOf(false)};var previewOpen by rememberSaveable(status.record.id){mutableStateOf(false)}
    var preview by remember {mutableStateOf<List<Pair<String,String>>?>(null)};var previewError by remember {mutableStateOf<String?>(null)}
    var leaving by rememberSaveable(status.record.id){mutableStateOf(false)};var copying by rememberSaveable(status.record.id){mutableStateOf(false)}
    var showAudio by rememberSaveable(status.record.id){mutableStateOf(source.frontAudio!=null || source.backAudio!=null || form.audioBounds.isNotEmpty())}
    val focus=LocalFocusManager.current
    fun update(group:String,change:(NativeCardSource)->NativeCardSource){session.editCard(group){current->
        val next=change(current.source)
        current.copy(source=next,audioBounds=current.audioBounds.filter {(side,raw)->(if(side=="front")next.frontAudio else next.backAudio)?.assetId==raw.assetId},regionBounds=current.regionBounds.filter {(id,raw)->next.occlusion?.let {it.imageId==raw.imageId && it.regions.any {r->r.ordinal==id}}==true})
    }}
    LaunchedEffect(status.completed){if(status.completed){status.error?.let {vm.message.value=it};if(status.savedTarget!=null && status.savedTarget!=cardId && status.savedParent!=null && openCopy!=null)openCopy(status.savedParent!!.id) else back()}}
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE){session.flush()}
    BackHandler {if(!status.working && !busy)leaving=true}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        PageTitle(if(status.record.sourceVersion==null)"New card" else "Edit card")
        DraftControls(status,session)
        Box {OutlinedButton({modeMenu=true},enabled=!status.working){Text("Card type: ${source.mode.label()}")};DropdownMenu(modeMenu,{modeMenu=false}){NativeCardMode.entries.forEach {mode->DropdownMenuItem(text={Text(mode.label())},onClick={modeMenu=false;session.editCard("mode"){current->
            val value=current.source
            current.copy(source=value.copy(mode=mode,variant=1,template=if(mode==NativeCardMode.TEMPLATE)value.template else CardTemplate(),occlusion=if(mode==NativeCardMode.IMAGE_OCCLUSION)value.occlusion else null,front=if(mode==NativeCardMode.IMAGE_OCCLUSION && value.front.isBlank())"Recall the covered part of the diagram" else value.front),typedEnabled=if(mode==NativeCardMode.REVERSED)false else current.typedEnabled,regionBounds=if(mode==NativeCardMode.IMAGE_OCCLUSION)current.regionBounds else emptyMap())
        }})}}}
        if(source.mode==NativeCardMode.CLOZE)Text("Write deletions as {{c1::answer}} or {{c1::answer::hint}}. Repeat an ordinal to hide several parts together; use c2, c3… for separate cards.")
        if(source.mode==NativeCardMode.REVERSED)Text("Saves two cards with separate review schedules. Editing either variant updates the pair.")
        if(source.mode==NativeCardMode.IMAGE_OCCLUSION && !status.working)OcclusionFields(source.occlusion,status.record.id,vm,rawBounds=form.regionBounds,updateBounds={ordinal,change->session.editCard("region:$ordinal"){current->
            val plan=requireNotNull(current.source.occlusion);val region=plan.regions.single {it.ordinal==ordinal};val raw=current.regionBounds[ordinal]?.takeIf {it.imageId==plan.imageId} ?: CardEditorDrafts.regionBounds(plan,region)
            current.copy(regionBounds=current.regionBounds+(ordinal to change(raw)))
        }},discardBounds={ordinal->session.editCard("region:$ordinal"){it.copy(regionBounds=it.regionBounds-ordinal)}}){plan->update("diagram"){it.copy(occlusion=plan)}}
        OutlinedTextField(source.front,{value->update("front"){it.copy(front=value)}},label={Text(if(source.mode==NativeCardMode.CLOZE)"Cloze text" else "Front")},enabled=!status.working,minLines=3,maxLines=8,isError=source.front.length>20000,modifier=Modifier.fillMaxWidth())
        OutlinedTextField(source.back,{value->update("back"){it.copy(back=value)}},label={Text(if(source.mode in listOf(NativeCardMode.CLOZE,NativeCardMode.IMAGE_OCCLUSION))"Extra explanation (optional)" else "Back")},enabled=!status.working,minLines=3,maxLines=8,isError=source.back.length>40000,modifier=Modifier.fillMaxWidth())
        OutlinedTextField(source.hint,{value->update("hint"){it.copy(hint=value)}},label={Text("Hint (optional)")},enabled=!status.working,maxLines=6,isError=source.hint.length>10000,modifier=Modifier.fillMaxWidth())
        if(source.mode==NativeCardMode.TEMPLATE){
            Text("Use {{front}}, {{back}} and {{hint}} in Markdown. Fields expand once; scripts and filters are not supported.")
            OutlinedTextField(source.template.front,{value->update("front-template"){it.copy(template=it.template.copy(front=value))}},label={Text("Front template")},enabled=!status.working,maxLines=6,modifier=Modifier.fillMaxWidth())
            OutlinedTextField(source.template.back,{value->update("back-template"){it.copy(template=it.template.copy(back=value))}},label={Text("Back template")},enabled=!status.working,maxLines=6,modifier=Modifier.fillMaxWidth())
        }
        if(source.mode!=NativeCardMode.REVERSED && !status.working){
            SwitchRow("Typed recall",form.typedEnabled,"Compare typed text with accepted answers; you still choose your recall rating."){value->session.editCard("typed"){it.copy(typedEnabled=value)}}
            if(form.typedEnabled){
                if(source.mode in listOf(NativeCardMode.CLOZE,NativeCardMode.IMAGE_OCCLUSION))Text("These accepted answers apply to every generated variant. For different typed-answer lists, use separate Basic cards.",style=MaterialTheme.typography.bodySmall)
                OutlinedTextField(form.alternativesText,{value->session.editCard("typed-answers"){it.copy(alternativesText=value,alternativesEdited=true)}},label={Text("Accepted typed answers (one per line)")},minLines=2,maxLines=6,modifier=Modifier.fillMaxWidth())
                SwitchRow("Case-sensitive typed answers",form.caseSensitive){value->session.editCard("typed-case"){it.copy(caseSensitive=value)}}
            }
        }
        TextButton({showAudio=!showAudio}){Text(if(showAudio)"Hide audio excerpts" else "Add audio excerpts")}
        if(showAudio && !status.working){
            Text("Import or record audio in Audio notes first. Excerpts play only when you press Play. Sharing a card bundle includes the entire original recording; playback bounds do not trim or redact the file.")
            listOf("front" to "Front audio","back" to "Back audio").forEach {(side,label)->key(side){
                CardAudioField(label,if(side=="front")source.frontAudio else source.backAudio,state.library.workspace,deck?.subjectId.orEmpty(),rawBounds=form.audioBounds[side],updateBounds={change->session.editCard("audio:$side"){current->
                    val cue=requireNotNull(if(side=="front")current.source.frontAudio else current.source.backAudio){"Choose an audio excerpt first"};val raw=current.audioBounds[side]?.takeIf {it.assetId==cue.assetId} ?: CardEditorDrafts.audioBounds(cue)
                    current.copy(audioBounds=current.audioBounds+(side to change(raw)))
                }},discardBounds={session.editCard("audio:$side"){it.copy(audioBounds=it.audioBounds-side)}}){cue->update("audio:$side"){if(side=="front")it.copy(frontAudio=cue) else it.copy(backAudio=cue)}}
            }}
        }
        PreviewContentButton {focus.clearFocus();previewOpen=true}
        if(!status.working)AttachImageButton(listOf(ImageField("front","Front"),ImageField("back","Back"),ImageField("hint","Hint")),{uri->check(!session.closed && !session.state.value.working){"This editor is closing"};vm.importImage(uri,status.record.id)}){field,asset,description->update("image"){current->when(field){"front"->current.copy(front=ImageMarkup.append(current.front,asset.id,description,20000));"back"->current.copy(back=ImageMarkup.append(current.back,asset.id,description,40000));"hint"->current.copy(hint=ImageMarkup.append(current.hint,asset.id,description,10000));else->error("Card field unavailable")}}}
        if(form.preserveLegacy && source.mode!=NativeCardMode.BASIC)Text("Converting an imported card creates native authoring metadata. Anki export uses rendered Basic notes; completed reviews stay unchanged.")
        status.error?.let {Text(it,color=MaterialTheme.colorScheme.error)}
        Button({focus.clearFocus();session.save()},enabled=!status.working && !busy,modifier=Modifier.fillMaxWidth()){Text(if(status.working)"Saving…" else "Save")}
        TextButton({copying=true},enabled=!status.working && !busy){Text("Save a copy")}
        TextButton({leaving=true},enabled=!status.working && !busy){Text("Cancel")}
    }
    if(leaving)DraftLeaveDialog(status,busy,session){leaving=false}
    if(copying)CardDraftCopyDialog(state,status.record.parent.id,status.working,{copying=false}){id->copying=false;session.saveCopy(ContentRef(ContentKind.DECK,id))}
    LaunchedEffect(previewOpen,status.record.text.digest){
        preview=null;previewError=null
        if(previewOpen)try {
            val cards=vm.prepareCardPreview(CardEditorDrafts.decode(status.record),status.record.id)
            preview=cards.take(5).flatMapIndexed {index,card->if(cards.size==1)listOf("Front" to card.front,"Back" to card.back,"Hint" to card.hint) else listOf("Card ${index+1} front" to card.front,"Card ${index+1} back" to card.back)}+if(cards.size>5)listOf("More cards" to "${cards.size} variants will be saved. Preview shows the first five.") else emptyList()
        }catch(cancelled:CancellationException){throw cancelled}catch(failure:Exception){previewError=failure.message ?: "Could not prepare the preview"}
    }
    if(previewOpen){val faces=preview;if(faces!=null)RichPreviewDialog("Card preview",faces){previewOpen=false} else AlertDialog(onDismissRequest={previewOpen=false},title={Text("Card preview")},text={if(previewError!=null)Text(previewError!!) else CircularProgressIndicator()},confirmButton={TextButton({previewOpen=false}){Text("Done")}})}
}
@Composable private fun CardDraftCopyDialog(state:AppState,source:String,busy:Boolean,dismiss:()->Unit,save:(String)->Unit){
    var selected by rememberSaveable {mutableStateOf(source.takeIf {id->state.library.study.decks.any {it.id==id}})};var search by rememberSaveable {mutableStateOf("")}
    val decks=state.library.study.decks.filter {it.title.contains(search,true)}
    AlertDialog(onDismissRequest=dismiss,title={Text("Save card group as a copy")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text("Copies have fresh identities and study progress. Original Anki fields/templates are not duplicated; rendered native content is kept.")
        OutlinedTextField(search,{if(it.length<=128)search=it},label={Text("Find deck for copy")},singleLine=true,modifier=Modifier.fillMaxWidth())
        decks.take(50).forEach {deck->val subject=state.library.subjects.find {it.id==deck.subjectId}?.name.orEmpty();FilterChip(selected==deck.id,{selected=deck.id},label={Text("${deck.title} · $subject")},modifier=Modifier.fillMaxWidth())}
        if(decks.size>50)Text("Showing 50 decks. Search to narrow the list.");if(state.library.study.decks.isEmpty())Text("Create a deck from your library, then resume this draft.")
    }},confirmButton={TextButton({selected?.let(save)},enabled=!busy && state.library.study.decks.any {it.id==selected}){Text("Save card group copy")}},dismissButton={TextButton(dismiss){Text("Cancel")}})
}
