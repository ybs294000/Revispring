package com.studyapp.android.features.analytics.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.studyapp.android.core.ui.StudySlider
import com.studyapp.android.core.ui.PageTitle
import com.studyapp.android.data.asPack
import com.studyapp.android.features.app.AppState
import com.studyapp.engine.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.ZoneId
import java.util.Locale

@Composable fun AnalyticsScreen(state: AppState, now: Long) {
    var report by remember { mutableStateOf<LearningReport?>(null) }
    var error by remember { mutableStateOf(false) }
    // Refresh on data/preference changes, not on every one-second timer tick.
    val minute=now/60000
    LaunchedEffect(state.library,state.preferences,minute) {
        error=false
        try { report=withContext(Dispatchers.Default) { LearningAnalytics.report(state.library.asPack(),state.preferences,now,ZoneId.systemDefault()) } }
        catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (_: Exception) { error=true }
    }
    val value=report
    if (value==null) { Column(Modifier.padding(20.dp)) { PageTitle("Learning insights");if (error) Text("Could not calculate insights. Your saved data has not been changed.") else CircularProgressIndicator() };return }
    var selected by rememberSaveable { mutableIntStateOf(value.days.lastIndex) }
    val day=value.days[selected.coerceIn(value.days.indices)]
    val accent=MaterialTheme.colorScheme.primary
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        item { PageTitle("Learning insights","Your local practice history. No tracking service or AI is involved.") }
        item { Text("Last 90 days",style=MaterialTheme.typography.titleLarge)
            Text("${value.days.sumOf { it.answered }} quiz answers · ${value.days.sumOf { it.reviews }} self-rated reviews")
            if(value.days.sumOf {it.written}>0)Text("${value.days.sumOf {it.written}} written responses · ${value.days.sumOf {it.pendingWritten}} awaiting self-assessment")
            Text("${"%.1f".format(Locale.ROOT,value.days.sumOf { it.focusMillis }/3600000.0)} focus hours · ${value.currentStreak}-day current streak · ${value.longestStreak}-day best in this window")
        }
        value.trend?.let {trend->item {TrendCard(trend)}}
        item {
            Text("Study calendar",style=MaterialTheme.typography.titleLarge)
            Text("Darker cells mean more recorded activity. Select a day below for exact counts.",style=MaterialTheme.typography.bodySmall)
            Canvas(Modifier.fillMaxWidth().height(170.dp).padding(vertical=8.dp).semantics { contentDescription="90-day study activity calendar. Exact daily values are available using the day selector below." }) {
                val columns=13;val cellW=size.width/columns;val cellH=size.height/7
                val strength=value.days.map { it.answered+it.skipped+it.reviews+it.written+(it.focusMillis/1500000).toInt() }
                val max=strength.maxOrNull()?.coerceAtLeast(1) ?: 1
                value.days.forEachIndexed { index,_ ->
                    drawRect(accent.copy(alpha=if (strength[index]==0) .08f else .25f+.75f*strength[index]/max),Offset(index/7*cellW,index%7*cellH),Size((cellW-3.dp.toPx()).coerceAtLeast(1f),(cellH-3.dp.toPx()).coerceAtLeast(1f)))
                }
            }
            Text("Selected day: ${day.date}",style=MaterialTheme.typography.titleMedium)
            StudySlider(selected.toFloat(),{ selected=it.toInt() },valueRange=0f..value.days.lastIndex.toFloat(),steps=value.days.size-2,modifier=Modifier.semantics { contentDescription="Select study day" })
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ selected=(selected-1).coerceAtLeast(0) },enabled=selected>0) { Text("Previous day") }
                OutlinedButton({ selected=(selected+1).coerceAtMost(value.days.lastIndex) },enabled=selected<value.days.lastIndex) { Text("Next day") }
            }
            Text("${day.answered} answered · ${day.correct} fully correct · ${day.skipped} skipped · ${day.reviews} reviews · ${day.recalled} rated Hard/Good/Easy · ${day.focusMillis/60000} focus minutes · ${day.written} written responses")
        }
        item { Text("Next steps",style=MaterialTheme.typography.titleLarge);value.recommendations.forEach { Text("• $it") } }
        item { Text("Subject practice",style=MaterialTheme.typography.titleLarge);Text("Accuracy is fully correct quiz answers out of answered questions. Recall is your own rating; neither proves mastery.",style=MaterialTheme.typography.bodySmall) }
        if (value.topics.isEmpty()) item { Text("Complete a quiz or review to see subject trends.") }
        items(value.topics,key={ "subject:${it.subjectId}" }) { TopicCard(it) }
        if (value.units.isNotEmpty()) item { Text("Chapter practice",style=MaterialTheme.typography.titleLarge);Text("Chapter grouping follows the content's current location.",style=MaterialTheme.typography.bodySmall) }
        items(value.units,key={ "unit:${it.subjectId}:${it.unitId}" }) { TopicCard(it) }
        item { Text("Review workload",style=MaterialTheme.typography.titleLarge);Text("Current scheduled items only; future answers can change these dates. Paused/excluded content is omitted. Overdue work is included today.",style=MaterialTheme.typography.bodySmall) }
        items(value.forecast,key={ it.date.toString() }) { forecast -> Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) { Text(forecast.date.toString());Text("${forecast.items} items") } }
    }
}
@Composable private fun TopicCard(topic: TopicPractice) {
    fun percent(value: Double?)=value?.let { "${(it*100).toInt()}%" } ?: "No evidence"
    OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text(topic.title,style=MaterialTheme.typography.titleMedium)
        Text("Quiz accuracy: ${percent(topic.quizAccuracy)} (${topic.answered} answered)")
        Text("Self-rated recall: ${percent(topic.selfReportedRecall)} (${topic.reviews} reviews)")
        if(topic.written>0)Text("Descriptive: ${topic.written} written · ${topic.pendingWritten} pending · ${topic.assessedWritten} self-assessed")
        val indicator=topic.practiceIndicator
        val label=when { indicator==null || topic.evidence<5 -> "Not enough evidence to suggest a level";indicator<.6 -> "Recent practice: needs attention";indicator<.85 -> "Recent practice: developing";else -> "Recent practice: consistent" }
        Text(label,style=MaterialTheme.typography.bodySmall)
    } }
}

