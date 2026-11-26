package com.studyapp.android.features.settings.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studyapp.android.core.ui.*
import com.studyapp.android.features.app.AppViewModel

@Composable fun AutomaticBackupScreen(vm: AppViewModel) {
    val state by vm.backupState.collectAsStateWithLifecycle()
    val busy by vm.backupRunning.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> if (uri != null) vm.chooseBackupFolder(uri) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PageTitle("Automatic backups", "Optional full-library copies to a folder you choose. Your live database stays inside the app.")
        OutlinedButton({ picker.launch(null) }) { Text(if (state.folder == null) "Choose backup folder" else "Change backup folder") }
        Text(if (state.folder == null) "No folder selected" else "A folder is selected. Access can be changed in Android settings.", style = MaterialTheme.typography.bodySmall)
        if (state.folder == null) Text("Choose a folder to enable automatic backups.") else SwitchRow("Automatic backups", state.enabled) { vm.enableBackups(it) }
        Text("Android schedules background work and may delay it. Manual full backup and restore remain available in Settings.", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(state.intervalHours == 24L, { vm.backupFrequency(24) }, label = { Text("Daily") })
            FilterChip(state.intervalHours == 168L, { vm.backupFrequency(168) }, label = { Text("Weekly") })
        }
        Text("Keep verified backups", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(3,5,10,30).forEach { count -> FilterChip(state.keep == count, { vm.backupRetention(count) }, label = { Text(count.toString()) }) } }
        Text("Older app-managed files are removed only after a new backup is read back and verified. Other files are left alone. Retention changes apply after the next verified backup.", style = MaterialTheme.typography.bodySmall)
        Button({ vm.runBackup() }, enabled = state.folder != null && !busy, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Backing up…" else "Back up now") }
        state.lastSuccessAt?.let { Text("Last verified backup: ${date(it)}") }
        if (state.lastFolder != null && state.lastFolder != state.folder) Text("The last verified backup belongs to a previous folder.", style = MaterialTheme.typography.bodySmall)
        state.lastError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Text("Folder grants, purchase records and unfinished editor drafts are not included. Saved content, supported images, settings and study history are included.", style = MaterialTheme.typography.bodySmall)
    }
}
