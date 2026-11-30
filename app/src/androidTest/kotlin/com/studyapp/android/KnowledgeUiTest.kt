package com.studyapp.android

import android.content.Context
import androidx.room.withTransaction
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.core.ReminderDependencies
import com.studyapp.android.data.WorkspaceRepository
import com.studyapp.android.data.KnowledgeRepository
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import kotlin.time.Duration.Companion.minutes

@RunWith(AndroidJUnit4::class) class KnowledgeUiTest {
    @get:Rule val rule=createAndroidComposeRule<MainActivity>(ComposeUiTestConfig(testTimeout=3.minutes))
    private val context get()=ApplicationProvider.getApplicationContext<Context>()
    private val deps get()=EntryPointAccessors.fromApplication(context,TestDependencies::class.java)
    private val knowledge get()=KnowledgeRepository(deps.database(),deps.repository(),deps.content())
    @Before fun setup():Unit=runBlocking(Dispatchers.IO){
        deps.database().clearAllTables();EntryPointAccessors.fromApplication(context,ReminderDependencies::class.java).settings().update {Preferences(theme=ThemeMode.DARK,onboardingComplete=true)}
        deps.repository().save(Subject("s","Knowledge science"));deps.repository().save(Chapter("u","s","Cell chapter"))
        deps.content().save(Note("n","s","u","Transport note","A membrane gradient controls diffusion. [Read more](note:other)",tags=listOf("Biology")))
        deps.content().save(Note("other","s","u","Reference note","Osmosis and transport."))
        deps.content().save(Deck("d","s","u","Cell deck",listOf(Flashcard("c","How do particles move?","Down the gradient."))))
    }
    private fun waitText(text:String){try{rule.waitUntil(30000){if(rule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty())runCatching {rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(text))};rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()}}catch(error:Throwable){val tree=runCatching {rule.onRoot(useUnmergedTree=true).printToString()}.getOrDefault("No readable app tree");throw AssertionError("Missing $text. App semantics: ${tree.take(12000)}",error)}}
    private fun recreate(){
        lateinit var previous:MainActivity
        android.util.Log.i("KnowledgeSteps","Request activity recreation")
        rule.runOnUiThread {previous=rule.activity;previous.recreate()}
        rule.waitUntil(30000){
            var resumed=false
            rule.runOnUiThread {resumed=androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).any {it is MainActivity && it!==previous}}
            resumed
        }
        rule.runOnUiThread {assertTrue("Previous activity must be destroyed",previous.isDestroyed)}
        android.util.Log.i("KnowledgeSteps","New activity resumed")
    }
    private fun healthyWindow(){val root=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.rootInActiveWindow;assertTrue("Android system error dialog blocks the app",root?.findAccessibilityNodeInfosByViewId("android:id/aerr_wait").isNullOrEmpty())}
    private fun show(matcher:SemanticsMatcher){if(rule.onAllNodes(matcher).fetchSemanticsNodes().isEmpty())rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(matcher)}
    private fun click(text:String,scroll:Boolean=true){android.util.Log.i("KnowledgeSteps","Click: $text");healthyWindow();val matcher=hasText(text) and hasClickAction() and !hasSetTextAction();show(matcher);if(scroll)rule.onNode(matcher).performScrollTo();rule.onNode(matcher).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick){it()}}
    private fun input(label:String,text:String,scroll:Boolean=true){android.util.Log.i("KnowledgeSteps","Input: $label");val matcher=hasText(label) and hasSetTextAction();show(matcher);if(scroll)rule.onNode(matcher).performScrollTo();rule.onNode(matcher).performTextReplacement(text)}
    private fun openSearch(){waitText("Knowledge science");click("Search all content & shortcuts");waitText("Find study content")}
    @Test fun trashRestoreSurvivesActivityRecreationAndReturnsTheSameNote(){
        openSearch();input("Search titles and content","Transport note");waitText("View Transport note");click("View Transport note")
        waitText("Move to Trash");click("Move to Trash");waitText("Move to Trash?");recreate();waitText("Move to Trash?")
        rule.onAllNodes(hasText("Move to Trash") and hasClickAction()).onLast().performClick()
        waitText("Trash & recovery");waitText("Restore Transport note");click("Restore Transport note")
        waitText("Restore from Trash?");recreate();waitText("Restore snapshot");healthyWindow();PhaseSixScreenshots.capture("phase6-trash-restore.png");click("Restore snapshot",false)
        waitText("Trash is empty")
        val pack=runBlocking(Dispatchers.IO){deps.repository().snapshot()}
        assertEquals(setOf("n","other"),pack.notes.map {it.id}.toSet());assertEquals("Transport note",pack.notes.single {it.id=="n"}.title)
        assertEquals(RecoveryAction.RESTORE,pack.workspace.recoveryEvents.single().action)
        healthyWindow();PhaseSixScreenshots.capture("phase6-trash-empty.png")
    }
    @Test fun permanentTrashRemovalDoesNotDeleteOtherContent(){
        openSearch();input("Search titles and content","Transport note");waitText("View Transport note");click("View Transport note")
        click("Move to Trash");waitText("Move to Trash?");rule.onAllNodes(hasText("Move to Trash") and hasClickAction()).onLast().performClick()
        waitText("Trash & recovery");waitText("Permanently remove Transport note");click("Permanently remove Transport note")
        waitText("Permanently remove snapshot?");click("Permanently remove snapshot",false);waitText("Trash is empty")
        val pack=runBlocking(Dispatchers.IO){deps.repository().snapshot()};assertFalse(pack.notes.any {it.id=="n"});assertEquals(listOf("other"),pack.notes.map {it.id});assertEquals(1,pack.decks.size)
        assertEquals(RecoveryAction.PURGE,pack.workspace.recoveryEvents.single().action)
    }
    @Test fun contentSearchFindsAnswersAndRestoresQueryBeforeOpeningTheirSource(){
        openSearch();input("Search titles and content","gradient")
        waitText("View Cell deck · Card 1");recreate();waitText("Search titles and content")
        rule.onNode(hasText("Search titles and content") and hasSetTextAction()).assert(hasText("gradient"))
        waitText("View Cell deck · Card 1");click("View Cell deck · Card 1");waitText("Reveal answer preview");click("Reveal answer preview")
        waitText("Down the gradient.");click("Open deck");waitText("Add card")
    }
    @Test fun favouritesPinsTagsAndRecentItemsPersistAndNavigateBackToTheNote(){
        openSearch();input("Search titles and content","Transport note");waitText("View Transport note");click("View Transport note")
        waitText("Add favourite");click("Add favourite");waitText("Remove favourite");click("Pin item");waitText("Unpin item")
        click("Edit tags");input("Content tags","Biology\nRevision");recreate();waitText("Content tags")
        rule.onNode(hasText("Content tags") and hasSetTextAction()).assert(hasText("Biology\nRevision"));click("Save content tags",false)
        rule.waitUntil(30000){runBlocking(Dispatchers.IO){deps.repository().snapshot().notes.first {it.id=="n"}.tags.contains("Revision")}}
        click("Back",false);waitText("Find study content");click("Favourites");rule.onNodeWithText("Favourites").assertIsSelected();waitText("View Transport note")
        click("Pinned");rule.onNodeWithText("Pinned").assertIsSelected();waitText("View Transport note");click("Recent");rule.onNodeWithText("Recent").assertIsSelected();waitText("View Transport note")
        click("Open Transport note");waitText("Record reading")
        val saved=runBlocking(Dispatchers.IO){deps.repository().snapshot().workspace.knowledge};assertTrue(ContentRef(ContentKind.NOTE,"n") in saved.pins);assertTrue(saved.recent.any {it.ref==ContentRef(ContentKind.NOTE,"n")})
    }
    @Test fun inheritedChapterTagsRelationshipsAndConceptMapSurviveRealRecreation(){
        runBlocking(Dispatchers.IO){knowledge.tags(ContentRef(ContentKind.UNIT,"u"),emptyList(),listOf("Exam"),System.currentTimeMillis())}
        openSearch();input("Search titles and content","Transport note");waitText("View Transport note");click("View Transport note")
        waitText("Add relationship");click("Add relationship");input("Search target titles","Reference note",false)
        waitText("Reference note · Note");click("Reference note · Note");input("Relationship note (optional)","Read after this",false)
        recreate();waitText("Relationship note (optional)");rule.onNode(hasText("Relationship note (optional)") and hasSetTextAction()).assert(hasText("Read after this"));click("Save relationship",false)
        rule.waitUntil(30000){runBlocking(Dispatchers.IO){deps.repository().snapshot().workspace.knowledge.relations.size==1}}
        rule.waitUntil(30000){rule.onAllNodesWithText("Save relationship").fetchSemanticsNodes().isEmpty()}
        click("Show concept map")
        rule.mainClock.advanceTimeBy(1000)
        val automation=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation
        fun nativeNode(text:String):android.view.accessibility.AccessibilityNodeInfo {
            val deadline=android.os.SystemClock.elapsedRealtime()+30000
            var searches=0
            do {
                rule.mainClock.advanceTimeByFrame()
                NativeAccessibility.find(automation,text)?.let {return it}
                val direction=if((searches++/6)%2==0)android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                val root=automation.rootInActiveWindow
                val pending=java.util.ArrayDeque<android.view.accessibility.AccessibilityNodeInfo>();if(root!=null)pending.add(root)
                var scrolled=false;var visited=0
                while(pending.isNotEmpty() && visited++<10000){val node=pending.removeFirst()
                    if(node.isScrollable && node.isVisibleToUser && node.performAction(direction)){scrolled=true;break}
                    for(i in 0 until node.childCount)node.getChild(i)?.let(pending::addLast)
                }
                if(scrolled)rule.mainClock.advanceTimeBy(500)
                Thread.sleep(if(scrolled)150 else 50)
            }while(android.os.SystemClock.elapsedRealtime()<deadline)
            val fd=automation.executeShellCommand("screencap -p /data/local/tmp/phase6-graph-failure.png");fd.close()
            val root=automation.rootInActiveWindow;val collected=mutableListOf<String>()
            fun collect(node:android.view.accessibility.AccessibilityNodeInfo){if(collected.size>=1000)return;collected+="${node.text}:${node.contentDescription}:visible=${node.isVisibleToUser}:scroll=${node.isScrollable}";for(i in 0 until node.childCount)node.getChild(i)?.let(::collect)}
            if(root!=null)collect(root)
            error("Visible accessibility node unavailable: $text; font=${context.resources.configuration.fontScale}; nodes="+collected.joinToString(" | "))
        }
        fun nativeClick(text:String){var node=nativeNode(text);repeat(8){if(node.isClickable){assertTrue(node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK));return};node=node.parent ?: error("No clickable parent: $text")};error("No clickable control: $text")}
        val canvas=nativeNode("Concept map. All connected items have labelled controls below.")
        val bounds=android.graphics.Rect();canvas.getBoundsInScreen(bounds);assertTrue(bounds.width()>0 && bounds.height()>0)
        healthyWindow();PhaseSixScreenshots.capture("phase6-knowledge-map.png")
        nativeClick("View Reference note");nativeNode("Reference note");nativeClick("Open content");nativeNode("Record reading");nativeNode("Osmosis and transport.")
        val saved=runBlocking(Dispatchers.IO){deps.repository().snapshot().workspace.knowledge.relations.single()}
        assertEquals("Read after this",saved.label);assertEquals(setOf("n","other"),setOf(saved.from.id,saved.to.id))
    }
    @Test fun chapterShortcutOpensItsSelectedFolderAndSurvivesRecreation(){
        runBlocking(Dispatchers.IO){knowledge.favourite(ContentRef(ContentKind.UNIT,"u"),false,true)}
        openSearch();click("Favourites");rule.onNodeWithText("Favourites").assertIsSelected();waitText("Open Cell chapter");click("Open Cell chapter")
        waitText("Cell chapter");rule.onNodeWithText("Cell chapter").assertIsSelected()
        recreate();waitText("Cell chapter");rule.onNodeWithText("Cell chapter").assertIsSelected()
        click("All");rule.onNodeWithText("All").assertIsSelected();click("Organize",false);waitText("Add favourite")
        rule.onNodeWithText("Knowledge science").assertExists();rule.onNodeWithText("Subject").assertExists()
    }

    @Test fun independentNoteCopyRetainsNameDraftAcrossRecreationAndOpensItsReader(){
        val original=runBlocking(Dispatchers.IO){deps.repository().snapshot().notes.single {it.id=="n"}}
        openSearch();input("Search titles and content","Transport note");waitText("View Transport note");click("View Transport note")
        waitText("Duplicate collection");click("Duplicate collection");waitText("Copy title")
        rule.waitUntil(30000){rule.onAllNodes((hasText("Copy title") and hasSetTextAction()) and isEnabled()).fetchSemanticsNodes().isNotEmpty()}
        input("Copy title","Transport copy");recreate();waitText("Copy title")
        rule.onNode(hasText("Copy title") and hasSetTextAction()).assert(hasText("Transport copy"))
        if(android.os.Build.VERSION.SDK_INT>=37 && androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("capturePhaseSixScreenshots")=="true") {
            rule.runOnUiThread {rule.activity.window.insetsController?.hide(android.view.WindowInsets.Type.ime())}
            rule.waitForIdle();healthyWindow();PhaseSixScreenshots.capture("phase6-duplicate-dialog.png")
        }
        click("Create independent copy",false)
        waitText("Transport copy");click("Open content");waitText("Record reading")
        val after=runBlocking(Dispatchers.IO){deps.repository().snapshot()};assertEquals(3,after.notes.size);assertEquals(original,after.notes.single {it.id=="n"})
        val copied=after.notes.single {it.title=="Transport copy"};assertNotEquals(original.id,copied.id);assertEquals(original.markdown,copied.markdown);assertEquals(original.tags,copied.tags)
    }

    @Test fun recreationWhileCopyWaitsForStorageOpensOneCommittedCopy(){
        openSearch();input("Search titles and content","Transport note");waitText("View Transport note");click("View Transport note");waitText("Duplicate collection");click("Duplicate collection")
        rule.waitUntil(30000){rule.onAllNodes((hasText("Copy title") and hasSetTextAction()) and isEnabled()).fetchSemanticsNodes().isNotEmpty()}
        input("Copy title","Interrupted copy")
        val acquired=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>();val scope=CoroutineScope(Dispatchers.IO+SupervisorJob())
        val blocker=scope.launch {deps.database().withTransaction {acquired.complete(Unit);release.await()}}
        runBlocking {withTimeout(10000){acquired.await()}}
        try {
            click("Create independent copy",false);recreate();waitText("Copy title")
            rule.onNodeWithText("Create independent copy").assertIsNotEnabled()
            release.complete(Unit);waitText("Interrupted copy");click("Open content");waitText("Record reading")
            val after=runBlocking(Dispatchers.IO){deps.repository().snapshot()};val copies=after.notes.filter {it.title=="Interrupted copy"}
            assertEquals(1,copies.size);assertEquals(1,after.workspace.copies.count {it.created==ContentRef(ContentKind.NOTE,copies.single().id)})
        }finally{release.complete(Unit);runBlocking {blocker.join()};scope.cancel()}
    }

    @Test fun readerDeletionFinishesInTheCurrentActivityAfterWaitingForStorage(){
        openSearch();input("Search titles and content","Transport note");waitText("View Transport note");click("View Transport note");click("Open content");waitText("Record reading")
        click("Manage");click("Delete",false);waitText("Move to Trash?")
        rule.waitUntil(30000){rule.onAllNodes(hasText("Move to Trash") and hasClickAction() and isEnabled()).fetchSemanticsNodes().isNotEmpty()}
        val acquired=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>();val scope=CoroutineScope(Dispatchers.IO+SupervisorJob())
        val blocker=scope.launch {deps.database().withTransaction {acquired.complete(Unit);release.await()}}
        runBlocking {withTimeout(10000){acquired.await()}}
        try {click("Move to Trash",false);recreate();waitText("Move to Trash?");rule.onNodeWithText("Move to Trash").assertIsNotEnabled()
            release.complete(Unit);waitText("Content unavailable")
            val pack=runBlocking(Dispatchers.IO){deps.repository().snapshot()};assertFalse(pack.notes.any {it.id=="n"});assertEquals(1,pack.workspace.trash.count {it.root==ContentRef(ContentKind.NOTE,"n")})
        }finally{release.complete(Unit);runBlocking {blocker.join()};scope.cancel()}
    }
    @Test fun restorationCompletesOnceAfterRecreationWhileTheWriterIsBlocked(){
        val recovery=com.studyapp.android.data.RecoveryRepository(deps.database(),deps.repository())
        runBlocking(Dispatchers.IO){val ref=ContentRef(ContentKind.NOTE,"n");recovery.delete(ref,recovery.preview(ref).definitionVersion(),"note-delete",200)}
        click("Settings",false);waitText("Trash & recovery");click("Trash & recovery");waitText("Restore Transport note");click("Restore Transport note");waitText("Restore snapshot")
        val acquired=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>();val scope=CoroutineScope(Dispatchers.IO+SupervisorJob())
        val blocker=scope.launch {deps.database().withTransaction {acquired.complete(Unit);release.await()}}
        runBlocking {withTimeout(10000){acquired.await()}}
        try {click("Restore snapshot",false);recreate();waitText("Restore snapshot");rule.onNodeWithText("Restore snapshot").assertIsNotEnabled()
            release.complete(Unit);waitText("Trash is empty")
            val pack=runBlocking(Dispatchers.IO){deps.repository().snapshot()};assertEquals(1,pack.notes.count {it.id=="n"});assertEquals(1,pack.workspace.recoveryEvents.count {it.action==RecoveryAction.RESTORE})
        }finally{release.complete(Unit);runBlocking {blocker.join()};scope.cancel()}
    }
    @Test fun missingParentsRequireAnExplicitAccessibleChoiceBeforeRecreation(){
        val recovery=com.studyapp.android.data.RecoveryRepository(deps.database(),deps.repository())
        val original=runBlocking(Dispatchers.IO){val p=deps.repository().snapshot();val ref=ContentRef(ContentKind.NOTE,"n");recovery.delete(ref,recovery.preview(ref).definitionVersion(),"note-delete",200);deps.repository().deleteSubject("s");val parent=deps.repository().snapshot().workspace.trash.single {it.root.kind==ContentKind.SUBJECT};recovery.purge(parent.id,"purge-parent",300);p}
        click("Settings",false);waitText("Trash & recovery");click("Trash & recovery");waitText("Restore Transport note");click("Restore Transport note");click("Restore snapshot",false)
        rule.waitUntil(30000){rule.onAllNodes(hasText("A required subject is missing.",substring=true)).fetchSemanticsNodes().isNotEmpty()}
        assertTrue(runBlocking(Dispatchers.IO){deps.repository().snapshot().notes.isEmpty()})
        val choice=hasText("Recreate missing folders, collections and playlist tracks") and isToggleable()
        rule.onNode(choice).performClick();rule.onNode(choice).assertIsOn();assertTrue(rule.onNode(choice).fetchSemanticsNode().boundsInRoot.height>=48f*context.resources.displayMetrics.density-0.5f);recreate();waitText("Restore snapshot");rule.onNode(choice).assertIsOn()
        click("Restore snapshot",false);waitText("Trash is empty")
        val after=runBlocking(Dispatchers.IO){deps.repository().snapshot()};assertEquals(original.subjects,after.subjects);assertEquals(original.chapters,after.chapters);assertEquals(listOf(original.notes.single {it.id=="n"}),after.notes);assertTrue(after.decks.isEmpty());assertEquals(2,after.workspace.recoveryEvents.single {it.action==RecoveryAction.RESTORE}.recreated)
    }


    @Test fun explicitRemovalRequiresAcknowledgementAndCancelKeepsContent(){
        openSearch();input("Search titles and content","Transport note");waitText("View Transport note");click("View Transport note")
        click("Move to Trash");waitText("Move to Trash?");click("More removal options",false)
        waitText("Delete without Trash");rule.onNodeWithText("Delete without Trash").assertIsNotEnabled()
        click("Cancel",false);assertTrue(runBlocking(Dispatchers.IO){deps.repository().snapshot().notes.any {it.id=="n"}})
        click("Move to Trash");waitText("Move to Trash?");click("More removal options",false)
        click("I understand this skips Trash and cannot be undone in this library.",false)
        recreate();waitText("Delete without Trash");rule.onNodeWithText("Delete without Trash").assertIsEnabled()
        click("Delete without Trash",false);waitText("Trash is empty")
        val saved=runBlocking(Dispatchers.IO){deps.repository().snapshot()};assertFalse(saved.notes.any {it.id=="n"});assertTrue(saved.workspace.trash.isEmpty());assertEquals(RecoveryAction.DELETE,saved.workspace.recoveryEvents.single().action)
    }
    @Test fun fullTrashOffersScopedExportAndDoesNotDiscardOlderSnapshots(){
        runBlocking(Dispatchers.IO){val p=deps.repository().snapshot();val sample=RecoverySnapshots.capture(p,ContentRef(ContentKind.NOTE,"other"),100,"sample");WorkspaceRepository(deps.database(),deps.repository()).update {it.copy(trash=(1..100).map {sample.copy(id="retained-$it")})}}
        openSearch();input("Search titles and content","Transport note");waitText("View Transport note");click("View Transport note");click("Move to Trash")
        waitText("Trash is full.");waitText("Export selected content");rule.onNodeWithText("Delete without Trash").assertIsNotEnabled()
        PhaseSixScreenshots.capture("phase6-full-trash-removal.png");click("Cancel",false)
        val p=runBlocking(Dispatchers.IO){deps.repository().snapshot()};assertEquals(100,p.workspace.trash.size);assertEquals(2,p.notes.size)
    }
    @Test fun cardTagsSaveIndividuallyAndSurviveRecreationWithoutChangingTheCard(){
        val before=runBlocking(Dispatchers.IO){deps.repository().snapshot().decks.single()}
        openSearch();input("Search titles and content","particles");waitText("View Cell deck · Card 1");click("View Cell deck · Card 1");click("Edit tags")
        waitText("Card tags");input("New card tag","Commute revision",false);click("Add card tag",false)
        rule.waitUntil(30000){runBlocking(Dispatchers.IO){ContentCatalog.ownTags(deps.repository().snapshot(),ContentRef(ContentKind.CARD,"c"))==listOf("Commute revision")}}
        recreate();waitText("Commute revision");click("Remove tag",false)
        rule.waitUntil(30000){runBlocking(Dispatchers.IO){ContentCatalog.ownTags(deps.repository().snapshot(),ContentRef(ContentKind.CARD,"c")).isEmpty()}}
        click("Done",false);assertEquals(before,runBlocking(Dispatchers.IO){deps.repository().snapshot().decks.single()})
    }
}