@Composable private fun TrendCard(trend:LearningTrend) {
    fun percent(value:Double?)=value?.let {String.format(Locale.ROOT,"%.1f%%",it*100)} ?: "No evidence"
    fun change(value:Double?)=value?.let {String.format(Locale.ROOT,"%+.1f percentage points",if(kotlin.math.abs(it)<.05)0.0 else it)} ?: "Not comparable without evidence in both periods"
    OutlinedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text("Seven-day comparison",style=MaterialTheme.typography.titleLarge)
        Text("Current: ${trend.current.first} to ${trend.current.last}. Today is partial.",style=MaterialTheme.typography.bodySmall)
        Text("Previous: ${trend.previous.first} to ${trend.previous.last}.",style=MaterialTheme.typography.bodySmall)
        Text("Objective quiz accuracy: ${percent(trend.current.quizAccuracy)} (${trend.current.answered} answered); previous ${percent(trend.previous.quizAccuracy)} (${trend.previous.answered} answered)")
        Text("Quiz change: ${change(trend.quizChangePoints)}")
        Text("Self-rated recall: ${percent(trend.current.selfRatedRecall)} (${trend.current.reviews} reviews); previous ${percent(trend.previous.selfRatedRecall)} (${trend.previous.reviews} reviews)")
        Text("Recall change: ${change(trend.recallChangePoints)}")
        Text("Focus: ${trend.current.focusMillis/60000} min; previous ${trend.previous.focusMillis/60000} min")
        Text("Written responses: ${trend.current.written}; previous ${trend.previous.written}")
        Text("Different material and sample sizes can change these figures. Self-ratings and written responses are separate from objective quiz accuracy; this comparison does not estimate knowledge retention.",style=MaterialTheme.typography.bodySmall)
    }}
}
