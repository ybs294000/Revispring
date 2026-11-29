package com.studyapp.android.features.ai.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.studyapp.android.core.ui.*
import com.studyapp.android.features.app.*
import com.studyapp.engine.*

@Composable fun AiProfileScreen(app:AppState,vm:AppViewModel){
    val initial=app.preferences.aiStudyProfile
    var level by rememberSaveable {mutableStateOf(initial.level)};var course by rememberSaveable {mutableStateOf(initial.course)}
    var exam by rememberSaveable {mutableStateOf(initial.exam)};var language by rememberSaveable {mutableStateOf(initial.language)}
    var style by rememberSaveable {mutableStateOf(initial.style)};var goals by rememberSaveable {mutableStateOf(initial.goals)};var instructions by rememberSaveable {mutableStateOf(initial.instructions)}
    var error by remember {mutableStateOf<String?>(null)};var clear by rememberSaveable {mutableStateOf(false)}
    fun accept(value:String,limit:Int,set:(String)->Unit){if(value.length<=limit && runCatching {TextEdits.checkText(value)}.isSuccess){set(value);error=null}else error="This field allows at most $limit characters. The new input was not accepted."}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        PageTitle("AI study profile","Optional preferences stored on your device")
        Text("An API key does not supply personal memory. This profile helps explain your level and preferred learning style. Subjects and chapters already in your library do not need to be re-entered.")
        Text("The profile is sent only when you enable Include my study profile for a request, and its exact text appears in the send preview. It is included in full backups containing preferences; it contains no API key.",style=MaterialTheme.typography.bodySmall)
        OutlinedTextField(level,{accept(it,100){level=it}},label={Text("Learning level")},modifier=Modifier.fillMaxWidth())
        OutlinedTextField(course,{accept(it,300){course=it}},label={Text("Course or qualification")},modifier=Modifier.fillMaxWidth())
        OutlinedTextField(exam,{accept(it,300){exam=it}},label={Text("Exam or learning target")},modifier=Modifier.fillMaxWidth())
        OutlinedTextField(language,{accept(it,100){language=it}},label={Text("Preferred language")},modifier=Modifier.fillMaxWidth())
        OutlinedTextField(style,{accept(it,500){style=it}},label={Text("Preferred explanation style")},minLines=2,modifier=Modifier.fillMaxWidth())
        OutlinedTextField(goals,{accept(it,1000){goals=it}},label={Text("Study goals")},minLines=2,modifier=Modifier.fillMaxWidth())
        OutlinedTextField(instructions,{accept(it,1500){instructions=it}},label={Text("Other learning preferences")},minLines=3,modifier=Modifier.fillMaxWidth())
        error?.let {Text(it,color=MaterialTheme.colorScheme.error)}
        Button({val profile=AiStudyProfile(level,course,exam,language,style,goals,instructions);vm.saveAiProfile(profile)},modifier=Modifier.fillMaxWidth()){Text("Save study profile")}
        TextButton({clear=true}){Text("Delete study profile")}
    }
    if(clear)ConfirmDialog("Delete study profile?","Saved study preferences are removed. Your library and API key stay unchanged.",{clear=false}){level="";course="";exam="";language="";style="";goals="";instructions="";vm.saveAiProfile(AiStudyProfile())}
}
