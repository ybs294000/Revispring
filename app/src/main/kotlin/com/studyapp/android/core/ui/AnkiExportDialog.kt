package com.studyapp.android.core.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable fun AnkiExportDialog(sourceId: String, dismiss: () -> Unit, export: (Uri, String, Boolean, Boolean) -> Unit) {
    var modern by rememberSaveable { mutableStateOf(true) }
    var progress by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) export(uri, sourceId, modern, progress)
        dismiss()
    }
    AlertDialog(onDismissRequest = dismiss, title = { Text("Export Anki package") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Unchanged imported cards retain common note types, cloze fields and stable Anki note identities. Edited cards become independent Basic notes. Original notes include all fields, including fields not shown on selected cards; review these before sharing.")
            SwitchRow("Current compressed format", modern) { modern = it }
            Text(if (modern) "For current Anki and AnkiDroid versions." else "Legacy package for older compatible readers.", style = MaterialTheme.typography.bodySmall)
            SwitchRow("Include native review progress", progress) { progress = it }
            Text("Off starts fresh in Anki. On maps common review intervals and counts; native scheduling is not Anki FSRS and review logs are not transferred.", style = MaterialTheme.typography.bodySmall)
            Text("Supported local images are included. Executable HTML, remote resources, audio and unsupported custom styles are excluded; any conversion warnings appear after export.", style = MaterialTheme.typography.bodySmall)
        }
    }, confirmButton = { TextButton({ picker.launch("revispring-$sourceId.apkg") }) { Text("Choose destination") } }, dismissButton = { TextButton(dismiss) { Text("Cancel") } })
}
