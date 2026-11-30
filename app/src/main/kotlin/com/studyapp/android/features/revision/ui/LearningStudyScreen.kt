package com.studyapp.android.features.revision.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studyapp.android.core.ui.*
import com.studyapp.android.features.app.*
import com.studyapp.engine.*
import java.time.ZoneId
import kotlin.random.Random
import kotlinx.serialization.encodeToString

@Composable fun LearningStudyScreen(kind: LearningKind, sourceId: String, scheduled: Boolean, state: AppState, vm: AppViewModel, now: Long, back: () -> Unit) {
    val all = state.library.study.items.filter { it.sourceId == sourceId && it.kind == kind }
    val schedules = state.library.study.learningStates.associateBy { it.itemId }
    val shared = LearningPlanner.queue(state.library.subjects, state.library.study.items, state.library.study.learningStates, state.library.study.learningEvents, state.library.logs, state.preferences, now, ZoneId.systemDefault(), state.library.recallContext)
    if (all.isEmpty()) { EmptyState("No study content", "Add some content to this collection first."); return }
    val eligible = if (scheduled) all.filter { item -> shared.due.any { it.itemId == item.itemId } } else all
    var order by rememberSaveable(kind, sourceId, scheduled) { mutableStateOf(Portability.json.encodeToString((if (state.preferences.shuffleCards && !scheduled) all.shuffled(Random.Default) else all).map { it.itemId })) }
    var completed by rememberSaveable(kind, sourceId, scheduled) { mutableStateOf("[]") }
    val ids = Portability.json.decodeFromString<List<String>>(order)
    val done = Portability.json.decodeFromString<List<String>>(completed)
    val current = ids.firstNotNullOfOrNull { id -> eligible.find { it.itemId == id && id !in done } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PageTitle(if (scheduled) "Spaced review" else "Free practice", "${done.size} reviewed · ${all.size} item(s)")
        when {
            scheduled && !LearningPlanner.enabled(kind, state.preferences) -> EmptyState("Scheduling is paused", "Use free practice or enable this content type in Settings.")
            scheduled && shared.remaining == 0 -> EmptyState("Daily review goal complete", "Free practice remains available without changing your schedule.")
            current == null -> {
                EmptyState("Session complete", if (scheduled) "No more items are due here right now." else "You've worked through this collection.")
                Button(back, Modifier.fillMaxWidth()) { Text("Back to collection") }
                if (!scheduled) OutlinedButton({ completed = "[]"; order = Portability.json.encodeToString(all.map { it.itemId }) }, Modifier.fillMaxWidth()) { Text("Practice again") }
            }
            else -> LearningCard(current, schedules[current.itemId], scheduled, vm) { completed = Portability.json.encodeToString(done + current.itemId) }
        }
    }
}
@Composable fun LearningCard(item: LearningSnapshot, schedule: LearningState?, scheduled: Boolean, vm: AppViewModel, onDone: () -> Unit) {
    var revealed by rememberSaveable(item.itemId, item.prompt, item.answer, schedule?.dueAt) { mutableStateOf(false) }
    var hint by rememberSaveable(item.itemId) { mutableStateOf(false) }
    var response by rememberSaveable(item.itemId, schedule?.dueAt) { mutableStateOf("") }
    val actionId = rememberSaveable(item.itemId, schedule?.dueAt) { newId() }
    val saving by vm.busy.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    val appState by vm.state.collectAsStateWithLifecycle()
    val context = appState.library.recallContext
    val target = context.target(item)
    val policy = context.resolve(target, appState.preferences)

    Text(item.title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    RichContent(item.prompt, style = MaterialTheme.typography.headlineSmall)
    item.frontAudio?.let { CardAudioPlayer(it, vm, "Play question audio") }
    if ((item.kind == LearningKind.QA || item.typed != null) && !revealed) BoundedTextField(response, { response = it }, label = { Text(if(item.typed != null) "Type your answer" else "Your recall (optional)") }, minLines = 4, maxLines = 12, modifier = Modifier.fillMaxWidth(),maxCharacters=20_000)
    if (!revealed && item.hint.isNotBlank()) {
        if (hint) RichContent("Hint: ${item.hint}") else TextButton({ hint = true }) { Text("Show hint") }
    }
    if (!revealed) Button({ focus.clearFocus(); revealed = true }, Modifier.fillMaxWidth()) { Text(if (item.kind in listOf(LearningKind.NOTE, LearningKind.SHEET)) "Read & review" else "Reveal answer") }
    else {
        HorizontalDivider()
        MarkdownContent(item.answer)
        item.backAudio?.let { CardAudioPlayer(it, vm, "Play answer audio") }
        item.typed?.let { typed ->
            if(response.isBlank()) Text("No typed response entered. Rate your recall yourself.")
            else {
                Text("Your typed response: $response")
                Text(if(typed.matches(response)) "Matches an accepted answer" else "Does not match an accepted answer")
                Text("Text comparison checks spelling and spacing, not meaning. You choose the recall rating.", style = MaterialTheme.typography.bodySmall)
            }
        }
        if (item.kind == LearningKind.QA) {
            if (response.isNotBlank()) RichContent("Your recall: $response", style = MaterialTheme.typography.bodyMedium)
            val feedback = remember(response, item.keywords) { RecallGuidance.evaluate(response, item.keywords) }
            if (feedback.available) {
                Text("Keyword guidance · ${feedback.coverage}% coverage", style = MaterialTheme.typography.titleMedium)
                Text("Matched: " + feedback.matched.joinToString(", ").ifBlank { "None" })
                Text("Missing: " + feedback.missing.joinToString(", ").ifBlank { "None" })
                Text("This checks words and phrases, not meaning. Use your judgment when rating.", style = MaterialTheme.typography.bodySmall)
            }
        }
        Text("How well did you remember?", style = MaterialTheme.typography.titleMedium)
        Rating.entries.forEach { rating ->
            val next = if (scheduled && schedule != null) LearningScheduler.rate(schedule, rating, System.currentTimeMillis()) else null
            OutlinedButton({ vm.review(item, rating, response, scheduled, schedule?.dueAt, actionId, onDone) }, Modifier.fillMaxWidth(), enabled = !saving) {
                Text(rating.name.lowercase().replaceFirstChar { it.uppercase() } + (next?.let {
                    if (policy.recurrence.mode != RecallMode.ADAPTIVE && rating != Rating.AGAIN) " · " + date(context.due(target, it.dueAt, it.lastReviewedAt, appState.preferences, ZoneId.systemDefault()))
                    else " · ${if (rating == Rating.AGAIN) "10 minutes" else "${it.intervalDays} day(s)"}"
                } ?: " · practice"))
            }
        }
    }
}
