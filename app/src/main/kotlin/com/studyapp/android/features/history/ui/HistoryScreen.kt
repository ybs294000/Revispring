package com.studyapp.android.features.history.ui

import com.studyapp.android.features.app.*
import com.studyapp.android.core.ui.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.studyapp.engine.*
import java.time.Instant
import java.time.ZoneId

@OptIn(ExperimentalLayoutApi::class)
@Composable fun HistoryScreen(state: AppState, open: (String) -> Unit) {
    var category by rememberSaveable { mutableStateOf("Quizzes") }
    var activeOnly by rememberSaveable { mutableStateOf(false) }
    val attempts = state.library.attempts.filter { !activeOnly || it.finishedAt == null }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { PageTitle("Your progress", "Every session is part of learning.") }
        item { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("Quizzes", "Reviews", "Sessions").forEach { label -> FilterChip(category == label, { category = label }, label = { Text(label) }) } } }
        when (category) {
            "Quizzes" -> {
                item { FilterChip(activeOnly, { activeOnly = !activeOnly }, label = { Text("Unfinished only") }) }
                if (attempts.isEmpty()) item { EmptyState("Your next step starts here", "Quiz attempts and answer reviews will appear here.") }
                items(attempts, key = { it.id }) { a -> ElevatedCard(onClick = { open("attempt/${a.id}") }, modifier = Modifier.fillMaxWidth()) { Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(a.title, style = MaterialTheme.typography.titleLarge); Text(date(a.startedAt), style = MaterialTheme.typography.bodySmall)
                    Text(if (a.finishedAt == null) "In progress · tap to resume" else AssessmentHistory.result(a,state.library.workspace.assessments).let { "${points(it.earned)} / ${points(it.maximum)} points · ${"%.0f".format(it.percent)}%"+(if(it.pending>0)" · ${it.pending} pending self-assessment" else if(it.selfAssessed>0)" · includes self-assessment" else "") })
                } } }
            }
            "Reviews" -> {
                val events = state.library.study.learningEvents.sortedByDescending { it.at }
                if (events.isEmpty()) item { EmptyState("A record of your recall", "Flashcard, note, sheet and Q&A reviews will appear here.") }
                items(events, key = { it.id }) { e -> ElevatedCard(onClick = { open("review-event/${e.id}") }, modifier = Modifier.fillMaxWidth()) { Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(e.snapshot.title, style = MaterialTheme.typography.titleLarge)
                    Text(e.snapshot.prompt, maxLines = 2)
                    Text("${e.rating.name.lowercase()} · ${if (e.scheduled) "Scheduled" else "Practice / reading"} · ${date(e.at)}", style = MaterialTheme.typography.bodySmall)
                } } }
            }
            else -> {
                val sessions = state.library.study.sessions.sortedByDescending { it.startedAt }
                if (sessions.isEmpty()) item { EmptyState("Make space for focused time", "Start a focus session from Today.") }
                items(sessions, key = { it.id }) { s -> ElevatedCard(onClick = { open("session/${s.id}") }, modifier = Modifier.fillMaxWidth()) { Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(s.goal.ifBlank { s.subjectName }, style = MaterialTheme.typography.titleLarge)
                    Text("${s.kind.name.lowercase()} · " + if (s.finishedAt == null) "In progress" else seconds(SessionEngine.elapsed(s, s.finishedAt ?: s.startedAt)))
                    Text(date(s.startedAt), style = MaterialTheme.typography.bodySmall)
                } } }
            }
        }
    }
}
@Composable fun ReviewEventScreen(id: String, state: AppState, vm: AppViewModel) {
    val event = state.library.study.learningEvents.find { it.id == id } ?: run { EmptyState("Review unavailable", "Return to History."); return }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PageTitle("Review snapshot", event.snapshot.title)
        Text(date(event.at), style = MaterialTheme.typography.bodySmall)
        RichContent(event.snapshot.prompt, style = MaterialTheme.typography.headlineSmall)
        event.snapshot.frontAudio?.let { com.studyapp.android.features.revision.ui.CardAudioPlayer(it, vm, "Play original question audio") }
        MarkdownContent(event.snapshot.answer)
        event.snapshot.backAudio?.let { com.studyapp.android.features.revision.ui.CardAudioPlayer(it, vm, "Play original answer audio") }
        if (event.response.isNotBlank()) { HorizontalDivider(); Text("Your recall", style = MaterialTheme.typography.titleMedium); RichContent(event.response) }
        event.snapshot.typed?.let { typed -> Text(if(event.response.isBlank()) "No typed response entered" else if(typed.matches(event.response)) "Typed response matched an accepted answer at review time" else "Typed response did not match an accepted answer at review time") }
        Text("Self-rating: ${event.rating.name.lowercase()}", style = MaterialTheme.typography.titleMedium)
        Text(if (event.scheduled) "This review scheduled the next due date for ${date(event.nextDueAt!!)}." else "Free practice / reading; the revision schedule was not changed.")
        Text("This is the content saved at review time. Editing or deleting the source does not rewrite this record.", style = MaterialTheme.typography.bodySmall)
    }
}
