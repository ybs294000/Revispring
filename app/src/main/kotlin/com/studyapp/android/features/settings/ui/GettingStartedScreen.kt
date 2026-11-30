package com.studyapp.android.features.settings.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studyapp.android.core.ui.*
import com.studyapp.android.features.app.*

@Composable fun GettingStartedScreen(vm:AppViewModel,open:(String)->Unit,back:()->Unit){
    val busy by vm.busy.collectAsStateWithLifecycle()
    var sample by remember {mutableStateOf(false)}
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
        item {PageTitle("Make your first study session","No account is required. Your ordinary study tools work offline.")}
        item {Text("1 · Organize",style=MaterialTheme.typography.titleLarge);Text("Create a subject, then add optional chapters. Keep quizzes, decks, notes, revision sheets and Q&A banks together. Search all content, pin favourites and follow internal note links.")}
        item {Text("2 · Practice",style=MaterialTheme.typography.titleLarge);Text("Try answering before revealing. Use practice or exam quizzes, flashcards and written recall. A self-rating or written self-assessment is your judgement; the app keeps it separate from objective quiz accuracy.")}
        item {Text("3 · Review at your pace",style=MaterialTheme.typography.titleLarge);Text("Recall settings let you include or pause subjects, chapters and individual collections. Choose adaptive or fixed recurrence. Reminders and timer alerts are optional; quiet hours and Android notification controls apply.");OutlinedButton({open("recall-settings")}){Text("Explore recall settings")}}
        item {Text("4 · Keep your data",style=MaterialTheme.typography.titleLarge);Text("Export a portable ZIP to include images, audio and PDFs. JSON alone does not contain those original files. Uninstalling removes private study data and unfinished editor drafts. Keep a backup somewhere you control.")}
        item {Text("Optional device access",style=MaterialTheme.typography.titleLarge);Text("Allow notifications if you want alerts, and the microphone only when recording. Imported audio needs no microphone permission. Permission choices do not block ordinary study.");OutlinedButton({open("permissions")}){Text("Review optional permissions")}}
        item {Text("Optional AI",style=MaterialTheme.typography.titleLarge);Text("AI is off by default. Eligible adults may connect their own provider key and review the selected outgoing text before each request. A key does not import ChatGPT memories or history. No provider request is needed for normal studying.")}
        item {OutlinedButton({sample=true},enabled=!busy){Text("Add sample study library")};Text("Creates a new example subject with all question types, cards, notes, a revision sheet and Q&A. It does not add completed activity.",style=MaterialTheme.typography.bodySmall)}
        item {Button({vm.preferences {it.copy(onboardingComplete=true)};back()},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("Ready to study")}}
    }
    if(sample)AlertDialog(onDismissRequest={sample=false},title={Text("Add example content?")},text={Text("A new Explore Revispring subject will be added. You can edit or remove it. Adding it again creates another independent copy; your existing content and progress stay intact.")},confirmButton={TextButton({sample=false;vm.addSampleLibrary()},enabled=!busy){Text("Add examples")}},dismissButton={TextButton({sample=false}){Text("Cancel")}})
}
