package com.studyapp.android.features.study.ui

import androidx.compose.foundation.layout.*
import androidx.activity.compose.BackHandler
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studyapp.android.core.ui.*
import com.studyapp.android.features.app.*
import com.studyapp.engine.*
import java.time.Instant
import java.time.ZoneId

@Composable fun TodayScreen(state: AppState, vm: AppViewModel, now: Long, open: (String) -> Unit) {
    val zone = ZoneId.systemDefault(); val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val sessions = state.library.study.sessions
    val focus = SessionEngine.today(sessions, zone, now) / 60_000
    val active = sessions.firstOrNull { it.finishedAt == null }
    val plan = state.library.study.plans.find { it.date == today.toString() }
    var start by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { PageTitle("Today", today.toString()) }
        item { Text("$focus / ${state.preferences.dailyFocusMinutes} minutes focused", style = MaterialTheme.typography.titleMedium) }
        item { LinearProgressIndicator(progress = { (focus.toFloat() / state.preferences.dailyFocusMinutes).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth()) }
        if (active != null) item { ElevatedCard(onClick = { open("session/${active.id}") }, modifier = Modifier.fillMaxWidth()) { Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (active.kind == SessionKind.FOCUS) "Your study session" else "Your break", style = MaterialTheme.typography.titleLarge)
            Text(active.goal.ifBlank { active.subjectName })
            Text(if (active.runningSince == null) "Paused · ${seconds(SessionEngine.elapsed(active, now))}" else "Running · ${seconds(SessionEngine.elapsed(active, now))}")
            Text("Open timer", color = MaterialTheme.colorScheme.primary)
        } } }
        else item { Button({ start = true }, Modifier.fillMaxWidth()) { Text("Start study session") } }
        item { Text("Your plan", style = MaterialTheme.typography.titleLarge) }
        item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { OutlinedButton({ open("plan/$today") }) { Text("Today's plan") }; OutlinedButton({ open("plan/${today.plusDays(1)}") }) { Text("Plan tomorrow") } } }
        if (plan == null || plan.tasks.isEmpty()) item { Text("Choose a few clear tasks for the day.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        else items(plan.tasks.take(5), key = { it.id }) { task -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Checkbox(task.done, modifier = Modifier.semantics { contentDescription = "Mark ${task.title} complete" }, onCheckedChange = { done -> vm.task { vm.learning.updatePlan(plan.date) { p -> p.copy(tasks = p.tasks.map { if (it.id == task.id) it.copy(done = done) else it }) } } })
            Column(Modifier.weight(1f).padding(top = 10.dp)) { Text(task.title); Text("${task.minutes} min · ${task.subjectName}", style = MaterialTheme.typography.bodySmall) }
        } }
        item { Text("Recent sessions", style = MaterialTheme.typography.titleLarge) }
        if (sessions.none { it.finishedAt != null }) item { Text("Completed focus sessions and reflections will appear here.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(sessions.filter { it.finishedAt != null }.take(5), key = { it.id }) { session ->
            OutlinedCard(onClick = { open("session/${session.id}") }, modifier = Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(session.goal.ifBlank { session.subjectName }, style = MaterialTheme.typography.titleMedium)
                Text("${if (session.kind == SessionKind.FOCUS) "Focus" else "Break"} · ${seconds(SessionEngine.elapsed(session, now))} · ${date(session.startedAt)}", style = MaterialTheme.typography.bodySmall)
                session.reflection?.nextStep?.takeIf { it.isNotBlank() }?.let { Text("Next: $it", maxLines = 2) }
            } }
        }
    }
    if (start) StartSessionDialog(state, { start = false }) { subject, goal, minutes, kind -> vm.startStudy(subject, goal, minutes, kind) { start = false; open("session/$it") } }
}
@Composable private fun StartSessionDialog(state: AppState, dismiss: () -> Unit, start: (String?, String, Int, SessionKind) -> Unit) {
    var subject by rememberSaveable { mutableStateOf<String?>(null) }; var goal by rememberSaveable { mutableStateOf("") }
    var minutes by rememberSaveable { mutableStateOf(state.preferences.focusMinutes.toString()) }
    var kind by remember { mutableStateOf(SessionKind.FOCUS) }; var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(onDismissRequest = dismiss, title = { Text("Start a session") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { SessionKind.entries.forEach { k -> FilterChip(kind == k, { kind = k; minutes = (if (k == SessionKind.FOCUS) state.preferences.focusMinutes else state.preferences.breakMinutes).toString() }, label = { Text(if (k == SessionKind.FOCUS) "Focus" else "Break") }) } }
            SubjectPicker(state.library.subjects, subject) { subject = it }
            BoundedTextField(goal, { goal = it }, label = { Text("Session goal (optional)") }, modifier = Modifier.fillMaxWidth(),maxCharacters=1000)
            NumberField("Minutes (0 = stopwatch, up to 480)", minutes, { minutes = it })
            Text("Pause when you stop studying. Time continues while the app is in the background and survives a restart.", style = MaterialTheme.typography.bodySmall)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = { TextButton({ val n = minutes.toIntOrNull(); if (n == null || n !in 0..480) error = "Enter 0–480 minutes" else start(subject, goal, n, kind) }) { Text("Start") } }, dismissButton = { TextButton(dismiss) { Text("Cancel") } })
}
@OptIn(ExperimentalLayoutApi::class)
@Composable fun SessionScreen(id: String, state: AppState, vm: AppViewModel, now: Long, open: (String) -> Unit, back: () -> Unit) {
    val session = state.library.study.sessions.find { it.id == id } ?: run { EmptyState("Session unavailable", "Return to Today to start a timer."); return }
    val elapsed = SessionEngine.elapsed(SessionEngine.tick(session, now), now)
    var confirm by remember { mutableStateOf(false) }
    var worked by rememberSaveable(id) { mutableStateOf(session.reflection?.worked ?: "") }
    var difficult by rememberSaveable(id) { mutableStateOf(session.reflection?.difficult ?: "") }
    var next by rememberSaveable(id) { mutableStateOf(session.reflection?.nextStep ?: "") }
    var feeling by rememberSaveable(id) { mutableIntStateOf(session.reflection?.feeling ?: 3) }
    val saving by vm.busy.collectAsStateWithLifecycle()
    val baseline = session.reflection ?: Reflection()
    val dirty = worked != baseline.worked || difficult != baseline.difficult || next != baseline.nextStep || feeling != baseline.feeling
    var discard by rememberSaveable(id) { mutableStateOf(false) }
    BackHandler(session.finishedAt != null && dirty && !saving) { discard = true }
    if (discard) ConfirmDialog("Discard reflection changes?", "Save your reflection to keep these changes.", { discard = false }, back)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PageTitle(if (session.finishedAt != null) "Session complete" else if (session.kind == SessionKind.FOCUS) "Time to focus" else "Take a break", session.subjectName)
        if (session.goal.isNotBlank()) Text(session.goal, style = MaterialTheme.typography.titleLarge)
        Text(if (session.targetMinutes > 0 && session.finishedAt == null) seconds(session.targetMinutes * 60_000L - elapsed) else seconds(elapsed), style = MaterialTheme.typography.displayMedium)
        Text(if (session.finishedAt != null) "${if (session.kind == SessionKind.FOCUS) "Focus" else "Break"} time recorded" else if (session.runningSince == null) "Paused" else "Running", color = MaterialTheme.colorScheme.primary)
        if (session.finishedAt == null) {
            Button({ vm.session(id) { current, time -> if (current.runningSince == null) SessionEngine.resume(current, time) else SessionEngine.pause(current, time) } }, Modifier.fillMaxWidth(), enabled = !saving) { Text(if (session.runningSince == null) "Resume" else "Pause") }
            OutlinedButton({ confirm = true }, Modifier.fillMaxWidth()) { Text("Finish session") }
            Text("You can leave this screen and return from Today. Pauses are excluded from focus totals.", style = MaterialTheme.typography.bodySmall)
        } else {
            if (state.preferences.reflections || session.reflection != null) {
                HorizontalDivider(); Text("A moment to reflect", style = MaterialTheme.typography.titleLarge)
                BoundedTextField(worked, { worked = it }, label = { Text("What worked?") }, minLines = 2, modifier = Modifier.fillMaxWidth(),maxCharacters=4000)
                BoundedTextField(difficult, { difficult = it }, label = { Text("What was difficult?") }, minLines = 2, modifier = Modifier.fillMaxWidth(),maxCharacters=4000)
                BoundedTextField(next, { next = it }, label = { Text("Next step") }, minLines = 2, modifier = Modifier.fillMaxWidth(),maxCharacters=4000)
                Text("How did it feel? $feeling / 5")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { (1..5).forEach { value -> FilterChip(feeling == value, { feeling = value }, label = { Text("$value") }) } }
                val nextDate = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate().plusDays(1).toString()
                OutlinedButton({ vm.reflectAndPlan(id, Reflection(worked, difficult, next, feeling), nextDate) { open("plan/$nextDate") } }, Modifier.fillMaxWidth(), enabled = !saving && next.isNotBlank() && next.length <= 500) { Text("Save & plan next step") }
                if (next.length > 500) Text("Shorten the next step to 500 characters to add it as a plan task.", style = MaterialTheme.typography.bodySmall)
                Button({ vm.task("Reflection saved") { vm.learning.reflect(id, Reflection(worked, difficult, next, feeling), System.currentTimeMillis()) } }, Modifier.fillMaxWidth(), enabled = !saving) { Text("Save reflection") }
            }
            val tomorrow = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate().plusDays(1)
            OutlinedButton({ open("plan/$tomorrow") }, Modifier.fillMaxWidth()) { Text("Plan the next day") }
            if (session.kind == SessionKind.FOCUS && state.library.study.sessions.none { it.finishedAt == null }) TextButton({ vm.startStudy(null, "Break", state.preferences.breakMinutes, SessionKind.BREAK) { open("session/$it") } }) { Text("Start a ${state.preferences.breakMinutes}-minute break") }
        }
    }
    if (confirm) ConfirmDialog("Finish this session?", "Elapsed study time will be saved. You can add a reflection afterwards.", { confirm = false }) { vm.session(id) { s,t -> SessionEngine.finish(s,t) } }
}
