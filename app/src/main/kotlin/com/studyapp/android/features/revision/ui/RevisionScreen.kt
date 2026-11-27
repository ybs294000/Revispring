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

@Composable fun RevisionScreen(state: AppState, vm: AppViewModel, now: Long, scope: RecallScope? = null) {
    val activeSubjects = state.library.subjects.filter { !it.archived }.map { it.id }.toSet()
    val quizzes = state.library.quizzes.filter { it.subjectId in activeSubjects }.associateBy { it.id }
    val plan = RevisionPlanner.plan(state.library.subjects, state.library.quizzes, state.library.reviews, state.library.logs, state.preferences, now, ZoneId.systemDefault(), state.library.recallContext, scope)
    val learning = LearningPlanner.queue(state.library.subjects, state.library.study.items, state.library.study.learningStates, state.library.study.learningEvents, state.library.logs, state.preferences, now, ZoneId.systemDefault(), state.library.recallContext, scope)
    val reviewed = learning.reviewedToday
    val remaining = learning.remaining
    val queue = plan.due
    val review = queue.firstOrNull()
    val contentReview = learning.due.firstOrNull()
    val contentItem = contentReview?.let { r -> state.library.study.items.find { it.itemId == r.itemId } }
    val preferContent = contentReview != null && (review == null || contentReview.dueAt <= review.dueAt)
    val question = review?.let { r -> quizzes[r.quizId]?.questions?.find { it.id == r.questionId } }
    var revealed by rememberSaveable(review?.questionId, review?.dueAt, question) { mutableStateOf(false) }
    val actionId = rememberSaveable(review?.questionId, review?.dueAt, question) { newId() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PageTitle(if (scope == null) "A little revision" else "Review this scope", "$reviewed reviewed today · ${queue.size + learning.due.size} due")
        when {
            !state.preferences.revisionEnabled -> EmptyState("Revision is paused", "Enable revision in Settings to use the due queue.")
            remaining == 0 -> EmptyState("Daily review goal complete", "Your next session will be ready tomorrow. You can change the daily limit in Settings.")
            preferContent && contentItem != null -> LearningCard(contentItem, contentReview, true, vm) {}
            review == null || question == null -> {
                EmptyState("You're up to date", "Complete a quiz or add its questions to the revision queue.")
                plan.nextDue?.let { Text("Next review: ${date(it)}") }
            }
            else -> {
                Text(quizzes[review.quizId]?.title ?: "Quiz", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                question.context?.let {Text(it.title,style=MaterialTheme.typography.titleMedium);RichContent(it.text)}
                RichContent(question.prompt, style = MaterialTheme.typography.headlineSmall)
                question.options.forEach { option -> OutlinedCard(Modifier.fillMaxWidth()) { RichContent(option.text, Modifier.padding(16.dp)) } }
                if (!revealed) Button({ revealed = true }, Modifier.fillMaxWidth()) { Text("Reveal answer") }
                else {
                    RichContent((if(question.type==QuestionType.DESCRIPTIVE)"Model answer: " else "Correct: ") + QuestionText.correct(question), style = MaterialTheme.typography.titleMedium)
                    if (question.explanation.isNotBlank()) RichContent(question.explanation)
                    Text("How well did you remember?", style = MaterialTheme.typography.titleMedium)
                    Rating.entries.forEach { rating ->
                        val next = RevisionScheduler.review(review, rating, now)
                        OutlinedButton(onClick = { vm.task { vm.repository.rate(review.questionId, rating, System.currentTimeMillis(), state.preferences.dailyReviewLimit, preferences = vm.state.value.preferences, expected = review, expectedQuestion = question, actionId = actionId) } }, modifier = Modifier.fillMaxWidth()) {
                            val context = state.library.recallContext
                            val target = context.target(quizzes.getValue(review.quizId), question.id)
                            val recurrence = context.resolve(target, state.preferences).recurrence
                            val timing = if (recurrence.mode != RecallMode.ADAPTIVE && rating != Rating.AGAIN) date(context.due(target, next.dueAt, next.lastReviewedAt, state.preferences, ZoneId.systemDefault())) else if (rating == Rating.AGAIN) "10 minutes" else "${next.intervalDays} day(s)"
                            Text("${rating.name.lowercase().replaceFirstChar { it.uppercase() }} · $timing")
                        }
                    }
                }
            }
        }
    }
}
