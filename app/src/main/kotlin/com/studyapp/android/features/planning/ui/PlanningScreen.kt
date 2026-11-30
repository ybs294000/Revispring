package com.studyapp.android.features.planning.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.studyapp.android.core.ui.*
import com.studyapp.android.features.app.*
import com.studyapp.engine.*
import java.time.*

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable fun PlanningScreen(dateText: String, state: AppState, vm: AppViewModel, open: (String) -> Unit) {
    val day = runCatching { LocalDate.parse(dateText) }.getOrNull() ?: run { EmptyState("Invalid date", "Return to Today to choose a day."); return }
    val plan = state.library.study.plans.find { it.date == dateText } ?: DailyPlan(dateText)
    var editing by remember { mutableStateOf<PlanTask?>(null) }; var creating by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf<PlanTask?>(null) }; var note by remember { mutableStateOf(false) }; var pickDate by remember { mutableStateOf(false) }
    var suggestions by remember { mutableStateOf<List<PlanSuggestion>?>(null) }
    val previous = state.library.study.plans.find { it.date == day.minusDays(1).toString() }
    fun suggest() {
        val remaining = (state.preferences.dailyFocusMinutes - plan.tasks.sumOf { it.minutes }).coerceAtLeast(0)
        if (remaining == 0) { vm.message.value = "This plan already meets your daily focus target"; return }
        suggestions = PlanningEngine.suggestions(day, ZoneId.systemDefault(), state.library.subjects, state.library.quizzes,
            if (state.preferences.revisionEnabled && state.preferences.quizRevision) state.library.reviews else emptyList(),
            state.library.study.items.filter { LearningPlanner.enabled(it.kind, state.preferences) }, state.library.study.learningStates, previous, remaining)
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { PageTitle("Your study plan", "$dateText · ${plan.tasks.count { it.done }} / ${plan.tasks.size} tasks complete · ${plan.tasks.sumOf { it.minutes }} minutes planned") }
        item { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton({ open("plan/${day.minusDays(1)}") }) { Text("Previous day") }; OutlinedButton({ pickDate = true }) { Text("Choose date") }; TextButton({ open("plan/${day.plusDays(1)}") }) { Text("Next day") }
        } }
        item { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button({ creating = true }) { Text("Add task") }; OutlinedButton({ suggest() }) { Text("Suggest a plan") }; TextButton({ note = true }) { Text("Day note") } } }
        if (plan.note.isNotBlank()) item { Text(plan.note, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (plan.tasks.isEmpty()) item { EmptyState("Give tomorrow a clear start", "Add a few achievable tasks or use suggestions from due reviews and unfinished work.") }
        items(plan.tasks, key = { it.id }) { task -> OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Checkbox(task.done, modifier = Modifier.semantics { contentDescription = "Mark ${task.title} complete" }, onCheckedChange = { done -> vm.task { vm.learning.updatePlan(dateText) { p -> p.copy(tasks = p.tasks.map { if (it.id == task.id) it.copy(done = done) else it }) } } })
                Column(Modifier.weight(1f)) { Text(task.title, style = MaterialTheme.typography.titleMedium); Text("${task.minutes} min · ${task.subjectName}", style = MaterialTheme.typography.bodySmall) }
            }
            Row { TextButton({ editing = task }) { Text("Edit") }; TextButton({ remove = task }) { Text("Delete") } }
        } } }
        previous?.note?.takeIf { it.isNotBlank() }?.let { text -> item { HorizontalDivider(); Text("Previous day's note", style = MaterialTheme.typography.titleMedium); Text(text) } }
        val reflection = state.library.study.sessions.firstOrNull { !it.reflection?.nextStep.isNullOrBlank() }
        reflection?.reflection?.nextStep?.let { text -> item { HorizontalDivider(); Text("Recent next step", style = MaterialTheme.typography.titleMedium); Text(text) } }
    }
    if (creating || editing != null) TaskEditor(editing, state, { creating = false; editing = null }) { task -> vm.task("Plan saved") { vm.learning.updatePlan(dateText) { old -> old.copy(tasks = if (old.tasks.any { it.id == task.id }) old.tasks.map { if (it.id == task.id) task else it } else old.tasks + task) } } }
    remove?.let { task -> ConfirmDialog("Delete task?", "This changes only the plan for $dateText.", { remove = null }) { vm.task { vm.learning.updatePlan(dateText) { old -> old.copy(tasks = old.tasks.filter { it.id != task.id }) } } } }
    if (note) TextBodyDialog("Day note", plan.note, { note = false }) { text -> vm.task("Day note saved") { vm.learning.updatePlan(dateText) { it.copy(note = text) } } }
    suggestions?.let { list -> AlertDialog(onDismissRequest = { suggestions = null }, title = { Text("Suggested tasks") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (list.isEmpty()) Text("No due reviews or unfinished tasks found. Add your own task.")
            list.forEach { Text("${it.title} · ${it.subjectName} · ${it.minutes} min") }
            Text("Suggestions stay editable. They are added only when you choose Add.", style = MaterialTheme.typography.bodySmall)
        }
    }, confirmButton = { TextButton({ vm.task("Suggestions added") { vm.learning.updatePlan(dateText) { old -> old.copy(tasks = old.tasks + list.filter { suggestion -> old.tasks.none { it.title == suggestion.title && it.subjectId == suggestion.subjectId } }.map { PlanTask(title = it.title, subjectId = it.subjectId, subjectName = it.subjectName, minutes = it.minutes) }) } }; suggestions = null }, enabled = list.isNotEmpty()) { Text("Add") } }, dismissButton = { TextButton({ suggestions = null }) { Text("Cancel") } }) }
    if (pickDate) {
        val picker = rememberDatePickerState(initialSelectedDateMillis = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), yearRange = maxOf(1, day.year - 100)..minOf(9999, day.year + 100))
        DatePickerDialog(onDismissRequest = { pickDate = false }, confirmButton = { TextButton({ picker.selectedDateMillis?.let { millis -> pickDate = false; open("plan/${Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()}") } }) { Text("Choose") } }, dismissButton = { TextButton({ pickDate = false }) { Text("Cancel") } }) { DatePicker(picker) }
    }
}
@Composable private fun TaskEditor(original: PlanTask?, state: AppState, dismiss: () -> Unit, save: (PlanTask) -> Unit) {
    var title by rememberSaveable { mutableStateOf(original?.title ?: "") }; var minutes by rememberSaveable { mutableStateOf((original?.minutes ?: state.preferences.focusMinutes).toString()) }
    var subject by rememberSaveable { mutableStateOf(original?.subjectId) }; var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(onDismissRequest = dismiss, title = { Text(if (original == null) "New plan task" else "Edit plan task") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            BoundedTextField(title, { title = it }, label = { Text("Task") }, modifier = Modifier.fillMaxWidth(),maxCharacters=500)
            SubjectPicker(state.library.subjects, subject) { subject = it }
            NumberField("Planned minutes (1–480)", minutes, { minutes = it })
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = { TextButton({ runCatching {
        PlanTask(original?.id ?: newId(), title.trim(), subject, state.library.subjects.find { it.id == subject }?.name ?: original?.subjectName ?: "General study", minutes.toInt(), original?.done ?: false).also { it.validate() }
    }.onSuccess { save(it); dismiss() }.onFailure { error = it.message ?: "Check the task and minutes" } }) { Text("Save") } }, dismissButton = { TextButton(dismiss) { Text("Cancel") } })
}
@Composable private fun TextBodyDialog(title: String, initial: String, dismiss: () -> Unit, save: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(onDismissRequest = dismiss, title = { Text(title) }, text = { BoundedTextField(text, { text = it }, minLines = 5, maxLines = 12, modifier = Modifier.fillMaxWidth(),maxCharacters=8000) }, confirmButton = { TextButton({ save(text); dismiss() }) { Text("Save") } }, dismissButton = { TextButton(dismiss) { Text("Cancel") } })
}
