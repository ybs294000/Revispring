package com.studyapp.android.core.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.studyapp.engine.*
import kotlinx.serialization.encodeToString

@OptIn(ExperimentalLayoutApi::class)
@Composable fun RecallPolicyDialog(scope: RecallScope, title: String, policies: List<RecallPolicy>, preferences: Preferences,
    dismiss: () -> Unit, save: (RecallPolicy, RecallPolicy?, () -> Unit) -> Unit, reset: (RecallPolicy, () -> Unit) -> Unit,
) {
    val key = "${scope.kind}:${scope.id}"
    val originalJson = rememberSaveable(key) { policies.find { it.scope == scope }?.let { Portability.json.encodeToString(it) } ?: "" }
    val original = originalJson.takeIf { it.isNotEmpty() }?.let { Portability.json.decodeFromString<RecallPolicy>(it) }
    var draftJson by rememberSaveable(key) { mutableStateOf(Portability.json.encodeToString(original ?: RecallPolicy(scope))) }
    val draft = Portability.json.decodeFromString<RecallPolicy>(draftJson)
    val recurrence = draft.recurrence
    fun update(next: RecallPolicy) { draftJson = Portability.json.encodeToString(next) }
    var time by rememberSaveable(key) { mutableStateOf(String.format(java.util.Locale.ROOT, "%02d:%02d", (draft.reminderMinute ?: (preferences.reminderHour * 60 + preferences.reminderMinute)) / 60, (draft.reminderMinute ?: preferences.reminderMinute) % 60)) }
    var days by rememberSaveable(key) { mutableStateOf((draft.recurrence?.intervalDays ?: 1).toString()) }
    val timeParts = Regex("([0-9]{2}):([0-9]{2})").matchEntire(time)
    val timeHour = timeParts?.groupValues?.get(1)?.toIntOrNull()
    val timeMinute = timeParts?.groupValues?.get(2)?.toIntOrNull()
    val timeValid = draft.reminderMinute == null || (timeHour != null && timeMinute != null && timeHour in 0..23 && timeMinute in 0..59 && draft.reminderMinute == timeHour * 60 + timeMinute)
    val daysValid = recurrence?.mode != RecallMode.FIXED || (days.toIntOrNull() in 1..3650 && days.toIntOrNull() == recurrence.intervalDays)
    val valid = runCatching { draft.validate() }.isSuccess && timeValid && daysValid
    AlertDialog(onDismissRequest = dismiss, title = { Text("Recall: $title") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Settings inherit from type, subject, unit and collection. A parent pause, global/type pause or archived subject always suppresses automatic review and reminders. Practice stays available.", style = MaterialTheme.typography.bodySmall)
            RecallChoice("Review inclusion", listOf("Inherit", "Include", "Exclude"), when (draft.included) { null -> 0; true -> 1; false -> 2 }) { update(draft.copy(included = when(it) { 1 -> true; 2 -> false; else -> null })) }
            SwitchRow("Pause this scope", draft.paused) { update(draft.copy(paused = it)) }
            RecallChoice("Recurrence", listOf("Inherit", "Adaptive", "Fixed interval", "Weekdays"), when(recurrence?.mode) { null -> 0; RecallMode.ADAPTIVE -> 1; RecallMode.FIXED -> 2; RecallMode.WEEKDAYS -> 3 }) { index ->
                if (index == 2) days = "1"
                update(draft.copy(recurrence = when(index) { 0 -> null; 1 -> RecallRecurrence(); 2 -> RecallRecurrence(RecallMode.FIXED); else -> RecallRecurrence(RecallMode.WEEKDAYS, weekdays = setOf(1)) }))
            }
            if (recurrence?.mode == RecallMode.FIXED) {
                OutlinedTextField(days, { value -> days = value; value.toIntOrNull()?.takeIf { it in 1..3650 }?.let { update(draft.copy(recurrence = recurrence.copy(intervalDays = it))) } }, label = { Text("Every how many days (1–3650)") }, singleLine = true, isError = !daysValid)
            }
            if (recurrence?.mode == RecallMode.WEEKDAYS) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").forEachIndexed { i, label ->
                    val day = i + 1; val selected = day in recurrence.weekdays
                    FilterChip(selected, { update(draft.copy(recurrence = recurrence.copy(weekdays = if (selected) recurrence.weekdays - day else recurrence.weekdays + day))) }, label = { Text(label) })
                }
            }
            Text("Adaptive progress and review history are retained. Again keeps its short retry; other ratings use the chosen recurrence.", style = MaterialTheme.typography.bodySmall)
            RecallChoice("Notifications", listOf("Inherit", "On", "Off"), when(draft.notifications) { null -> 0; true -> 1; false -> 2 }) { update(draft.copy(notifications = when(it) { 1 -> true; 2 -> false; else -> null })) }
            SwitchRow("Inherit reminder time", draft.reminderMinute == null) {
                if (!it) time = String.format(java.util.Locale.ROOT, "%02d:%02d", preferences.reminderHour, preferences.reminderMinute)
                update(draft.copy(reminderMinute = if(it) null else preferences.reminderHour * 60 + preferences.reminderMinute))
            }
            if (draft.reminderMinute != null) OutlinedTextField(time, { value ->
                time = value
                val match = Regex("([0-9]{2}):([0-9]{2})").matchEntire(value)
                val hour = match?.groupValues?.get(1)?.toIntOrNull(); val minute = match?.groupValues?.get(2)?.toIntOrNull()
                if (hour != null && minute != null && hour in 0..23 && minute in 0..59) update(draft.copy(reminderMinute = hour * 60 + minute))
            }, label = { Text("Reminder time (HH:mm)") }, singleLine = true, isError = !timeValid)
            Text("Quiet hours and Android permission apply. Reminders are grouped into at most 4 digests daily, at least 30 minutes apart. Items becoming due after today’s reminder time wait for the next daily slot; the review queue is available as soon as they are due. Android may delay background delivery.", style = MaterialTheme.typography.bodySmall)
            draft.snoozedUntil?.let { Text("Snoozed until ${date(it)}") }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton({ update(draft.copy(snoozedUntil = System.currentTimeMillis() + 24 * 60 * 60_000L)) }) { Text("Snooze 1 day") }
                TextButton({ update(draft.copy(snoozedUntil = null)) }) { Text("Clear snooze") }
            }
            if (!valid) Text("Choose at least one weekday and valid settings.", color = MaterialTheme.colorScheme.error)
            if (original != null) TextButton({ reset(original, dismiss) }) { Text("Reset to inherited settings") }
        }
    }, confirmButton = { TextButton({ save(draft, original, dismiss) }, enabled = valid) { Text("Save") } }, dismissButton = { TextButton(dismiss) { Text("Cancel") } })
}
@OptIn(ExperimentalLayoutApi::class)
@Composable private fun RecallChoice(title: String, labels: List<String>, selected: Int, choose: (Int) -> Unit) {
    Text(title, style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { labels.forEachIndexed { index, label -> FilterChip(selected == index, { choose(index) }, label = { Text(label) }, modifier = Modifier.semantics { contentDescription = "$title: $label" }) } }
}
