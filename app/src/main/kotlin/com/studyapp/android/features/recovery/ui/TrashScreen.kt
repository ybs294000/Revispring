package com.studyapp.android.features.recovery.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studyapp.android.core.ui.*
import com.studyapp.android.features.app.*
import com.studyapp.engine.*
import kotlinx.coroutines.CancellationException

@Composable fun TrashContentDialog(ref:ContentRef,vm:AppViewModel,dismiss:()->Unit,deleted:()->Unit){
    val operation=rememberSaveable(ref){newId()}
    var version by rememberSaveable(ref){mutableStateOf<String?>(null)}
    var title by rememberSaveable(ref){mutableStateOf("")}
    var count by rememberSaveable(ref){mutableIntStateOf(0)}
    var error by remember {mutableStateOf<String?>(null)}
    val state by vm.state.collectAsStateWithLifecycle();val busy by vm.busy.collectAsStateWithLifecycle()
    val receipt=state.library.workspace.trash.find {it.id==operation}
    LaunchedEffect(receipt){if(receipt!=null)deleted()}
    LaunchedEffect(ref){if(version==null && receipt==null)try{val preview=vm.recoveryPreview(ref);title=preview.title;count=preview.removed.size;version=preview.definitionVersion()}catch(cancelled:CancellationException){throw cancelled}catch(failure:Exception){error=failure.message ?: "Could not read this item"}}
    AlertDialog(onDismissRequest={if(!busy)dismiss()},title={Text("Move to Trash?")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
        if(version==null && error==null)LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(title)
        Text(if(ref.kind==ContentKind.UNIT)"The chapter is removed; its content stays in the subject. Restoring the chapter reattaches unchanged items." else "This removes $count item(s) from your library and saves their content and schedules in Trash. Study history stays available.")
        Text("Trash is included in full backups and holds up to 100 deletions. Nothing expires automatically. Permanently remove selected snapshots when you no longer need them.")
        error?.let {Text(it,color=MaterialTheme.colorScheme.error)}
    }},confirmButton={TextButton({version?.let {vm.trashContent(ref,it,operation)}},enabled=version!=null && !busy){Text("Move to Trash")}},dismissButton={TextButton(dismiss,enabled=!busy){Text("Cancel")}})
}

@Composable fun TrashScreen(state:AppState,vm:AppViewModel){
    val entries=state.library.workspace.trash.sortedByDescending {it.deletedAt}
    val busy by vm.busy.collectAsStateWithLifecycle()
    var selected by rememberSaveable {mutableStateOf<String?>(null)}
    var action by rememberSaveable {mutableStateOf(RecoveryAction.RESTORE.name)}
    var operation by rememberSaveable {mutableStateOf(newId())}
    var parents by rememberSaveable {mutableStateOf(false)}
    val receipt=state.library.workspace.recoveryEvents.find {it.id==operation}
    LaunchedEffect(receipt){if(receipt!=null)selected=null}
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        item {PageTitle("Trash & recovery","${entries.size} of ${RecoveryState.LIMIT} saved deletions")}
        item {Text("Restore deleted content with its saved schedules. Existing study history and newer content are preserved. Full backups include Trash; selected-content sharing excludes it.")}
        if(entries.isEmpty())item {EmptyState("Trash is empty","Deleted study content will appear here until you choose to permanently remove it.")}
        items(entries,key={it.id}) {entry->OutlinedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text(entry.title,style=MaterialTheme.typography.titleMedium)
            Text("${entry.root.kind.label} · ${entry.removed.size} item(s)")
            Text(java.time.Instant.ofEpochMilli(entry.deletedAt).atZone(java.time.ZoneId.systemDefault()).toLocalDateTime().toString(),style=MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                OutlinedButton({selected=entry.id;action=RecoveryAction.RESTORE.name;operation=newId();parents=false},enabled=!busy){Text("Restore ${entry.title}")}
                TextButton({selected=entry.id;action=RecoveryAction.PURGE.name;operation=newId();parents=false},enabled=!busy){Text("Permanently remove ${entry.title}")}
            }
        }}}
    }
    entries.find {it.id==selected}?.let {entry->val restoring=action==RecoveryAction.RESTORE.name
        AlertDialog(onDismissRequest={if(!busy)selected=null},title={Text(if(restoring)"Restore from Trash?" else "Permanently remove snapshot?")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Text(entry.title)
            Text(if(restoring)"Existing content is never replaced. Restore missing folders or collections from Trash first. Changed chapter memberships and edited playlists stay as they are and are reported after restoration." else "This deletion cannot be undone in this library. Older exported backups may still contain this content. Historical attempts and reviews remain available.")
            if(restoring){Row(Modifier.fillMaxWidth().heightIn(min=48.dp).toggleable(value=parents,enabled=!busy,role=Role.Checkbox,onValueChange={parents=it}),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {Checkbox(parents,onCheckedChange=null);Text("Recreate missing folders, collections and playlist tracks",Modifier.weight(1f))}
                if(parents)Text("Missing folders and collections use their saved names. Recreated playlist tracks use the original audio file, without bookmarks or listening notes. Existing folders and collections keep their current names and settings.")}
        }},confirmButton={TextButton({if(restoring)vm.restoreContent(entry.id,operation,parents) else vm.purgeContent(entry.id,operation)},enabled=!busy){Text(if(restoring)"Restore snapshot" else "Permanently remove snapshot")}},dismissButton={TextButton({selected=null},enabled=!busy){Text("Cancel")}})
    }
}
