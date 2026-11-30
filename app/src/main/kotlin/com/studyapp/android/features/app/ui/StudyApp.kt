package com.studyapp.android.features.app.ui

import com.studyapp.android.features.app.*
import com.studyapp.android.core.ui.*
import com.studyapp.android.features.library.ui.*
import com.studyapp.android.features.quiz.ui.*
import com.studyapp.android.features.history.ui.*
import com.studyapp.android.features.revision.ui.*
import com.studyapp.android.features.settings.ui.*
import com.studyapp.android.features.learning.ui.*
import com.studyapp.android.features.notes.ui.*
import com.studyapp.android.features.study.ui.TodayScreen
import com.studyapp.android.features.study.ui.SessionScreen
import com.studyapp.android.features.planning.ui.PlanningScreen
import com.studyapp.engine.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.BackHandler
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalDensity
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
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {vm.flushAnswers();vm.editors.flushAll();vm.ai.flush()}
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshReminders() }
    val latestState = rememberUpdatedState(state)
    val latestNow = rememberUpdatedState(now)
    val nav = rememberNavController()
    val openNote: (String) -> Unit = remember(nav, vm) { { id ->
        if (latestState.value.library.study.notes.any { it.id == id }) nav.navigate("note/${android.net.Uri.encode(id)}") { launchSingleTop = true }
        else vm.message.value = "Linked note is unavailable. Import it with this note."
    } }
    val openDocument: (DocumentTarget)->Unit = remember(nav,vm) {{target->
        val work=latestState.value.library.workspace
        val doc=work.documents.find {it.id==target.id};val pages=work.attachments.find {it.id==doc?.assetId}?.pages ?: 0
        if(doc!=null && target.page in 0 until pages)nav.navigate("document/${android.net.Uri.encode(doc.id)}?page=${target.page}"){launchSingleTop=true}
        else vm.message.value="Linked PDF page is unavailable. Import its document bundle."
    }}
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route ?: initial
    val currentContent=com.studyapp.android.features.knowledge.contentRef(route,entry?.arguments)
    LaunchedEffect(currentContent){currentContent?.let(vm::contentOpened)}
    val roots = listOf("library", "revision", "today", "history", "settings")
    val titles = listOf("Library", "Review", "Today", "History", "Settings")
    val icons = listOf(R.drawable.ic_library, R.drawable.ic_revision, R.drawable.ic_today, R.drawable.ic_history, R.drawable.ic_settings)
    val root = route in roots
    val compactNavigation = LocalDensity.current.fontScale >= 1.5f
    val wideNavigation=LocalConfiguration.current.screenWidthDp>=840 && !compactNavigation
    var navigationMenu by remember { mutableStateOf(false) }
    fun rootNavigate(destination: String) {
        navigationMenu = false
        nav.navigate(destination) { popUpTo(nav.graph.startDestinationId) { saveState = true }; launchSingleTop = true; restoreState = true }
    }
    val hostActivity=androidx.activity.compose.LocalActivity.current as? com.studyapp.android.MainActivity
    DisposableEffect(hostActivity,root,route){
        val handler:(android.view.KeyEvent)->Boolean={event->
            val key=event.keyCode-android.view.KeyEvent.KEYCODE_1
            if(root && event.action==android.view.KeyEvent.ACTION_DOWN && event.isCtrlPressed && event.isAltPressed && !event.isShiftPressed && event.repeatCount==0 && key in roots.indices){rootNavigate(roots[key]);true}else false
        }
        hostActivity?.onStudyKey=handler
        onDispose {hostActivity?.let {if(it.onStudyKey===handler)it.onStudyKey=null}}
    }
    fun leave() {
        if (!nav.popBackStack()) nav.navigate("today") { popUpTo(nav.graph.startDestinationId) { inclusive = true } }
    }
    BackHandler(!root && entry != null && nav.previousBackStackEntry == null) { leave() }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); vm.message.value = null } }
    StudyTheme(state.preferences.theme, state.preferences.palette,state.preferences.amoled,state.preferences.customAccent) {
        CompositionLocalProvider(LocalOpenNote provides openNote,LocalOpenDocument provides openDocument) {
        Scaffold(
            topBar = {
                if (!root && !route.startsWith("question/") && !route.contains("-edit/")) {
                    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp)) {
                        TextButton({ backDispatcher?.onBackPressed() ?: nav.popBackStack() }) {
                            Text(if (route.startsWith("attempt/")) "Save & exit" else "Back")
                        }
                        if(currentContent!=null && !route.startsWith("content/")) {
                            Spacer(Modifier.weight(1f))
                            TextButton({nav.navigate(com.studyapp.android.features.knowledge.contentRoute(currentContent))}){Text("Organize")}
                        }
                    }
                }
            },
            bottomBar = {
                if (root && compactNavigation && !wideNavigation) Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
                        val selected = roots.indexOf(route).coerceAtLeast(0)
                        OutlinedButton({ navigationMenu = true }, Modifier.fillMaxWidth()) { Text("Navigate · ${titles[selected]}") }
                        DropdownMenu(navigationMenu, { navigationMenu = false }) {
                            roots.forEachIndexed { i, destination ->
                                DropdownMenuItem(text = { Text(titles[i]) }, onClick = { rootNavigate(destination) }, leadingIcon = { Icon(painterResource(icons[i]), contentDescription = null) })
                            }
                        }
                    }
                } else if (root && !wideNavigation) NavigationBar {
                    roots.forEachIndexed { i, destination -> NavigationBarItem(
                        selected = route == destination,
                        onClick = { rootNavigate(destination) },
                        icon = { Icon(painterResource(icons[i]), contentDescription = null, modifier = Modifier.size(22.dp)) }, label = { Text(titles[i]) },
                    ) }
                }
            }, snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            Row(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
                if(root && wideNavigation)NavigationRail(Modifier.width(112.dp).fillMaxHeight()){
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),horizontalAlignment=androidx.compose.ui.Alignment.CenterHorizontally){
                        roots.forEachIndexed {i,destination->NavigationRailItem(selected=route==destination,onClick={rootNavigate(destination)},icon={Icon(painterResource(icons[i]),null,Modifier.size(22.dp))},label={Text(titles[i],maxLines=2)})}
                    }
                }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (!state.loaded) Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) { CircularProgressIndicator() }
                else if (state.error != null) EmptyState("Could not load your library", state.error!!, "Retry", vm::retryLoad)
                else NavHost(navController = nav, startDestination = initial, modifier = Modifier.weight(1f)) {
                    composable("getting-started"){GettingStartedScreen(vm,{nav.navigate(it)},{leave()})}
                    composable("widgets"){WidgetSettingsScreen(vm)}
                    composable("reading-settings"){ReadingSettingsScreen(latestState.value,vm)}
                    composable("study-goals"){com.studyapp.android.features.study.ui.StudyGoalsScreen(latestState.value,vm,latestNow.value)}
                    composable("calendar"){com.studyapp.android.features.study.ui.StudyCalendarScreen(latestState.value,latestNow.value){nav.navigate(it)}}
                    composable("ai-profile"){com.studyapp.android.features.ai.ui.AiProfileScreen(latestState.value,vm)}
                    composable("ai"){ConvenienceGate(vm){com.studyapp.android.features.ai.ui.AiScreen(latestState.value,vm){nav.navigate(it)}}}
                    composable("drafts"){com.studyapp.android.features.notes.ui.SavedDraftsScreen(vm){nav.navigate(it)}}
                    composable("trash"){com.studyapp.android.features.recovery.ui.TrashScreen(latestState.value,vm)}
                    composable("knowledge"){com.studyapp.android.features.knowledge.ui.KnowledgeScreen(latestState.value,vm){nav.navigate(it)}}
                    composable("content/{kind}/{id}"){e->
                        val ref=com.studyapp.android.features.knowledge.contentRef("content/",e.arguments)
                        if(ref==null)EmptyState("Content unavailable","Return to your library.") else com.studyapp.android.features.knowledge.ui.ContentDetailScreen(ref,latestState.value,vm){nav.navigate(it)}
                    }
                    composable("documents") { com.studyapp.android.features.documents.ui.DocumentsScreen(null,latestState.value,vm){nav.navigate(it)} }
                    composable("documents/{subjectId}") { e->com.studyapp.android.features.documents.ui.DocumentsScreen(e.arguments?.getString("subjectId"),latestState.value,vm){nav.navigate(it)} }
                    composable("document/{id}?page={page}",arguments=listOf(navArgument("page"){type=NavType.IntType;defaultValue=-1})) {e->com.studyapp.android.features.documents.ui.DocumentScreen(e.arguments?.getString("id").orEmpty(),e.arguments?.getInt("page") ?: -1,latestState.value,vm){nav.navigate(it)} }
                    composable("audio") { com.studyapp.android.features.audio.ui.AudioScreen(null,latestState.value,vm) }
                    composable("audio/{subjectId}") { e -> com.studyapp.android.features.audio.ui.AudioScreen(e.arguments?.getString("subjectId"),latestState.value,vm) }
                    composable("examinations") { com.studyapp.android.features.exams.ui.ExaminationScreen(latestState.value,vm,latestNow.value) }
                    composable("analytics") { com.studyapp.android.features.analytics.ui.AnalyticsScreen(latestState.value,latestNow.value) }
                    composable("library") { LibraryScreen(latestState.value, vm) { nav.navigate(it) } }
                    composable("manage-collections/{subjectId}") { e -> ConvenienceGate(vm) { BulkCollectionsScreen(e.arguments?.getString("subjectId").orEmpty(), latestState.value, vm) } }
                    composable("pro") { ProScreen(vm) }
                    composable("storage") { StorageScreen(vm) }
                    composable("exam-presets") { ConvenienceGate(vm) { ExamPresetsScreen(latestState.value, vm) } }
                    composable("automatic-backups") { ConvenienceGate(vm) { AutomaticBackupScreen(vm) } }
                    composable("recall-settings") { RecallSettingsScreen(latestState.value, vm, null) { nav.navigate(it) } }
                    composable("recall-settings/{kind}/{id}") { e ->
                        val scope = runCatching { RecallScope(RecallScopeKind.valueOf(e.arguments?.getString("kind").orEmpty()), e.arguments?.getString("id").orEmpty()).also { it.validate() } }.getOrNull()
                        if (scope == null) EmptyState("Recall scope unavailable", "Return to Settings and choose saved content.")
                        else RecallSettingsScreen(latestState.value, vm, scope) { nav.navigate(it) }
                    }
                    composable("scope-review/{kind}/{id}") { e ->
                        val scope = runCatching { RecallScope(RecallScopeKind.valueOf(e.arguments?.getString("kind").orEmpty()), e.arguments?.getString("id").orEmpty()).also { it.validate() } }.getOrNull()
                        if (scope == null) EmptyState("Recall scope unavailable", "Choose saved content from Recall schedules.")
                        else RevisionScreen(latestState.value, vm, latestNow.value, scope)
                    }
                    composable("revision") { RevisionScreen(latestState.value, vm, latestNow.value) }
                    composable("today") { TodayScreen(latestState.value, vm, latestNow.value) { nav.navigate(it) } }
                    composable("deck/{id}") { e -> CollectionScreen(LearningKind.FLASHCARD, e.arguments?.getString("id").orEmpty(), latestState.value, vm, latestNow.value, { nav.navigate(it) }, { nav.popBackStack() }) }
                    composable("qa/{id}") { e -> CollectionScreen(LearningKind.QA, e.arguments?.getString("id").orEmpty(), latestState.value, vm, latestNow.value, { nav.navigate(it) }, { nav.popBackStack() }) }
                    composable("note/{id}") { e -> NoteScreen(e.arguments?.getString("id").orEmpty(), latestState.value, vm, { nav.navigate(it) }, { nav.popBackStack() }) }
                    composable("note-edit/{subjectId}/{id}?create={create}&sheet={sheet}&chapter={chapter}&draft={draft}", arguments = listOf(navArgument("create") { type = NavType.BoolType; defaultValue = false }, navArgument("sheet") { type = NavType.BoolType; defaultValue = false }, navArgument("chapter") { defaultValue = "" },navArgument("draft") {defaultValue=""})) { e ->
                        NoteEditor(e.arguments?.getString("subjectId").orEmpty(), e.arguments?.getString("id").orEmpty(), e.arguments?.getBoolean("create") ?: false, e.arguments?.getBoolean("sheet") ?: false, e.arguments?.getString("chapter")?.takeIf { it.isNotBlank() }, latestState.value, vm, e.arguments?.getString("draft")?.takeIf {it.isNotBlank()}, {id->nav.popBackStack();nav.navigate("note/${android.net.Uri.encode(id)}")}) { nav.popBackStack() }
                    }
                    composable("card-edit/{source}/{id}?create={create}&draft={draft}",arguments=listOf(navArgument("create"){type=NavType.BoolType;defaultValue=false},navArgument("draft"){defaultValue=""})) { e -> CardEditor(e.arguments?.getString("source").orEmpty(),e.arguments?.getString("id").orEmpty(),e.arguments?.getBoolean("create") ?: false,latestState.value,vm,draftId=e.arguments?.getString("draft")?.takeIf {it.isNotBlank()},openCopy={id->nav.navigate("deck/${android.net.Uri.encode(id)}"){popUpTo(e.destination.id){inclusive=true};launchSingleTop=true}}){nav.popBackStack()} }
                    composable("recall-edit/{source}/{id}?create={create}&draft={draft}", arguments = listOf(navArgument("create") { type = NavType.BoolType; defaultValue = false },navArgument("draft"){defaultValue=""})) { e ->
                        RecallEditor(e.arguments?.getString("source").orEmpty(),e.arguments?.getString("id").orEmpty(),e.arguments?.getBoolean("create") ?: false,latestState.value,vm,e.arguments?.getString("draft")?.takeIf {it.isNotBlank()},{bank->nav.popBackStack();nav.navigate("qa/${android.net.Uri.encode(bank)}"){launchSingleTop=true}}){nav.popBackStack()}
                    }
                    composable("learn/{kind}/{source}?scheduled={scheduled}", arguments = listOf(navArgument("scheduled") { type = NavType.BoolType; defaultValue = false })) { e -> LearningStudyScreen(LearningKind.valueOf(e.arguments?.getString("kind") ?: "FLASHCARD"), e.arguments?.getString("source").orEmpty(), e.arguments?.getBoolean("scheduled") ?: false, latestState.value, vm, latestNow.value) { nav.popBackStack() } }
                    composable("session/{id}") { e -> SessionScreen(e.arguments?.getString("id").orEmpty(), latestState.value, vm, latestNow.value, { nav.navigate(it) }, { leave() }) }
                    composable("plan/{date}") { e -> PlanningScreen(e.arguments?.getString("date").orEmpty(), latestState.value, vm) { next -> nav.navigate(next) { popUpTo("plan/{date}") { inclusive = true }; launchSingleTop = true } } }
                    composable("review-event/{id}") { e -> ReviewEventScreen(e.arguments?.getString("id").orEmpty(), latestState.value, vm) }
                    composable("history") { HistoryScreen(latestState.value) { nav.navigate(it) } }
                    composable("settings") { SettingsScreen(latestState.value, vm, permissions = { nav.navigate("permissions") }, open = { nav.navigate(it) }) }
                    composable("permissions") { PermissionsScreen() }
                    composable("subject/{id}?chapter={chapter}",arguments=listOf(navArgument("chapter"){defaultValue=""})) { e -> SubjectScreen(e.arguments?.getString("id") ?: "", latestState.value, vm, { nav.navigate(it) }, { nav.popBackStack() },e.arguments?.getString("chapter")?.takeIf {it.isNotBlank()},onChapterSelected={chapter->
                        nav.navigate("subject/${android.net.Uri.encode(e.arguments?.getString("id").orEmpty())}?chapter=${chapter?.let(android.net.Uri::encode).orEmpty()}"){launchSingleTop=true}
                    }) }
                    composable("quiz/{id}") { e -> QuizScreen(e.arguments?.getString("id") ?: "", latestState.value, vm, { nav.navigate(it) }, { nav.popBackStack() }) }
                    composable("question/{quizId}/{questionId}?draft={draft}",arguments=listOf(navArgument("draft"){defaultValue=""})) { e -> QuestionEditorScreen(e.arguments?.getString("quizId").orEmpty(),e.arguments?.getString("questionId") ?: "new",latestState.value,vm,draftId=e.arguments?.getString("draft")?.takeIf {it.isNotBlank()},openCopy={id->nav.navigate("quiz/${android.net.Uri.encode(id)}"){popUpTo(e.destination.id){inclusive=true};launchSingleTop=true}}) { nav.popBackStack() } }
                    composable("attempt/{id}") { e -> AttemptScreen(e.arguments?.getString("id") ?: "", latestState.value, vm, latestNow.value) { nav.navigate(it) } }
                }
            }
            }
        }
        val exportWarnings by vm.exportWarnings.collectAsStateWithLifecycle()
        if (exportWarnings.isNotEmpty()) AlertDialog(onDismissRequest = { vm.exportWarnings.value = emptyList() },
            title = { Text("Export details") }, text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    exportWarnings.forEach { Text(it) }
                }
            }, confirmButton = { TextButton({ vm.exportWarnings.value = emptyList() }) { Text("Done") } })
        pending?.let { pack ->
            val mediaCount by vm.pendingMediaCount.collectAsStateWithLifecycle()
            val attachmentCount by vm.pendingAttachmentCount.collectAsStateWithLifecycle()
            val warnings by vm.importWarnings.collectAsStateWithLifecycle()
            val locations by vm.importLocations.collectAsStateWithLifecycle()
            var restorePreferences by rememberSaveable(pack) { mutableStateOf(false) }
            var details by rememberSaveable(pack) { mutableStateOf(false) }
            AlertDialog(onDismissRequest = { if (!busy) vm.cancelImport() }, title = { Text("Import study data?") }, text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${pack.subjects.size} subjects · ${pack.quizzes.size} quizzes · ${pack.decks.size} decks · ${pack.notes.size} notes/sheets · ${pack.qaBanks.size} Q&A banks")
                    Text("${pack.attempts.size} quiz attempts · ${pack.learningEvents.size} study reviews · ${pack.sessions.size} sessions · ${pack.plans.size} daily plans")
                    if (mediaCount > 0) Text("$mediaCount verified images included")
                    if(attachmentCount>0)Text("$attachmentCount verified audio/PDF files included")
                    if(pack.workspace.audioNotes.isNotEmpty() || pack.workspace.examinations.isNotEmpty())Text("${pack.workspace.audioNotes.size} audio notes · ${pack.workspace.audioPlaylists.size} playlists · ${pack.workspace.examinations.size} exams")
                    if (locations.isNotEmpty()) {
                        Text("Content mapping", style = MaterialTheme.typography.titleSmall)
                        Text(if (pack.ankiArchives.isNotEmpty()) "Anki parent deck paths become unit labels. Importing inside an existing unit uses it for all imported decks." else "A shared enclosing folder is treated as the bundle wrapper. Subfolders become units; importing inside an existing unit uses that unit for every note.", style = MaterialTheme.typography.bodySmall)
                        locations.take(3).forEach { Text("${it.sourcePath} → ${it.unitName ?: "Subject root"}", style = MaterialTheme.typography.bodySmall) }
                    }
                    if (warnings.isNotEmpty()) {
                        Text("${warnings.size} import warnings", color = MaterialTheme.colorScheme.error)
                        warnings.take(3).forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                    }
                    if (warnings.isNotEmpty() || locations.isNotEmpty()) TextButton({ details = true }) { Text("Review all import details") }
                    Text("Existing records are kept. Conflicting identifiers cause the entire data import to be rejected.")
                    if (pack.preferences != null) SwitchRow("Restore preferences too", restorePreferences) { restorePreferences = it }
                }
            }, confirmButton = { TextButton({ vm.confirmImport(restorePreferences) }, enabled = !busy) { Text(if (warnings.isEmpty()) "Import" else "Import with warnings") } }, dismissButton = { TextButton({ vm.cancelImport() }, enabled = !busy) { Text("Cancel") } })
            if (details) ImportDetailsDialog(warnings, locations) { details = false }
        }
        }
    }
}
