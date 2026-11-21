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

@Composable fun HistoryScreen(state: AppState, open: (String) -> Unit) {
    var activeOnly by rememberSaveable { mutableStateOf(false) }
    val attempts = state.library.attempts.filter { !activeOnly || it.finishedAt == null }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { PageTitle("Your progress", "Every attempt is part of learning.") }
        item { FilterChip(activeOnly, { activeOnly = !activeOnly }, label = { Text("Unfinished only") }) }
        if (attempts.isEmpty()) item { EmptyState("Your next step starts here", "Quiz attempts and answer reviews will appear here.") }
        items(attempts, key = { it.id }) { a ->
            ElevatedCard(onClick = { open("attempt/${a.id}") }, modifier = Modifier.fillMaxWidth()) { Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(a.title, style = MaterialTheme.typography.titleLarge)
                Text(date(a.startedAt), style = MaterialTheme.typography.bodySmall)
                Text(if (a.finishedAt == null) "In progress · tap to resume" else Grading.result(a).let { "${points(it.earned)} / ${points(it.maximum)} points · ${"%.0f".format(it.percent)}%" })
            } }
        }
    }
}
