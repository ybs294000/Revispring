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
import com.studyapp.engine.BundleSelection
import com.studyapp.engine.Portability
import kotlinx.serialization.encodeToString

/** Freeze the chosen scope/history before opening the system picker, including recreation. */
@Composable fun ExportBundleButton(
    selection: BundleSelection, label: String = "Export bundle", enabled: Boolean = true,
    export: (Uri, BundleSelection, Boolean) -> Unit,
) {
    var show by rememberSaveable { mutableStateOf(false) }
    var history by rememberSaveable { mutableStateOf(false) }
    var pendingScope by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingHistory by rememberSaveable { mutableStateOf(false) }
    val latestExport = rememberUpdatedState(export)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val scope = pendingScope
        pendingScope = null
        if (uri != null && scope != null) latestExport.value(uri, Portability.json.decodeFromString(scope), pendingHistory)
    }
    TextButton({ show = true }, enabled = enabled && pendingScope == null) { Text(label) }
    if (show) AlertDialog(onDismissRequest = { show = false }, title = { Text(label) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Copy the selected content, its subject/chapter labels and referenced images/audio/PDF files into a portable ZIP. Audio excerpts include the entire original recording, not only the played segment. Links to other notes do not copy those notes.")
            SwitchRow("Include review history", history, "Adds matching attempts, answers, review snapshots and schedules. Leave off when sharing study material.") { history = it }
            Text("Document annotations/bookmarks, content tags and relationships between included items are included. Favourites, pins, recent items, personal settings, daily plans and focus-session reflections are excluded. Use a full-library backup for complete recovery.")
        }
    }, confirmButton = { TextButton({
        pendingScope = Portability.json.encodeToString(selection)
        pendingHistory = history
        show = false
        picker.launch("revispring-selection.zip")
    }) { Text("Choose destination") } }, dismissButton = { TextButton({ show = false }) { Text("Cancel") } })
}
