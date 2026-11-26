package com.studyapp.android.features.settings.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.studyapp.android.core.ui.*
import com.studyapp.android.features.app.*
import com.studyapp.engine.*

private data class RecallNode(val scope: RecallScope, val parent: RecallScope?, val title: String)

@Composable fun RecallSettingsScreen(state: AppState, vm: AppViewModel, selected: RecallScope?, open: (String) -> Unit) {
    val library = state.library
    val nodes = remember(library) { buildList {
        listOf("QUIZ" to "Quizzes", "FLASHCARD" to "Flashcards", "NOTE" to "Notes", "SHEET" to "Revision sheets", "QA" to "Q&A").forEach { (id, title) -> add(RecallNode(RecallScope(RecallScopeKind.TYPE, id), null, "$title defaults")) }
        library.subjects.forEach { add(RecallNode(RecallScope(RecallScopeKind.SUBJECT, it.id), null, it.name + if (it.archived) " (archived)" else "")) }
        library.chapters.forEach { add(RecallNode(RecallScope(RecallScopeKind.UNIT, it.id), RecallScope(RecallScopeKind.SUBJECT, it.subjectId), it.name)) }
        fun parent(subject: String, unit: String?) = if (unit == null) RecallScope(RecallScopeKind.SUBJECT, subject) else RecallScope(RecallScopeKind.UNIT, unit)
        library.quizzes.forEach { quiz ->
            val scope = RecallScope(RecallScopeKind.QUIZ, quiz.id); add(RecallNode(scope, parent(quiz.subjectId, quiz.chapterId), quiz.title))
            quiz.questions.forEachIndexed { i, q -> add(RecallNode(RecallScope(RecallScopeKind.QUESTION, q.id), scope, "${i + 1}. ${q.prompt.take(100)}")) }
        }
        library.study.decks.forEach { deck ->
            val scope = RecallScope(RecallScopeKind.DECK, deck.id); add(RecallNode(scope, parent(deck.subjectId, deck.chapterId), deck.title))
            deck.cards.forEachIndexed { i, c -> add(RecallNode(RecallScope(RecallScopeKind.CARD, c.id), scope, "${i + 1}. ${c.front.take(100)}")) }
        }
        library.study.notes.forEach { add(RecallNode(RecallScope(RecallScopeKind.NOTE, it.id), parent(it.subjectId, it.chapterId), it.title)) }
        library.study.qaBanks.forEach { bank ->
            val scope = RecallScope(RecallScopeKind.QA_BANK, bank.id); add(RecallNode(scope, parent(bank.subjectId, bank.chapterId), bank.title))
            bank.questions.forEachIndexed { i, q -> add(RecallNode(RecallScope(RecallScopeKind.QA_ITEM, q.id), scope, "${i + 1}. ${q.prompt.take(100)}")) }
        }
    } }
    val current = nodes.find { it.scope == selected }
    if (selected != null && current == null) { EmptyState("Content unavailable", "Its saved history is retained. Return to the recall list to choose another scope."); return }
    var search by rememberSaveable(selected) { mutableStateOf("") }
    var edit by rememberSaveable(selected) { mutableStateOf(false) }
    val indexed = remember(library.study.recallPolicies) { library.study.recallPolicies.associateBy { it.scope } }
    val children = nodes.filter { it.parent == selected && it.title.contains(search, true) }.sortedBy { it.title.lowercase(java.util.Locale.ROOT) }
    val own = selected?.let { indexed[it] }
    val targets = remember(library) {
        val archived = library.subjects.filter { it.archived }.map { it.id }.toSet()
        library.study.items.map { library.recallContext.target(it, it.subjectId in archived) } + library.quizzes.flatMap { quiz -> quiz.questions.map { library.recallContext.target(quiz, it.id, quiz.subjectId in archived) } }
    }
    val included = targets.count { (selected == null || selected in it.chain) && library.recallContext.resolve(it, state.preferences).included }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { PageTitle(current?.title ?: "Recall schedules", if (selected == null) "Choose defaults, a subject, a unit or content. Each level can inherit or override settings." else "Pause, recurrence and reminders are separate controls. Existing progress is retained.") }
        if (!state.preferences.revisionEnabled) item { Text("Automatic revision is paused globally in Settings. Local overrides take effect after it is resumed.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (!state.preferences.reminders) item { Text("Study reminders are off globally. Review queues still work; enable reminders and optional Android permission in Settings to receive alerts.", style = MaterialTheme.typography.bodySmall) }
        if (selected != null) item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(when { own?.paused == true -> "Paused here"; own?.included == false -> "Excluded here"; own == null -> "Inherits settings"; else -> "Custom settings here" }, style = MaterialTheme.typography.titleMedium)
                Text("Parent pauses and archived subjects always apply. Inclusion can be overridden below an exclusion. Reminder times and snoozing affect alerts, not review eligibility.", style = MaterialTheme.typography.bodySmall)
                Button({ edit = true }) { Text("Edit recall settings") }
                Text("$included items included after inheritance", style = MaterialTheme.typography.bodySmall)
                OutlinedButton({ vm.openScopeReview(selected) { open("scope-review/${selected.kind.name}/${selected.id}") } }, enabled = included > 0) { Text("Review this scope") }
            }
        }
        if (children.isNotEmpty() || search.isNotEmpty()) item { OutlinedTextField(search, { search = it }, label = { Text("Search this level") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        if (children.isEmpty() && selected == null) item { EmptyState("No study content", "Create a subject and add content to configure its recall schedule.") }
        items(children, key = { "${it.scope.kind}:${it.scope.id}" }) { node ->
            OutlinedCard(onClick = { open("recall-settings/${node.scope.kind.name}/${node.scope.id}") }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(node.title, style = MaterialTheme.typography.titleMedium)
                    val policy = indexed[node.scope]
                    Text(when { policy?.paused == true -> "Paused here"; policy?.included == false -> "Excluded here"; policy != null -> "Custom settings"; else -> "Inherited settings" }, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
    if (edit && selected != null) RecallPolicyDialog(selected, current!!.title, library.study.recallPolicies, state.preferences, { edit = false }, vm::saveRecallPolicy, vm::resetRecallPolicy)
}
