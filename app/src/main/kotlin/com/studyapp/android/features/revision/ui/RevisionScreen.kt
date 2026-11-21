package com.studyapp.android.features.revision.ui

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

@Composable fun RevisionScreen(state: AppState, vm: AppViewModel, now: Long) {
    val activeSubjects = state.library.subjects.filter { !it.archived }.map { it.id }.toSet()
    val quizzes = state.library.quizzes.filter { it.subjectId in activeSubjects }.associateBy { it.id }
    val plan = RevisionPlanner.plan(state.library.subjects, state.library.quizzes, state.library.reviews, state.library.logs, state.preferences, now, ZoneId.systemDefault())
    val reviewed = plan.reviewedToday
    val remaining = plan.remaining
    val queue = plan.due
    val review = queue.firstOrNull()
    val question = review?.let { r -> quizzes[r.quizId]?.questions?.find { it.id == r.questionId } }
    var revealed by rememberSaveable(review?.questionId, review?.dueAt) { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PageTitle("A little revision", "$reviewed reviewed today · ${queue.size} due")
        when {
            !state.preferences.revisionEnabled -> EmptyState("Revision is paused", "Enable revision in Settings to use the due queue.")
            remaining == 0 -> EmptyState("Daily review goal complete", "Your next session will be ready tomorrow. You can change the daily limit in Settings.")
            review == null || question == null -> {
                EmptyState("You're up to date", "Complete a quiz or add its questions to the revision queue.")
                plan.nextDue?.let { Text("Next review: ${date(it)}") }
            }
            else -> {
                Text(quizzes[review.quizId]?.title ?: "Quiz", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text(question.prompt, style = MaterialTheme.typography.headlineSmall)
                question.options.forEach { option -> OutlinedCard(Modifier.fillMaxWidth()) { Text(option.text, Modifier.padding(16.dp)) } }
                if (!revealed) Button({ revealed = true }, Modifier.fillMaxWidth()) { Text("Reveal answer") }
                else {
                    Text("Correct: " + question.options.filter { it.id in question.correctIds }.joinToString("; ") { it.text }, style = MaterialTheme.typography.titleMedium)
                    if (question.explanation.isNotBlank()) Text(question.explanation)
                    Text("How well did you remember?", style = MaterialTheme.typography.titleMedium)
                    Rating.entries.forEach { rating ->
                        val next = RevisionScheduler.review(review, rating, now)
                        OutlinedButton(onClick = { vm.task { vm.repository.rate(review.questionId, rating, System.currentTimeMillis(), state.preferences.dailyReviewLimit) } }, modifier = Modifier.fillMaxWidth()) {
                            Text("${rating.name.lowercase().replaceFirstChar { it.uppercase() }} · ${if (rating == Rating.AGAIN) "10 minutes" else "${next.intervalDays} day(s)"}")
                        }
                    }
                }
            }
        }
    }
}
