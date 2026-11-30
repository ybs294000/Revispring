@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.studyapp.android.features.study.ui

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
import com.studyapp.android.data.asPack
import com.studyapp.engine.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.*
import java.time.format.DateTimeFormatter

@Composable fun StudyGoalsScreen(state:AppState,vm:AppViewModel,now:Long){
    val p=state.preferences
    var reviews by rememberSaveable {mutableStateOf(p.goals.dailyReviews.toString())}
    var daily by rememberSaveable {mutableStateOf(p.dailyFocusMinutes.toString())}
    var weekly by rememberSaveable {mutableStateOf(p.goals.weeklyFocusMinutes.toString())}
    var active by rememberSaveable {mutableStateOf(p.goals.weeklyActiveDays.toString())}
    var error by rememberSaveable {mutableStateOf<String?>(null)}
    val zone=ZoneId.systemDefault()
    var retry by remember {mutableIntStateOf(0)}
    val calculation by produceState<kotlin.Result<GoalReport>?>(null,state.library,p,now/60000,zone,retry){value=null;value=withContext(Dispatchers.Default){try{kotlin.Result.success(StudyGoalProgress.report(state.library.asPack(),p,now,zone))}catch(cancelled:kotlinx.coroutines.CancellationException){throw cancelled}catch(error:Exception){kotlin.Result.failure(error)}}}
    val report=calculation?.getOrNull()
    LazyColumn(Modifier.fillMaxSize().padding(horizontal=20.dp),verticalArrangement=Arrangement.spacedBy(12.dp),contentPadding=PaddingValues(vertical=20.dp)){
        item {PageTitle("Study goals","Optional targets based on recorded activity. Weeks start on Monday in your current time zone.")}
        item {Text("Goals never block study or change your review schedule. Recall ratings count in free practice and scheduled review. Objective quiz answers remain separate.")}
        item {OutlinedTextField(reviews,{if(it.length<=5)reviews=it else error="Enter a short whole-number review target."},label={Text("Daily recall reviews")},singleLine=true,modifier=Modifier.fillMaxWidth())}
        item {OutlinedTextField(daily,{if(it.length<=5)daily=it else error="Enter a short whole-number daily focus target."},label={Text("Daily focus minutes")},singleLine=true,modifier=Modifier.fillMaxWidth())}
        item {OutlinedTextField(weekly,{if(it.length<=5)weekly=it else error="Enter a short whole-number weekly focus target."},label={Text("Weekly focus minutes")},singleLine=true,modifier=Modifier.fillMaxWidth())}
        item {OutlinedTextField(active,{if(it.length<=2)active=it else error="Enter 1–7 active days."},label={Text("Weekly active days")},singleLine=true,modifier=Modifier.fillMaxWidth())}
        item {error?.let {Text(it,color=MaterialTheme.colorScheme.error)};Button({try{
            val goals=StudyGoals(requireNotNull(reviews.toIntOrNull()),requireNotNull(weekly.toIntOrNull()),requireNotNull(active.toIntOrNull())).also {it.validate()}
            val focus=requireNotNull(daily.toIntOrNull());require(focus in 1..1440){"Daily focus minutes must be 1–1,440"}
            vm.preferences {it.copy(goals=goals,dailyFocusMinutes=focus)};error=null
        }catch(_:IllegalArgumentException){error="Choose 1–500 daily reviews, 1–1,440 daily focus minutes, 1–10,080 weekly focus minutes and 1–7 active days."}}){Text("Save goals")}}
        item {SwitchRow("Show study achievements",p.showAchievements,"Optional local milestones. No leaderboards, tracking or rewards that affect study access."){value->vm.preferences {it.copy(showAchievements=value)}}}
        if(calculation?.isFailure==true)item {Text("Could not calculate progress. Your saved study data is unchanged.");TextButton({retry++}){Text("Retry progress")}}
        val progress=report
        if(progress!=null){
            item {HorizontalDivider();Text("Your progress",style=MaterialTheme.typography.titleLarge)}
            items(progress.daily+progress.weekly,key={it.label}){goal->Text("${goal.label}: ${goal.completed} / ${goal.target}${if(goal.reached)" · reached" else ""}")}
            if(p.showAchievements){item {Text("Achievements",style=MaterialTheme.typography.titleLarge)};items(progress.achievements,key={it.id}){achievement->Column(Modifier.padding(vertical=8.dp)){Text(achievement.title,style=MaterialTheme.typography.bodyLarge);Text("${if(achievement.earned)"Earned" else "In progress"} · ${achievement.detail}",style=MaterialTheme.typography.bodyMedium)}}}
        }
    }
}

