package com.studyapp.android.features.audio.ui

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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studyapp.android.core.ui.*
import com.studyapp.android.features.app.*
import com.studyapp.android.features.audio.AudioTransport
import com.studyapp.engine.*
import kotlinx.serialization.encodeToString

internal fun audioTime(ms: Long): String {val seconds=ms.coerceAtLeast(0)/1000;return "%d:%02d".format(java.util.Locale.ROOT,seconds/60,seconds%60)}
@Composable fun AudioScreen(subjectId: String?,state: AppState,vm: AppViewModel) {
    var selectedSubject by rememberSaveable(subjectId) {mutableStateOf(subjectId ?: state.library.subjects.firstOrNull { !it.archived }?.id)}
    var unit by rememberSaveable(selectedSubject) {mutableStateOf<String?>(null)}
    var editing by rememberSaveable {mutableStateOf<String?>(null)}
    var playlist by rememberSaveable {mutableStateOf<String?>(null)}
    var createPlaylist by rememberSaveable {mutableStateOf(false)}
    val player by vm.audio.state.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {try {vm.audio.connect()}catch(cancelled: kotlinx.coroutines.CancellationException){throw cancelled}catch(_: Exception){vm.message.value="Could not connect to audio playback. Please reopen Audio notes."}}
    val import=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {uri -> if(uri!=null && selectedSubject!=null)vm.importAudio(uri,selectedSubject!!,unit)}
    val recording by vm.recorder.state.collectAsStateWithLifecycle()
    var requestRecording by rememberSaveable {mutableStateOf(false)}
    var discardDraft by rememberSaveable {mutableStateOf<String?>(null)}
    val context=androidx.compose.ui.platform.LocalContext.current
    val mic=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {granted ->
        if(granted && selectedSubject!=null) {vm.audio.pause();vm.recorder.start(selectedSubject!!,unit)}
        else vm.message.value="Microphone access was not granted. Import and playback still work."
    }
    LaunchedEffect(recording.lastCreated,recording.active) {if(!recording.active)vm.recorder.refreshDrafts()}
    if(requestRecording) AlertDialog(onDismissRequest={requestRecording=false},title={Text("Record an audio note?")},text={Text("Allow microphone access to record your voice. Recording has a visible notification with Stop & save. Other study features do not need microphone access.")},confirmButton={TextButton({
        requestRecording=false
        if(context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==android.content.pm.PackageManager.PERMISSION_GRANTED) {vm.audio.pause();selectedSubject?.let {vm.recorder.start(it,unit)}}
        else mic.launch(android.Manifest.permission.RECORD_AUDIO)
    }){Text("Start recording")}},dismissButton={TextButton({requestRecording=false}){Text("Cancel")}})
    discardDraft?.let {id ->ConfirmDialog("Discard recording draft?","Only this unfinished recording will be removed. This cannot be undone.",{discardDraft=null},{vm.task {vm.recorder.discard(id)};discardDraft=null})}
    val work=state.library.workspace
    val tracks=work.audioNotes.filter {it.subjectId==selectedSubject && (unit==null || it.unitId==unit)}
    val lists=work.audioPlaylists.filter {it.subjectId==selectedSubject && (unit==null || it.unitId==unit)}
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        item {PageTitle("Audio notes & playlists","Listen to your own recordings offline. Files are copied into private app storage; include them in a portable bundle backup.")}
        if(subjectId==null) item {
            Text("Subject",style=MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {state.library.subjects.forEach {subject ->FilterChip(selectedSubject==subject.id,{selectedSubject=subject.id},label={Text(subject.name)})}}
        }
        if(selectedSubject!=null) item {
            ChapterPicker(state.library.chapters.filter {it.subjectId==selectedSubject},unit){unit=it}
            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Button({import.launch(arrayOf("audio/*","application/ogg","application/octet-stream"))},enabled=!busy && !recording.active && !recording.busy){Text("Import audio")}
                OutlinedButton({requestRecording=true},enabled=!busy && !recording.active && !recording.busy){Text("Record audio")}
                OutlinedButton({createPlaylist=true;playlist=null},enabled=!busy){Text("New playlist")}
            }
        } else item {Text("Create a subject in Library before importing audio.")}
        if(recording.active || recording.busy || recording.error!=null) item {
            OutlinedCard(Modifier.fillMaxWidth()) {Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                if(recording.active) {Text("Recording · ${audioTime(recording.elapsedMs)}");Button({vm.recorder.stop()}){Text("Stop & save recording")}}
                if(recording.busy) {LinearProgressIndicator(Modifier.fillMaxWidth());Text("Preparing or saving your recording…")}
                recording.error?.let {Text(it,color=MaterialTheme.colorScheme.error)}
            }}
        }
        if(!recording.active && !recording.busy && recording.drafts.isNotEmpty()) item {
            Text("Recover recordings",style=MaterialTheme.typography.titleLarge)
            Text("Finished drafts can be recovered into the selected subject. A recording interrupted before its audio container was finalized may be unrecoverable.")
            recording.drafts.forEach {draft ->
                Text(draft.title);FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({selectedSubject?.let {subject->vm.task {vm.recorder.recover(draft.id,subject,unit)}}},enabled=selectedSubject!=null){Text("Recover recording")}
                    TextButton({discardDraft=draft.id}){Text("Discard draft")}
                }
            }
        }
        if(player.trackId!=null) item { AudioControls(player,vm) }
        item {Text("Playlists",style=MaterialTheme.typography.titleLarge)}
        if(lists.isEmpty()) item {Text("Make a commute or revision playlist from recordings in this subject.")}
        items(lists,key={"playlist:${it.id}"}) {list -> OutlinedCard(Modifier.fillMaxWidth()) {Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text(list.title,style=MaterialTheme.typography.titleMedium);Text("${list.trackIds.size} recordings")
            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Button({vm.playAudio(list.trackIds,playlist=list.id)},enabled=list.trackIds.isNotEmpty() && !busy && !recording.active && !recording.busy){Text("Play playlist")}
                OutlinedButton({playlist=list.id;createPlaylist=false}){Text("Edit playlist")}
                ExportBundleButton(BundleSelection(collectionIds=setOf(list.id)),label="Export playlist bundle",export=vm::exportSelection)
            }
        }}}
        item {Text("Recordings",style=MaterialTheme.typography.titleLarge)}
        if(tracks.isEmpty()) item {Text("Import MP3, M4A, AAC, Ogg, WAV, FLAC or WebM audio. Each file can be up to 128 MiB and 24 hours.")}
        items(tracks,key={"audio:${it.id}"}) {track ->val asset=work.attachments.find {it.id==track.assetId}
            OutlinedCard(Modifier.fillMaxWidth()) {Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text(track.title,style=MaterialTheme.typography.titleMedium)
                Text("${audioTime(asset?.durationMs ?: 0)} · ${track.bookmarks.size} bookmarks · resume ${audioTime(track.resumeMs)}")
                FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    Button({vm.playAudio(listOf(track.id))},enabled=!busy && !recording.active && !recording.busy){Text("Listen")}
                    OutlinedButton({editing=track.id},modifier=Modifier.semantics {contentDescription="Notes and bookmarks for ${track.title}"}){Text("Notes & bookmarks")}
                    ExportBundleButton(BundleSelection(collectionIds=setOf(track.id)),label="Export audio bundle",export=vm::exportSelection)
                }
            }}
        }
    }
    editing?.let {id ->work.audioNotes.find {it.id==id}?.let {AudioNoteEditor(it,state,vm){editing=null}}}
    if(createPlaylist || playlist!=null) {
        val original=work.audioPlaylists.find {it.id==playlist}
        if(original!=null || (createPlaylist && selectedSubject!=null)) PlaylistEditor(original,selectedSubject!!,unit,state,vm){createPlaylist=false;playlist=null}
    }
}
@Composable private fun AudioControls(player: AudioTransport,vm: AppViewModel) {
    if(AudioCards.isCue(player.trackId)) {
        OutlinedCard(Modifier.fillMaxWidth()) {Column(Modifier.padding(16.dp)) {
            Text("Card excerpt: ${player.title}")
            Text("Your audio-note queue is saved separately.")
            if(player.playing)TextButton({vm.audio.pause()}){Text("Pause excerpt")}
            Button({vm.resumeLibraryAudio()}){Text("Resume audio notes")}
        }}
        return
    }
    var seek by remember(player.trackId) {mutableStateOf<Float?>(null)}
    OutlinedCard(Modifier.fillMaxWidth()) {Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text("Now playing",style=MaterialTheme.typography.labelLarge);Text(player.title,style=MaterialTheme.typography.titleMedium)
        Text("${audioTime(seek?.toLong() ?: player.position)} / ${audioTime(player.duration)}")
        if(player.duration>0) StudySlider(seek ?: player.position.toFloat(),{seek=it},valueRange=0f..player.duration.toFloat(),onValueChangeFinished={seek?.let {vm.audio.seek(it.toLong())};seek=null},modifier=Modifier.semantics {contentDescription="Audio playback position"})
        FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedButton({vm.audio.skip(-1)},enabled=player.canPrevious){Text("Previous track")}
            OutlinedButton({vm.audio.seek(player.position-15000)}){Text("Back 15 s")}
            Button({vm.toggleAudio()}){Text(if(player.playing)"Pause audio" else "Play audio")}
            OutlinedButton({vm.audio.seek(player.position+15000)}){Text("Forward 15 s")}
            OutlinedButton({vm.audio.skip(1)},enabled=player.canNext){Text("Next track")}
        }
        Text("Playback speed",style=MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {listOf(.5f,.75f,1f,1.25f,1.5f,2f,3f).forEach {speed ->FilterChip(player.speed==speed,{vm.audio.speed(speed)},label={Text("${speed}×")})}}
        FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {listOf("Repeat off","Repeat one","Repeat all").forEachIndexed {index,label->FilterChip(player.repeat==index,{vm.audio.repeat(index)},label={Text(label)})}}
        player.error?.let {Text(it,color=MaterialTheme.colorScheme.error)}
    }}
}
@Composable private fun AudioNoteEditor(value: AudioNote,state: AppState,vm: AppViewModel,dismiss: ()->Unit) {
    val originalJson=rememberSaveable(value.id){Portability.json.encodeToString(value)}
    val original=remember(originalJson){Portability.json.decodeFromString<AudioNote>(originalJson)}
    var encoded by rememberSaveable(value.id){mutableStateOf(originalJson)}
    val draft=Portability.json.decodeFromString<AudioNote>(encoded)
    fun update(next: AudioNote){encoded=Portability.json.encodeToString(next)}
    var discard by rememberSaveable {mutableStateOf(false)}
    var error by remember {mutableStateOf<String?>(null)}
    val player by vm.audio.state.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val focus=androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard=androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    fun close(){if(draft!=original)discard=true else dismiss()}
    if(discard)ConfirmDialog("Discard audio note changes?","Unsaved text and bookmarks will be lost.",{discard=false},dismiss)
    androidx.compose.ui.window.Dialog(onDismissRequest={close()},properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.fillMaxSize()){Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp)) {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text("Audio note",style=MaterialTheme.typography.titleLarge);TextButton({close()}){Text("Close")}}
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                BoundedTextField(draft.title,{update(draft.copy(title=it))},label={Text("Recording title")},modifier=Modifier.fillMaxWidth(),maxCharacters=300)
                ChapterPicker(state.library.chapters.filter {it.subjectId==draft.subjectId},draft.unitId){update(draft.copy(unitId=it))}
                BoundedTextField(draft.note,{update(draft.copy(note=it))},label={Text("Listening notes")},minLines=4,modifier=Modifier.fillMaxWidth(),maxCharacters=20000)
                val position=if(player.trackId==draft.id)player.position else draft.resumeMs
                OutlinedButton({update(draft.copy(bookmarks=draft.bookmarks+AudioBookmark(positionMs=position,label="Bookmark ${draft.bookmarks.size+1}")))},enabled=draft.bookmarks.size<1000){Text("Bookmark at ${audioTime(position)}")}
                draft.bookmarks.sortedBy {it.positionMs}.forEach {mark ->
                    BoundedTextField(mark.label,{label->update(draft.copy(bookmarks=draft.bookmarks.map {if(it.id==mark.id)it.copy(label=label) else it}))},label={Text("At ${audioTime(mark.positionMs)}")},modifier=Modifier.fillMaxWidth(),maxCharacters=500)
                    FlowRow {TextButton({vm.audio.seek(mark.positionMs)},enabled=player.trackId==draft.id){Text("Jump to bookmark")};TextButton({update(draft.copy(bookmarks=draft.bookmarks.filterNot {it.id==mark.id}))}){Text("Remove bookmark")}}
                }
                error?.let {Text(it,color=MaterialTheme.colorScheme.error)}
            }
            Button({runCatching {draft.validate(state.library.workspace.attachments.associateBy {it.id})}.onSuccess {focus.clearFocus();keyboard?.hide();vm.saveAudio(draft,original,dismiss)}.onFailure {error=it.message ?: "Check the title and bookmarks"}},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("Save audio note")}
        }}
    }
}
@Composable private fun PlaylistEditor(value: AudioPlaylist?,subject: String,unit: String?,state: AppState,vm: AppViewModel,dismiss: ()->Unit) {
    val base by rememberSaveable(value?.id){mutableStateOf(value?.let {Portability.json.encodeToString(it)})}
    val original=remember(base){base?.let {Portability.json.decodeFromString<AudioPlaylist>(it)}}
    var encoded by rememberSaveable(value?.id){mutableStateOf(Portability.json.encodeToString(original ?: AudioPlaylist(subjectId=subject,unitId=unit,title="")))}
    val draft=Portability.json.decodeFromString<AudioPlaylist>(encoded)
    fun update(next: AudioPlaylist){encoded=Portability.json.encodeToString(next)}
    var discard by rememberSaveable{mutableStateOf(false)};var error by remember{mutableStateOf<String?>(null)}
    val busy by vm.busy.collectAsStateWithLifecycle()
    val focus=androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard=androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    fun close(){if(draft!=original)discard=true else dismiss()}
    if(discard)ConfirmDialog("Discard playlist changes?","Your saved playlist is unchanged.",{discard=false},dismiss)
    androidx.compose.ui.window.Dialog(onDismissRequest={close()},properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.fillMaxSize()){Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp)) {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text("Playlist",style=MaterialTheme.typography.titleLarge);TextButton({close()}){Text("Close")}}
            LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                item {BoundedTextField(draft.title,{update(draft.copy(title=it))},label={Text("Playlist title")},modifier=Modifier.fillMaxWidth(),maxCharacters=300)}
                item {ChapterPicker(state.library.chapters.filter {it.subjectId==subject},draft.unitId){update(draft.copy(unitId=it))};Text("Play order",style=MaterialTheme.typography.titleMedium)}
                items(draft.trackIds,key={"order:$it"}) {id ->val track=state.library.workspace.audioNotes.find {it.id==id}
                    Column {Text(track?.title ?: "Unavailable recording");FlowRow {
                        TextButton({update(AudioQueue.move(draft,id,-1))},enabled=draft.trackIds.indexOf(id)>0){Text("Move earlier")}
                        TextButton({update(AudioQueue.move(draft,id,1))},enabled=draft.trackIds.indexOf(id)<draft.trackIds.lastIndex){Text("Move later")}
                        TextButton({update(draft.copy(trackIds=draft.trackIds-id))}){Text("Remove from playlist")}
                    }}
                }
                item {Text("Add recordings",style=MaterialTheme.typography.titleMedium)}
                items(state.library.workspace.audioNotes.filter {it.subjectId==subject && it.id !in draft.trackIds},key={"add:${it.id}"}) {track ->OutlinedButton({update(draft.copy(trackIds=draft.trackIds+track.id))},Modifier.fillMaxWidth()){Text("Add ${track.title}")}}
                error?.let {item {Text(it,color=MaterialTheme.colorScheme.error)}}
            }
            Button({runCatching {draft.validate(state.library.workspace.audioNotes.associateBy {it.id})}.onSuccess {focus.clearFocus();keyboard?.hide();vm.savePlaylist(draft,original,dismiss)}.onFailure {error=it.message ?: "Check the title and recordings"}},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("Save playlist")}
        }}
    }
}
