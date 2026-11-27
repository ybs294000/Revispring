package com.studyapp.android.features.revision.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studyapp.android.features.app.AppViewModel
import com.studyapp.engine.CardAudio

@Composable fun CardAudioPlayer(cue: CardAudio, vm: AppViewModel, label: String) {
    val transport by vm.audio.state.collectAsStateWithLifecycle()
    val current = transport.trackId == cue.mediaId
    val busy by vm.busy.collectAsStateWithLifecycle()
    DisposableEffect(cue.mediaId) { onDispose { vm.audio.stopCue(cue.mediaId) } }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(cue.label, style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ vm.playCardAudio(cue) }, enabled = !busy) { Text(if(current && transport.playing) "Replay ${label.removePrefix("Play ")}" else label) }
            if(current && transport.playing) TextButton({ vm.audio.pause() }) { Text("Pause excerpt") }
        }
        if(current) {
            Text("${transport.position / 1000} / ${(cue.endMs - cue.startMs) / 1000} seconds", style = MaterialTheme.typography.bodySmall)
            transport.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}
