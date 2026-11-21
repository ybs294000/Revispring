package com.studyapp.android.features.settings.ui

import com.studyapp.android.features.app.*
import com.studyapp.android.core.ui.*
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.studyapp.engine.*

@Composable fun SettingsScreen(state: AppState, vm: AppViewModel) {
    val p = state.preferences
    val context = LocalContext.current
    var defaults by remember { mutableStateOf(false) }
    var schedule by remember { mutableStateOf(false) }
    var limit by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.message.value = if (granted) "Notifications allowed" else "Notifications are blocked. You can allow them in Android settings."
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let { uri -> vm.export(uri) } }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::previewImport) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageTitle("Make it yours", "Simple preferences. Your data stays on this device.")
        Text("Appearance", style = MaterialTheme.typography.titleLarge)
        ThemeMode.entries.forEach { mode -> FilterChip(p.theme == mode, { vm.preferences { it.copy(theme = mode) } }, label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }) }
        HorizontalDivider()
        Text("Study", style = MaterialTheme.typography.titleLarge)
        OutlinedButton({ defaults = true }, Modifier.fillMaxWidth()) { Text("Default quiz configuration") }
        Text("New quizzes inherit these defaults. Existing quizzes keep their own settings.", style = MaterialTheme.typography.bodySmall)
        SwitchRow("Spaced revision", p.revisionEnabled, "Quiz completion updates revision schedules when enabled.") { checked -> vm.preferences { it.copy(revisionEnabled = checked, dueOnlyReminder = if (!checked) false else it.dueOnlyReminder) } }
        OutlinedButton({ limit = true }, Modifier.fillMaxWidth()) { Text("Daily revision limit · ${p.dailyReviewLimit}") }
        HorizontalDivider()
        Text("Reminders", style = MaterialTheme.typography.titleLarge)
        SwitchRow("Study reminders", p.reminders, "Android may delay delivery to preserve battery.") { enabled ->
            vm.preferences { it.copy(reminders = enabled) }
            if (enabled && Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (p.reminders) {
            SwitchRow("Only remind when revision is due", p.dueOnlyReminder, "Requires spaced revision to be enabled.") { enabled -> vm.preferences { it.copy(dueOnlyReminder = enabled, revisionEnabled = if (enabled) true else it.revisionEnabled) } }
            OutlinedButton({ schedule = true }, Modifier.fillMaxWidth()) { Text("Time · %02d:%02d".format(p.reminderHour, p.reminderMinute)) }
            Text("Quiet hours: %02d:00–%02d:00".format(p.quietStart, p.quietEnd) + if (p.quietStart == p.quietEnd) " (off)" else "", style = MaterialTheme.typography.bodyMedium)
            TextButton({ context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) }) { Text("Android notification settings") }
        }
        HorizontalDivider()
        Text("Your data", style = MaterialTheme.typography.titleLarge)
        Text("Export a backup before changing devices or uninstalling. Backups contain subjects, quizzes, historical attempts, revision records and preferences.")
        OutlinedButton({ export.launch("studyapp-backup.json") }, Modifier.fillMaxWidth()) { Text("Export JSON backup") }
        OutlinedButton({ import.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }, Modifier.fillMaxWidth()) { Text("Import JSON backup / study pack") }
        Text("Imports merge identical IDs and reject conflicting IDs. Nothing is silently overwritten. No cloud backup or sync.", style = MaterialTheme.typography.bodySmall)
        HorizontalDivider()
        Text("StudyApp 1.0.0", style = MaterialTheme.typography.titleMedium)
        Text("Offline by design. No account, ads or tracking. Flashcards, notes and Q&A are planned for later releases.", style = MaterialTheme.typography.bodyMedium)
    }
    if (defaults) ConfigEditor(p.defaults, "New quiz defaults", { defaults = false }) { config -> vm.preferences { it.copy(defaults = config) } }
    if (limit) NameDialog("Daily revision limit (1–500)", p.dailyReviewLimit.toString(), { limit = false }) { text ->
        val n = text.toIntOrNull()
        if (n == null || n !in 1..500) vm.message.value = "Enter a limit from 1 to 500" else vm.preferences { it.copy(dailyReviewLimit = n) }
    }
    if (schedule) ScheduleDialog(p, { schedule = false }) { next -> vm.preferences { it.copy(reminderHour = next.reminderHour, reminderMinute = next.reminderMinute, quietStart = next.quietStart, quietEnd = next.quietEnd) } }
}
@Composable private fun ScheduleDialog(p: Preferences, dismiss: () -> Unit, save: (Preferences) -> Unit) {
    var hour by rememberSaveable { mutableStateOf(p.reminderHour.toString()) }
    var minute by rememberSaveable { mutableStateOf(p.reminderMinute.toString()) }
    var start by rememberSaveable { mutableStateOf(p.quietStart.toString()) }
    var end by rememberSaveable { mutableStateOf(p.quietEnd.toString()) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(onDismissRequest = dismiss, title = { Text("Reminder schedule") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField("Hour (0–23)", hour, { hour = it }); NumberField("Minute (0–59)", minute, { minute = it })
            NumberField("Quiet start hour (0–23)", start, { start = it }); NumberField("Quiet end hour (0–23)", end, { end = it })
            Text("Equal quiet start/end disables quiet hours. A reminder inside quiet hours moves to their end.")
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = { TextButton({ runCatching { p.copy(reminderHour = hour.toInt(), reminderMinute = minute.toInt(), quietStart = start.toInt(), quietEnd = end.toInt()).also { it.validate() } }.onSuccess { save(it); dismiss() }.onFailure { error = "Check the hours and minutes." } }) { Text("Save") } }, dismissButton = { TextButton(dismiss) { Text("Cancel") } })
}
