package com.studyapp.android.features.authoring.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.studyapp.android.data.AuthoringDraftSession
import com.studyapp.android.data.DraftStatus

@Composable fun DraftControls(status:DraftStatus,session:AuthoringDraftSession){
    Text(if(status.diskError!=null)"Draft not yet saved on this device" else if(status.persistedRevision==status.record.text.revision)"Draft saved on this device" else "Saving draft…",style=MaterialTheme.typography.bodySmall)
    status.diskError?.let {Text(it,color=MaterialTheme.colorScheme.error,modifier=Modifier.semantics {liveRegion=LiveRegionMode.Polite});TextButton(session::flush,enabled=!status.working){Text("Retry draft save")}}
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
        OutlinedButton(session::undo,enabled=!status.working && status.record.text.undo.isNotEmpty()){Text("Undo")}
        OutlinedButton(session::redo,enabled=!status.working && status.record.text.redo.isNotEmpty()){Text("Redo")}
    }
    if(status.record.text.dropped>0)Text("Older undo steps have reached the history limit. Current text is kept.",style=MaterialTheme.typography.bodySmall)
}
@Composable fun DraftLeaveDialog(status:DraftStatus,busy:Boolean,session:AuthoringDraftSession,dismiss:()->Unit){
    AlertDialog(onDismissRequest={if(!status.working)dismiss()},title={Text("Leave editor?")},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text("Keep this private draft to resume later, or discard it. Saved library content stays unchanged.")
        OutlinedButton({dismiss();session.keep()},enabled=!status.working && !busy,modifier=Modifier.fillMaxWidth()){Text("Keep draft")}
        TextButton({dismiss();session.discard()},enabled=!status.working && !busy,modifier=Modifier.fillMaxWidth()){Text("Discard changes")}
    }},confirmButton={TextButton(dismiss){Text("Continue editing")}})
}
