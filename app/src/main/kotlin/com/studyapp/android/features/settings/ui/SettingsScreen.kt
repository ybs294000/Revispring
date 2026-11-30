package com.studyapp.android.features.settings.ui

import com.studyapp.android.features.app.*
import com.studyapp.android.core.ui.*
import android.Manifest
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studyapp.android.core.TimerAlarms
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
import com.studyapp.android.BuildConfig

@Composable fun SettingsScreen(state: AppState, vm: AppViewModel, permissions: () -> Unit, open: (String) -> Unit = {}) {
    val p = state.preferences
    val context = LocalContext.current
    var precise by remember { mutableStateOf(TimerAlarms.precise(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { precise = TimerAlarms.precise(context) }
    var studyDefaults by remember { mutableStateOf(false) }
    var defaults by remember { mutableStateOf(false) }
    var schedule by remember { mutableStateOf(false) }
    var limit by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.message.value = if (granted) "Notifications allowed" else "Notifications are blocked. You can allow them in Android settings."
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let { uri -> vm.export(uri) } }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::previewImport) }
    val exportBundle = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { it?.let(vm::exportBundle) }
    val importBundle = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::previewBundle) }
    val importProgress by vm.importProgress.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageTitle("Make it yours", "Offline study, with optional user-key AI.")
        OutlinedButton({open("ai")}) {Text("Optional AI assistant (BYOK)")}
        OutlinedButton({open("ai-profile")}) {Text("AI study profile")}
        OutlinedButton({open("drafts")}) {Text("Saved drafts")}
        OutlinedButton({open("trash")}) {Text("Trash & recovery")}
        OutlinedButton({open("documents")}) {Text("PDF documents")}
        OutlinedButton({ open("audio") }) { Text("Audio notes & playlists") }
        OutlinedButton({ open("analytics") }) { Text("Learning insights") }
        OutlinedButton({ open("examinations") }) { Text("Exams & syllabus") }
        OutlinedButton({ open("recall-settings") }) { Text("Recall schedules") }
        OutlinedButton({ open("pro") }) { Text("Study tools & upgrade") }
        OutlinedButton({ open("exam-presets") }) { Text("Exam presets") }
        OutlinedButton({ open("automatic-backups") }) { Text("Automatic backups") }
        Text("Appearance", style = MaterialTheme.typography.titleLarge)
        OutlinedButton({open("widgets")}){Text("Widgets, shortcuts & keyboard")}
        OutlinedButton({open("reading-settings")}){Text("Reading, accent & AMOLED")}
        ThemeMode.entries.forEach { mode -> FilterChip(p.theme == mode, { vm.preferences { it.copy(theme = mode) } }, label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }) }
        Text("Color palette", style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ColorPalette.entries.forEach { palette ->
                FilterChip(p.palette == palette, { vm.preferences { it.copy(palette = palette) } }, label = { Text(if (palette == ColorPalette.SKY) "Sky · white & blue" else "Forest · soft green") })
            }
        }
        OutlinedButton(permissions, Modifier.fillMaxWidth()) { Text("Permissions & device access") }
        HorizontalDivider()
        Text("Study", style = MaterialTheme.typography.titleLarge)
        OutlinedButton({open("study-goals")}){Text("Study goals & achievements")}
        OutlinedButton({open("calendar")}){Text("Study calendar")}
        OutlinedButton({open("getting-started")}){Text("Getting started & examples")}
        OutlinedButton({ defaults = true }, Modifier.fillMaxWidth()) { Text("Default quiz configuration") }
        Text("New quizzes inherit these defaults. Existing quizzes keep their own settings.", style = MaterialTheme.typography.bodySmall)
        SwitchRow("Spaced revision", p.revisionEnabled, "Enable due reviews for the content types below. Free practice remains available when paused.") { checked -> vm.preferences { it.copy(revisionEnabled = checked) } }
        if (p.revisionEnabled) {
            SwitchRow("Quiz revision", p.quizRevision) { checked -> vm.preferences { it.copy(quizRevision = checked) } }
            SwitchRow("Flashcard revision", p.flashcardRevision) { checked -> vm.preferences { it.copy(flashcardRevision = checked) } }
            SwitchRow("Note revision", p.noteRevision) { checked -> vm.preferences { it.copy(noteRevision = checked) } }
            SwitchRow("Q&A revision", p.qaRevision) { checked -> vm.preferences { it.copy(qaRevision = checked) } }
            SwitchRow("Revision-sheet reviews", p.sheetRevision) { checked -> vm.preferences { it.copy(sheetRevision = checked) } }
        }
        SwitchRow("Shuffle free-practice items", p.shuffleCards, "Applies when starting flashcard or Q&A practice.") { checked -> vm.preferences { it.copy(shuffleCards = checked) } }
        SwitchRow("Prompt for session reflections", p.reflections, "Existing reflections remain available.") { checked -> vm.preferences { it.copy(reflections = checked) } }
        SwitchRow("Timer-completion notifications", p.timerNotifications, "Alerts for finished focus timers and breaks. Quiet hours apply; Android may delay delivery.") { enabled ->
            vm.preferences { it.copy(timerNotifications = enabled) }
            if (enabled && Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (p.timerNotifications && Build.VERSION.SDK_INT >= 31) {
            Text(if (precise) "Precise timer alerts are allowed." else "For on-time background alerts, allow precise timer alerts. Otherwise Android may delay them.", style = MaterialTheme.typography.bodySmall)
            if (!precise) OutlinedButton({
                runCatching { context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "package:${context.packageName}".toUri())) }
                    .onFailure { vm.message.value = "Open Alarms & reminders in Android settings to allow precise timer alerts." }
            }, Modifier.fillMaxWidth()) { Text("Allow precise timer alerts") }
        }
        OutlinedButton({ studyDefaults = true }, Modifier.fillMaxWidth()) { Text("Focus, break & daily goal") }
        OutlinedButton({ limit = true }, Modifier.fillMaxWidth()) { Text("Daily revision limit · ${p.dailyReviewLimit}") }
        HorizontalDivider()
        Text("Reminders", style = MaterialTheme.typography.titleLarge)
        SwitchRow("Study reminders", p.reminders, "Android may delay delivery to preserve battery.") { enabled ->
            vm.preferences { it.copy(reminders = enabled) }
            if (enabled && Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (p.reminders || p.timerNotifications) {
            SwitchRow("Only remind about due work", p.dueOnlyReminder, "Skip reminders without due reviews or unfinished planned tasks.") { enabled -> vm.preferences { it.copy(dueOnlyReminder = enabled) } }
            SwitchRow("Include today's planned tasks", p.planningReminders, "Remind about unfinished tasks as well as due reviews.") { checked -> vm.preferences { it.copy(planningReminders = checked) } }
            OutlinedButton({ schedule = true }, Modifier.fillMaxWidth()) { Text("Time · %02d:%02d".format(p.reminderHour, p.reminderMinute)) }
            Text("Quiet hours: %02d:00–%02d:00".format(p.quietStart, p.quietEnd) + if (p.quietStart == p.quietEnd) " (off)" else "", style = MaterialTheme.typography.bodyMedium)
            TextButton({ context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) }) { Text("Android notification settings") }
        }
        HorizontalDivider()
        Text("Your data", style = MaterialTheme.typography.titleLarge)
        OutlinedButton({ open("storage") }) { Text("Storage cleanup") }
        Text("Export a backup before changing devices or uninstalling. Backups contain all study content, attempts, reviews, sessions, reflections, plans and preferences.")
        OutlinedButton({ export.launch("studyapp-backup.json") }, Modifier.fillMaxWidth()) { Text("Export JSON backup") }
        OutlinedButton({ exportBundle.launch("revispring-backup.zip") }, Modifier.fillMaxWidth()) { Text("Export portable bundle") }
        OutlinedButton({ importBundle.launch(arrayOf("application/zip", "application/octet-stream")) }, Modifier.fillMaxWidth()) { Text("Import Revispring bundle") }
        importProgress?.let { progress ->
            Text(progress)
            TextButton({ vm.cancelImport() }) { Text("Cancel file import") }
        }
        Text("Use a portable ZIP for a complete backup including images, original audio and PDFs. JSON contains text, metadata and file references; it does not contain those binary files.", style = MaterialTheme.typography.bodySmall)
        OutlinedButton({ import.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }, Modifier.fillMaxWidth()) { Text("Import JSON backup / study pack") }
        Text("Imports merge identical IDs and reject conflicting IDs. Nothing is silently overwritten. No cloud backup or sync.", style = MaterialTheme.typography.bodySmall)
        HorizontalDivider()
        Text("Revispring ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
        Text("Offline by design. No account, ads or tracking. Notes and study history stay on this device unless you export them.", style = MaterialTheme.typography.bodyMedium)
    }
    if (studyDefaults) StudyDefaultsDialog(p, { studyDefaults = false }) { value -> vm.preferences { it.copy(focusMinutes = value.focusMinutes, breakMinutes = value.breakMinutes, dailyFocusMinutes = value.dailyFocusMinutes) } }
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

@Composable private fun StudyDefaultsDialog(p: Preferences, dismiss: () -> Unit, save: (Preferences) -> Unit) {
    var focus by rememberSaveable { mutableStateOf(p.focusMinutes.toString()) }; var rest by rememberSaveable { mutableStateOf(p.breakMinutes.toString()) }; var daily by rememberSaveable { mutableStateOf(p.dailyFocusMinutes.toString()) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(onDismissRequest = dismiss, title = { Text("Study defaults") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            NumberField("Focus minutes (1–480)", focus, { focus = it }); NumberField("Break minutes (1–120)", rest, { rest = it }); NumberField("Daily focus goal (1–1440)", daily, { daily = it })
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = { TextButton({ runCatching { p.copy(focusMinutes = focus.toInt(), breakMinutes = rest.toInt(), dailyFocusMinutes = daily.toInt()).also { it.validate() } }.onSuccess { save(it); dismiss() }.onFailure { error = "Check the minute ranges." } }) { Text("Save") } }, dismissButton = { TextButton(dismiss) { Text("Cancel") } })
}
