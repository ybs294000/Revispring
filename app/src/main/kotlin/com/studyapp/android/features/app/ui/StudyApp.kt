package com.studyapp.android.features.app.ui

import com.studyapp.android.features.app.*
import com.studyapp.android.core.ui.*
import com.studyapp.android.features.library.ui.*
import com.studyapp.android.features.quiz.ui.*
import com.studyapp.android.features.history.ui.*
import com.studyapp.android.features.revision.ui.*
import com.studyapp.android.features.settings.ui.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.*
import com.studyapp.android.R
import com.studyapp.android.core.StudyTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun StudyApp(vm: AppViewModel, initial: String = "library") {
    val state by vm.state.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val now by vm.now.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val pending by vm.pendingImport.collectAsStateWithLifecycle()
    val latestState = rememberUpdatedState(state)
    val latestNow = rememberUpdatedState(now)
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route ?: initial
    val roots = listOf("library", "revision", "history", "settings")
    val titles = listOf("Library", "Revision", "History", "Settings")
    val icons = listOf(R.drawable.ic_library, R.drawable.ic_revision, R.drawable.ic_history, R.drawable.ic_settings)
    val root = route in roots
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); vm.message.value = null } }
    StudyTheme(state.preferences.theme) {
        Scaffold(
            topBar = { TopAppBar(title = { Text("StudyApp", style = MaterialTheme.typography.titleLarge) }, navigationIcon = {
                if (!root && !route.startsWith("question/")) TextButton({ nav.popBackStack() }) { Text(if (route.startsWith("attempt/")) "Save & exit" else "Back") }
            }) },
            bottomBar = {
                if (root) NavigationBar {
                    roots.forEachIndexed { i, destination -> NavigationBarItem(
                        selected = route == destination,
                        onClick = { nav.navigate(destination) { popUpTo(nav.graph.startDestinationId) { saveState = true }; launchSingleTop = true; restoreState = true } },
                        icon = { Icon(painterResource(icons[i]), contentDescription = null, modifier = Modifier.size(22.dp)) }, label = { Text(titles[i]) },
                    ) }
                }
            }, snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (!state.loaded) Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) { CircularProgressIndicator() }
                else NavHost(navController = nav, startDestination = initial, modifier = Modifier.weight(1f)) {
                    composable("library") { LibraryScreen(latestState.value, vm) { nav.navigate(it) } }
                    composable("revision") { RevisionScreen(latestState.value, vm, latestNow.value) }
                    composable("history") { HistoryScreen(latestState.value) { nav.navigate(it) } }
                    composable("settings") { SettingsScreen(latestState.value, vm) }
                    composable("subject/{id}") { e -> SubjectScreen(e.arguments?.getString("id") ?: "", latestState.value, vm, { nav.navigate(it) }, { nav.popBackStack() }) }
                    composable("quiz/{id}") { e -> QuizScreen(e.arguments?.getString("id") ?: "", latestState.value, vm, { nav.navigate(it) }, { nav.popBackStack() }) }
                    composable("question/{quizId}/{questionId}") { e -> QuestionEditorScreen(e.arguments?.getString("quizId") ?: "", e.arguments?.getString("questionId") ?: "new", latestState.value, vm) { nav.popBackStack() } }
                    composable("attempt/{id}") { e -> AttemptScreen(e.arguments?.getString("id") ?: "", latestState.value, vm, latestNow.value) { nav.navigate(it) } }
                }
            }
        }
        pending?.let { pack ->
            var restorePreferences by rememberSaveable { mutableStateOf(false) }
            AlertDialog(onDismissRequest = { vm.pendingImport.value = null }, title = { Text("Import study data?") }, text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${pack.subjects.size} subjects · ${pack.quizzes.size} quizzes · ${pack.quizzes.sumOf { it.questions.size }} questions · ${pack.attempts.size} attempts")
                    Text("Existing records are kept. Conflicting identifiers cause the entire data import to be rejected.")
                    if (pack.preferences != null) SwitchRow("Restore preferences too", restorePreferences) { restorePreferences = it }
                }
            }, confirmButton = { TextButton({ vm.confirmImport(restorePreferences) }, enabled = !busy) { Text("Import") } }, dismissButton = { TextButton({ vm.pendingImport.value = null }) { Text("Cancel") } })
        }
    }
}
