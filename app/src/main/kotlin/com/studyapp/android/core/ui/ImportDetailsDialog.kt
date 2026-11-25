package com.studyapp.android.core.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.studyapp.engine.MarkdownLocation

@Composable fun ImportDetailsDialog(warnings: List<String>, locations: List<MarkdownLocation>, close: () -> Unit) {
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    Text("Import details", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(close) { Text("Done") }
                }
                LazyColumn(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (warnings.isNotEmpty()) item { Text("${warnings.size} warnings", style = MaterialTheme.typography.titleMedium) }
                    items(warnings) { Text(it) }
                    if (locations.isNotEmpty()) item { Text("Content mapping", style = MaterialTheme.typography.titleMedium) }
                    items(locations) { location -> Text("${location.sourcePath}\n→ ${location.unitName ?: "Subject root"}") }
                }
            }
        }
    }
}
