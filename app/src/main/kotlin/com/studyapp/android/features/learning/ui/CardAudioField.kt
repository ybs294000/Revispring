package com.studyapp.android.features.learning.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.studyapp.engine.*
import java.math.BigDecimal

private fun seconds(ms: Long) = BigDecimal(ms).movePointLeft(3).stripTrailingZeros().toPlainString()
private fun millis(value: String): Long? = if(!Regex("[0-9]{1,5}(\\.[0-9]{1,3})?").matches(value)) null else runCatching { value.toBigDecimal().movePointRight(3).longValueExact() }.getOrNull()

@Composable fun CardAudioField(label: String, value: CardAudio?, work: StudyWorkspace, subjectId: String, rawBounds:CardAudioBounds?=null, updateBounds:(((CardAudioBounds)->CardAudioBounds)->Unit)?=null, discardBounds:(()->Unit)?=null, change: (CardAudio?) -> Unit) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var localStart by rememberSaveable(value) { mutableStateOf(value?.let { seconds(it.startMs) }.orEmpty()) }
    var localEnd by rememberSaveable(value) { mutableStateOf(value?.let { seconds(it.endMs) }.orEmpty()) }
    val start=rawBounds?.start ?: localStart;val end=rawBounds?.end ?: localEnd
    var error by remember { mutableStateOf<String?>(null) }
    OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        if(value != null) {
            Text(value.label)
            Text("${seconds(value.startMs)}–${seconds(value.endMs)} seconds", style = MaterialTheme.typography.bodySmall)
            TextButton({ localStart = seconds(value.startMs); localEnd = seconds(value.endMs); error = null; editing = true }) { Text("Edit $label bounds") }
            TextButton({ change(null); error = null }) { Text("Remove $label") }
        }
        OutlinedButton({ choosing = true }) { Text("Choose $label") }
    } }
    if(editing && value != null) AlertDialog(onDismissRequest = { discardBounds?.invoke();editing = false }, title = { Text("Edit $label bounds") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Use seconds with at most three decimal places; the end must follow the start and stay within the recording.")
            OutlinedTextField(start, { text->if(updateBounds!=null)updateBounds {it.copy(start=text)} else if(text.length<=16)localStart=text else error="Use at most 16 characters for seconds" }, label = { Text("$label start (seconds)") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(end, { text->if(updateBounds!=null)updateBounds {it.copy(end=text)} else if(text.length<=16)localEnd=text else error="Use at most 16 characters for seconds" }, label = { Text("$label end (seconds)") }, modifier = Modifier.fillMaxWidth())
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = { TextButton({
        runCatching { value.copy(startMs = requireNotNull(millis(start)) { "Enter valid start seconds" }, endMs = requireNotNull(millis(end)) { "Enter valid end seconds" }).also { it.validateAsset(work.attachments.associateBy { asset -> asset.id }) } }
            .onSuccess { change(it); error = null; editing = false }.onFailure { error = it.message }
    }) { Text("Apply bounds") } }, dismissButton = { TextButton({ discardBounds?.invoke();editing = false }) { Text("Cancel") } })
    if(choosing) AlertDialog(onDismissRequest = { choosing = false }, title = { Text("Choose $label") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            val tracks = work.audioNotes.filter { it.subjectId == subjectId }
            if(tracks.isEmpty()) Text("No audio notes in this subject. Import or record one from Audio notes first.")
            tracks.forEach { track -> TextButton({
                work.attachments.find { it.id == track.assetId }?.durationMs?.let { duration -> change(CardAudio(track.assetId, 0, duration, track.title)); error = null }
                choosing = false
            }) { Text(track.title) } }
        }
    }, confirmButton = { TextButton({ choosing = false }) { Text("Close") } })
}
