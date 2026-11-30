package com.studyapp.android

import androidx.room.withTransaction
import android.content.Context
import androidx.activity.compose.setContent
import androidx.compose.material3.*
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.core.ReminderDependencies
import com.studyapp.android.core.StudyTheme
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import kotlin.time.Duration.Companion.minutes

@RunWith(AndroidJUnit4::class) class GeneratedSheetUiTest {
    @get:Rule val rule=createAndroidComposeRule<MainActivity>(ComposeUiTestConfig(testTimeout=3.minutes))
    private val context get()=ApplicationProvider.getApplicationContext<Context>()
    private val deps get()=EntryPointAccessors.fromApplication(context,TestDependencies::class.java)
    private val settings get()=EntryPointAccessors.fromApplication(context,ReminderDependencies::class.java).settings()
    @Before fun reset()=runBlocking(Dispatchers.IO){
        deps.editors().resetForTests();deps.database().clearAllTables();settings.update {Preferences(onboardingComplete=true)}
        deps.repository().save(Subject("sheet-subject","Sheet science"));deps.content().save(Note("sheet-source","sheet-subject",title="Original note",markdown="A preserved source idea."),100)
    }
    private fun snapshot()=runBlocking(Dispatchers.IO){deps.repository().snapshot()}
    private fun click(text:String){val match=hasText(text) and hasClickAction() and !hasSetTextAction();rule.waitUntil(30000){if(rule.onAllNodes(match).fetchSemanticsNodes().isEmpty())runCatching {rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(match)};rule.onAllNodes(match).fetchSemanticsNodes().isNotEmpty()};runCatching {rule.onNode(match).performScrollTo()};rule.onNode(match).performSemanticsAction(SemanticsActions.OnClick){it()}}
    private fun waitText(text:String){rule.waitUntil(30000){if(rule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty())runCatching {rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(text))};rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()}}
    private fun input(label:String,text:String){val match=hasText(label) and hasSetTextAction();rule.waitUntil(30000){if(rule.onAllNodes(match).fetchSemanticsNodes().isEmpty())runCatching {rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(match)};rule.onAllNodes(match).fetchSemanticsNodes().isNotEmpty()};rule.onNode(match).performScrollTo().performTextReplacement(text)}
    private fun recreate(){val old=rule.activity;rule.runOnUiThread {old.recreate()};rule.waitUntil(30000){var ready=false;rule.runOnUiThread {ready=androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).any {it is MainActivity && it!==old}};ready}}
    @Test fun generationBlockedByRoomNavigatesTheRecreatedOwnerAndDoesNotSaveUntilConfirmed(){
        waitText("Sheet science");click("Sheet science");click("Revision sheets");click("Generate from content");input("Sheet title","My snapshot")
        val entered=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>();val scope=CoroutineScope(Dispatchers.IO+SupervisorJob())
        val blocker=scope.launch {deps.database().withTransaction {entered.complete(Unit);release.await()}}
        try {
            runBlocking {withTimeout(10000){entered.await()}};click("Generate")
            rule.waitUntil(15000){var busy=false;rule.runOnUiThread {busy=androidx.lifecycle.ViewModelProvider(rule.activity)[com.studyapp.android.features.app.AppViewModel::class.java].busy.value};busy}
            recreate();waitText("Build a revision sheet");release.complete(Unit)
            waitText("Markdown content");rule.onAllNodes(hasText("Markdown content") and hasSetTextAction()).assertCountEquals(1)
            rule.onNode(hasText("Title") and hasSetTextAction()).assert(hasText("My snapshot"))
            assertEquals(1,snapshot().notes.size);val stored=runBlocking(Dispatchers.IO){deps.editors().store.list().drafts.single()};assertEquals(listOf("sheet-source"),NoteDrafts.form(stored.draft.text.current).note.sourceIds)
            click("Save");rule.waitUntil(30000){snapshot().notes.any {it.title=="My snapshot" && it.sheet}};waitText("Generate from content")
            assertEquals(2,snapshot().notes.size);assertEquals("A preserved source idea.",snapshot().notes.single {it.id=="sheet-source"}.markdown)
        }finally {release.complete(Unit);runBlocking {blocker.join()};scope.cancel()}
    }
    @Test fun preparedSheetSurvivesDeletedParentAndRescuesIntoAnAvailableSubject(){
        runBlocking {
            deps.editors().generateSheet("private-sheet","sheet-subject",null,"Saved outline",true,false,false,false)
            withContext(Dispatchers.IO){
                deps.repository().save(Subject("rescue-subject","Rescue science"));deps.repository().deleteSubject("sheet-subject")
                com.studyapp.android.data.RecoveryRepository(deps.database(),deps.repository()).purge(deps.repository().snapshot().workspace.trash.single().id,newId(),System.currentTimeMillis())
            }
        }
        waitText("Rescue science");click("Settings");click("Saved drafts");click("Resume Saved outline");waitText("Markdown content");click("Save a copy")
        input("Copy title","Recovered outline");input("Find subject for copy","Rescue");click("Rescue science");click("Save draft copy")
        rule.waitUntil(30000){snapshot().notes.any {it.title=="Recovered outline"}};waitText("Record reading")
        val note=snapshot().notes.single();assertTrue(note.sheet);assertEquals("rescue-subject",note.subjectId);assertTrue(note.markdown.contains("A preserved source idea."));assertEquals(listOf("sheet-source"),note.sourceIds)
    }
}
