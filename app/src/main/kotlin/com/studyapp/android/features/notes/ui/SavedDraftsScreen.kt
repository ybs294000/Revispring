package com.studyapp.android.features.notes.ui

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.studyapp.android.core.ui.*
import com.studyapp.android.data.*
import com.studyapp.android.features.app.AppViewModel
import kotlinx.coroutines.CancellationException
import com.studyapp.engine.EditorKind

@Composable fun SavedDraftsScreen(vm:AppViewModel,open:(String)->Unit){
    var listing by remember {mutableStateOf<DraftListing?>(null)};var error by remember {mutableStateOf<String?>(null)}
    var refresh by remember {mutableIntStateOf(0)};var discard by remember {mutableStateOf<StoredDraft?>(null)};var damaged by remember {mutableStateOf<String?>(null)}
    val changed by vm.editors.changes.collectAsStateWithLifecycle()
    LaunchedEffect(refresh,changed){try{listing=vm.editors.list();error=null}catch(cancelled:CancellationException){throw cancelled}catch(failure:Exception){error=failure.message ?: "Could not read private drafts"}}
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        item {PageTitle("Saved drafts","Unfinished work on this device")}
        item {Text("Save to your library before exporting a library backup. Private drafts and their undo history stay on this device.")}
        item {TextButton({refresh++}){Text("Refresh drafts")}}
        error?.let {item {Text(it,color=MaterialTheme.colorScheme.error)}}
        if(listing==null && error==null)item {LinearProgressIndicator(Modifier.fillMaxWidth())}
        if(listing?.let {it.drafts.isEmpty() && it.problems.isEmpty()}==true)item {EmptyState("No saved drafts","Unfinished note, revision-sheet, question and Q&A edits will appear here.")}
        items(listing?.drafts.orEmpty(),key={it.draft.id}) {stored->val draft=stored.draft
            OutlinedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text(draft.label.ifBlank {"Untitled draft"},style=MaterialTheme.typography.titleMedium)
                Text("Unfinished edits · ${draft.text.undo.size} undo steps")
                Row {TextButton({val parent=Uri.encode(draft.parent.id);val id=Uri.encode(draft.target.id);val journal=Uri.encode(draft.id);val route=when(draft.kind){EditorKind.NOTE->"note-edit/$parent/$id?create=true&draft=$journal";EditorKind.QA->"recall-edit/$parent/$id?create=true&draft=$journal";EditorKind.QUESTION->"question/$parent/$id?draft=$journal";else->null};route?.let(open)},enabled=draft.kind in listOf(EditorKind.NOTE,EditorKind.QA,EditorKind.QUESTION)){Text("Resume ${draft.label.ifBlank {"draft"}}")};TextButton({discard=stored}){Text("Discard draft")}}
            }}
        }
        items(listing?.problems.orEmpty(),key={"problem:${it.id}"}) {problem->OutlinedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(16.dp)){Text(problem.message);TextButton({damaged=problem.id}){Text("Discard unreadable draft")}}}}
    }
    discard?.let {stored->ConfirmDialog("Discard this private draft?","Unfinished edits and undo history are removed. Saved library content stays unchanged.",{discard=null}){vm.task {vm.editors.discard(stored)}}}
    damaged?.let {id->ConfirmDialog("Discard unreadable draft?","The retained private file is permanently removed. Saved library content stays unchanged.",{damaged=null}){vm.task {vm.editors.discardUnreadable(id)}}}
}
