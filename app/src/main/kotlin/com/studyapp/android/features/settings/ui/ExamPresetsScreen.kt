package com.studyapp.android.features.settings.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.studyapp.android.core.ui.*
import com.studyapp.android.features.app.*
import com.studyapp.engine.*
import kotlinx.serialization.encodeToString

@Composable fun ExamPresetsScreen(state: AppState, vm: AppViewModel) {
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var create by rememberSaveable { mutableStateOf(false) }
    var remove by rememberSaveable { mutableStateOf<String?>(null) }
    val presets = state.library.study.examPresets.sortedBy { it.name.lowercase(java.util.Locale.ROOT) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { PageTitle("Exam presets", "Reusable settings for a new attempt. Saved attempts keep their own configuration.") }
        item { Button({ create = true }, enabled = presets.size < ExamPresets.MAX_PRESETS) { Text("New preset") } }
        if (presets.isEmpty()) item { EmptyState("Set up a familiar exam once", "Create a named preset, then choose it from a quiz before starting. Custom quiz settings remain available too.") }
        items(presets, key = { it.id }) { preset -> OutlinedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(preset.name, style = MaterialTheme.typography.titleMedium)
                Text(if (preset.config.totalSeconds > 0) "Total timer: ${preset.config.totalSeconds} seconds" else "No total timer", style = MaterialTheme.typography.bodySmall)
                Row { TextButton({ selected = Portability.json.encodeToString(preset) }) { Text("Edit") }; TextButton({ remove = Portability.json.encodeToString(preset) }) { Text("Delete") } }
            }
        } }
    }
    if (create || selected != null) PresetEditor(selected?.let { Portability.json.decodeFromString<ExamPreset>(it) }, { create = false; selected = null }, vm::savePreset)
    remove?.let { json -> val preset = Portability.json.decodeFromString<ExamPreset>(json)
        ConfirmDialog("Delete preset?", "${preset.name} will be removed. Existing quizzes and attempts keep their settings.", { remove = null }) { vm.deletePreset(preset) { remove = null } }
    }
}
@Composable private fun PresetEditor(original: ExamPreset?, dismiss: () -> Unit, save: (ExamPreset, ExamPreset?, () -> Unit) -> Unit) {
    val key = original?.id ?: "new"
    var json by rememberSaveable(key) { mutableStateOf(Portability.json.encodeToString(original ?: ExamPreset(name = "", config = QuizConfig()))) }
    var config by rememberSaveable(key) { mutableStateOf(false) }
    val draft = Portability.json.decodeFromString<ExamPreset>(json)
    val valid = draft.name.trim().isNotEmpty() && draft.name.trim().length <= 80
    AlertDialog(onDismissRequest = dismiss, title = { Text(if (original == null) "New exam preset" else "Edit exam preset") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            BoundedTextField(draft.name, { json = Portability.json.encodeToString(draft.copy(name = it)) }, label = { Text("Preset name") }, singleLine = true,maxCharacters=80)
            Text("Marking, hints, timers, shuffling and feedback are saved together. Starting with this preset snapshots its settings into the attempt.")
            OutlinedButton({ config = true }) { Text("Edit exam settings") }
        }
    }, confirmButton = { TextButton({ save(draft.copy(name = draft.name.trim()), original, dismiss) }, enabled = valid && !config) { Text("Save") } }, dismissButton = { TextButton(dismiss) { Text("Cancel") } })
    if (config) ConfigEditor(draft.config, "Preset settings", { config = false }) { next -> json = Portability.json.encodeToString(draft.copy(config = next)); config = false }
}
