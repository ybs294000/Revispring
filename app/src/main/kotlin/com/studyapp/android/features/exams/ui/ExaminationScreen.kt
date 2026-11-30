package com.studyapp.android.features.exams.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studyapp.android.core.ui.*
import com.studyapp.android.features.app.*
import com.studyapp.engine.*
import kotlinx.serialization.encodeToString
import java.time.*

@Composable fun ExaminationScreen(state: AppState, vm: AppViewModel, now: Long) {
    val exams=state.library.workspace.examinations
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var create by rememberSaveable { mutableStateOf(false) }
    var planning by rememberSaveable { mutableStateOf<String?>(null) }
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        item { PageTitle("Exams & syllabus","Track preparation and review a plan before adding it to your calendar.") }
        item { Button({ create=true;editing=null },enabled=state.library.subjects.any { !it.archived }) { Text("New exam") }
            if(state.library.subjects.none { !it.archived }) Text("Create an active subject first.") }
        if(exams.isEmpty()) item { Text("Add an exam date and syllabus topics. Progress is self-reported; the app does not infer completed study from screen time.") }
        items(exams.sortedBy { it.date },key={it.id}) { exam ->
            OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text(exam.title,style=MaterialTheme.typography.titleLarge)
                Text("${exam.date} · %02d:%02d".format(exam.startMinute/60,exam.startMinute%60))
                val delta=exam.at(ZoneId.systemDefault())-now;val minutes=delta/60000
                Text(if(delta<0) "Exam time has passed" else "${minutes/1440} days · ${(minutes%1440)/60} hours remaining")
                Text("${exam.topics.count { it.completedPercent==100 }}/${exam.topics.size} topics complete · ${exam.topics.sumOf { it.remainingMinutes }} estimated minutes remaining")
                exam.milestones.filterNot { it.completed }.forEach { Text("${it.date}: ${it.title}") }
                if(exam.archived) Text("Archived")
                FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ editing=exam.id;create=false }) { Text("Edit syllabus") }
                    Button({ planning=exam.id },enabled=!exam.archived && exam.topics.isNotEmpty()) { Text("Build study plan") }
                }
            } }
        }
    }
    if(create || editing!=null) {
        val original=exams.find { it.id==editing }
        if(create || original!=null) ExamEditor(original,state,vm) { create=false;editing=null }
        else AlertDialog(onDismissRequest={editing=null},title={Text("Exam unavailable")},text={Text("It may have been removed. Return to the exam list.")},confirmButton={TextButton({editing=null}){Text("Close")}})
    }
    planning?.let { id -> exams.find { it.id==id }?.let { ExamPlanDialog(it,state,vm) { planning=null } } }
}
@Composable private fun ExamEditor(original: Examination?, state: AppState, vm: AppViewModel, dismiss: ()->Unit) {
    val expectedJson by rememberSaveable(original?.id) {mutableStateOf(original?.let {Portability.json.encodeToString(it)})}
    val expected=remember(expectedJson){expectedJson?.let {Portability.json.decodeFromString<Examination>(it)}}
    val initial=expected ?: Examination(title="",subjectId=state.library.subjects.first { !it.archived }.id,date=LocalDate.now().plusDays(30).toString())
    var encoded by rememberSaveable(original?.id) { mutableStateOf(Portability.json.encodeToString(initial)) }
    val draft=Portability.json.decodeFromString<Examination>(encoded)
    fun update(value: Examination) { encoded=Portability.json.encodeToString(value) }
    var error by remember { mutableStateOf<String?>(null) }
    val busy by vm.busy.collectAsStateWithLifecycle()
    val focus=androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard=androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    var discard by rememberSaveable { mutableStateOf(false) }
    fun close() { if(expected!=draft) discard=true else dismiss() }
    if(discard) ConfirmDialog("Discard exam changes?","Unsaved syllabus changes will be lost.",{discard=false},dismiss)
    androidx.compose.ui.window.Dialog(onDismissRequest={close()},properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.fillMaxSize()) { Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp)) {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) { Text("Exam & syllabus",style=MaterialTheme.typography.titleLarge);TextButton({close()}){Text("Close")}}
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                BoundedTextField(draft.title,{update(draft.copy(title=it))},label={Text("Exam title")},modifier=Modifier.fillMaxWidth(),maxCharacters=300)
                BoundedTextField(draft.date,{update(draft.copy(date=it))},label={Text("Exam date (YYYY-MM-DD)")},modifier=Modifier.fillMaxWidth(),maxCharacters=10)
                Text("Exam time");Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({update(draft.copy(startMinute=(draft.startMinute+1380)%1440))}){Text("Earlier hour")}
                    Text("%02d:%02d".format(draft.startMinute/60,draft.startMinute%60))
                    OutlinedButton({update(draft.copy(startMinute=(draft.startMinute+60)%1440))}){Text("Later hour")}
                }
                Text("Subject",style=MaterialTheme.typography.titleMedium)
                state.library.subjects.filter { !it.archived || it.id==draft.subjectId }.forEach { subject -> FilterChip(draft.subjectId==subject.id,{update(draft.copy(subjectId=subject.id,topics=draft.topics.map { it.copy(unitId=null) }))},label={Text(subject.name)}) }
                SwitchRow("Archive exam",draft.archived){update(draft.copy(archived=it))}
                Text("Syllabus",style=MaterialTheme.typography.titleLarge)
                Text("Estimates and progress are yours. Higher priority topics are planned first.",style=MaterialTheme.typography.bodySmall)
                draft.topics.forEachIndexed { index, topic ->
                    OutlinedCard { Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                        fun change(next: SyllabusTopic) {update(draft.copy(topics=draft.topics.map { if(it.id==topic.id) next else it }))}
                        BoundedTextField(topic.title,{change(topic.copy(title=it))},label={Text("Topic ${index+1}")},modifier=Modifier.fillMaxWidth(),maxCharacters=300)
                        var minutes by rememberSaveable(topic.id) { mutableStateOf(topic.estimatedMinutes.toString()) }
                        OutlinedTextField(minutes,{minutes=it;change(topic.copy(estimatedMinutes=it.toIntOrNull() ?: 0))},label={Text("Estimated minutes")},isError=minutes.toIntOrNull()?.let { it !in 1..100000 } ?: true)
                        ChapterPicker(state.library.chapters.filter { it.subjectId==draft.subjectId },topic.unitId){change(topic.copy(unitId=it))}
                        Text("Priority: ${topic.priority}/5");StudySlider(topic.priority.toFloat(),{change(topic.copy(priority=it.toInt()))},valueRange=1f..5f,steps=3)
                        Text("Self-reported completion: ${topic.completedPercent}%");StudySlider(topic.completedPercent.toFloat(),{change(topic.copy(completedPercent=it.toInt()))},valueRange=0f..100f,steps=19)
                        TextButton({update(draft.copy(topics=draft.topics.filterNot { it.id==topic.id }))}){Text("Remove topic")}
                    } }
                }
                OutlinedButton({update(draft.copy(topics=draft.topics+SyllabusTopic(title="")))},enabled=draft.topics.size<1000){Text("Add syllabus topic")}
                Text("Milestones",style=MaterialTheme.typography.titleLarge)
                draft.milestones.forEach { milestone ->
                    OutlinedCard { Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                        fun change(next: ExamMilestone){update(draft.copy(milestones=draft.milestones.map { if(it.id==milestone.id) next else it }))}
                        BoundedTextField(milestone.title,{change(milestone.copy(title=it))},label={Text("Milestone title")},maxCharacters=300)
                        BoundedTextField(milestone.date,{change(milestone.copy(date=it))},label={Text("Milestone date")},maxCharacters=10)
                        SwitchRow("Completed",milestone.completed){change(milestone.copy(completed=it))}
                        TextButton({update(draft.copy(milestones=draft.milestones.filterNot { it.id==milestone.id }))}){Text("Remove milestone")}
                    } }
                }
                OutlinedButton({update(draft.copy(milestones=draft.milestones+ExamMilestone(title="",date=draft.date)))},enabled=draft.milestones.size<100){Text("Add milestone")}
                error?.let { Text(it,color=MaterialTheme.colorScheme.error) }
            }
            Button({runCatching {draft.validate()}.onSuccess {focus.clearFocus();keyboard?.hide();vm.saveExam(draft,expected,dismiss)}.onFailure {error=it.message ?: "Check the exam and syllabus fields"}},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("Save exam")}
        } }
    }
}
@Composable private fun ExamPlanDialog(exam: Examination,state: AppState,vm: AppViewModel,dismiss:()->Unit) {
    var budget by rememberSaveable { mutableStateOf("60") };var days by rememberSaveable { mutableStateOf((1..7).toList()) };var examDay by rememberSaveable { mutableStateOf(false) }
    var proposal by remember { mutableStateOf<ExamPlanProposal?>(null) };var expected by remember { mutableStateOf<List<DailyPlan>>(emptyList()) };var error by remember { mutableStateOf<String?>(null) }
    val busy by vm.busy.collectAsStateWithLifecycle()
    AlertDialog(onDismissRequest=dismiss,title={Text("Build study plan")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(budget,{budget=it;proposal=null},label={Text("Minutes available per day (1–480)")})
        FlowRow(horizontalArrangement=Arrangement.spacedBy(4.dp)) { DayOfWeek.entries.forEach { day -> FilterChip(day.value in days,{days=if(day.value in days)days-day.value else days+day.value;proposal=null},label={Text(day.name.take(3))}) } }
        SwitchRow("Allow study on exam day",examDay){examDay=it;proposal=null}
        Text("Existing tasks keep their time. This proposes new tasks; you choose whether to add them.")
        OutlinedButton({runCatching { ExaminationPlanner.propose(exam,state.library.subjects.first { it.id==exam.subjectId }.name,LocalDate.now(),budget.toInt(),days.toSet(),state.library.study.plans,examDay) }.onSuccess {proposal=it;expected=state.library.study.plans;error=null}.onFailure {error=it.message ?: "Check date and availability"}}){Text("Generate proposal")}
        proposal?.let { p -> Text("${p.entries.size} new tasks · ${p.entries.sumOf {it.task.minutes}} minutes planned · ${p.unscheduledMinutes} minutes do not fit")
            if(!p.fits) Text("The available time does not cover the remaining syllabus. Adjust the estimate, progress, date or availability.",color=MaterialTheme.colorScheme.error)
            p.entries.forEach { Text("${it.date} · ${it.task.minutes} min · ${it.task.title}") }
        };error?.let {Text(it,color=MaterialTheme.colorScheme.error)}
    }},confirmButton={TextButton({proposal?.let {vm.applyExamPlan(exam,it,expected,dismiss)}},enabled=!busy && proposal?.entries?.isNotEmpty()==true){Text("Add proposed tasks")}},dismissButton={TextButton(dismiss){Text("Cancel")}})
}