@Composable fun StudyCalendarScreen(state:AppState,now:Long,open:(String)->Unit){
    val zone=ZoneId.systemDefault();val today=Instant.ofEpochMilli(now).atZone(zone).toLocalDate();val current=YearMonth.from(today)
    var monthText by rememberSaveable {mutableStateOf(current.toString())}
    var selected by rememberSaveable {mutableStateOf<String?>(null)}
    val month=runCatching {YearMonth.parse(monthText)}.getOrDefault(current)
    var retry by remember {mutableIntStateOf(0)}
    val calculation by produceState<kotlin.Result<List<StudyCalendarDay>>?>(null,state.library,state.preferences,month,now/60000,zone,retry){value=null;value=withContext(Dispatchers.Default){try{kotlin.Result.success(StudyCalendar.month(state.library.asPack(),state.preferences,month,now,zone))}catch(cancelled:kotlinx.coroutines.CancellationException){throw cancelled}catch(error:Exception){kotlin.Result.failure(error)}}}
    val days=calculation?.getOrNull()
    LazyColumn(Modifier.fillMaxSize().padding(horizontal=20.dp),verticalArrangement=Arrangement.spacedBy(8.dp),contentPadding=PaddingValues(vertical=20.dp)){
        item {PageTitle("Study calendar","Recorded study, planned tasks and upcoming examinations. Future due counts are estimates in Learning insights.")}
        item {Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy")),style=MaterialTheme.typography.titleLarge)}
        item {FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            OutlinedButton({monthText=month.minusMonths(1).toString()},enabled=month>current.minusMonths(24)){Text("Previous month")}
            TextButton({monthText=current.toString()}){Text("This month")}
            OutlinedButton({monthText=month.plusMonths(1).toString()},enabled=month<current.plusMonths(24)){Text("Next month")}
        }}
        val data=days
        if(calculation?.isFailure==true)item {Text("Could not calculate this calendar view. Your saved study data is unchanged.");TextButton({retry++}){Text("Retry calendar")}}
        else if(data==null)item {LinearProgressIndicator(Modifier.fillMaxWidth())}
        else items(data,key={it.date.toString()}){day->
            val activity=day.activity
            val detail=buildList {
                if(activity?.active==true)add("${activity.answered} quiz answers · ${activity.skipped} skipped · ${activity.written} written responses · ${activity.reviews} recall reviews · ${activity.focusMillis/60000} focus min")
                if(day.planned>0)add("${day.completedTasks}/${day.planned} planned tasks done")
                if(day.exams.isNotEmpty())add("${day.exams.size} exam${if(day.exams.size==1)"" else "s"}")
                if(day.milestones.isNotEmpty())add("${day.milestones.size} preparation milestone${if(day.milestones.size==1)"" else "s"}")
                if(isEmpty())add(if(day.date>today)"No plan" else "No recorded activity or plan")
            }.joinToString("\n")
            OutlinedCard(onClick={selected=day.date.toString()},modifier=Modifier.fillMaxWidth()){
                Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                    Text(day.date.format(DateTimeFormatter.ofPattern("EEE d MMM"))+if(day.date==today)" · Today" else "",style=MaterialTheme.typography.titleMedium)
                    Text(detail,style=MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
    val chosen=days?.find {it.date.toString()==selected}
    if(chosen!=null)AlertDialog(onDismissRequest={selected=null},title={Text(chosen.date.toString())},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text("${chosen.completedTasks}/${chosen.planned} planned tasks done")
        chosen.exams.take(20).forEach {Text("Exam: $it")};chosen.milestones.take(20).forEach {Text("Milestone: $it")}
        if(chosen.exams.size>20 || chosen.milestones.size>20)Text("Showing the first 20 entries of each kind. Open Exams & syllabus for all examinations.")
        Text("Opening the plan does not create or complete any tasks.")
    }},confirmButton={TextButton({selected=null;open("plan/${chosen.date}")}){Text("Open day plan")}},dismissButton={TextButton({selected=null}){Text("Close")}})
}
