package com.studyapp.android

import android.content.Context
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.studyapp.android.core.ReminderDependencies
import com.studyapp.android.data.DocumentRepository
import com.studyapp.android.data.ImageStorage
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import kotlin.time.Duration.Companion.minutes

@RunWith(AndroidJUnit4::class) class DocumentUiTest {
    @get:Rule val rule=createAndroidComposeRule<MainActivity>(ComposeUiTestConfig(testTimeout=3.minutes))
    private val context get()=ApplicationProvider.getApplicationContext<Context>()
    private val deps get()=EntryPointAccessors.fromApplication(context,TestDependencies::class.java)
    @Before fun setup(): Unit=runBlocking(Dispatchers.IO) {
        deps.database().clearAllTables();EntryPointAccessors.fromApplication(context,ReminderDependencies::class.java).settings().update {Preferences()}
        deps.repository().save(Subject("s","Document science"));deps.repository().save(Chapter("u","s","Cells"));deps.content().save(Deck("deck","s","u","Recall deck"))
        val asset=deps.attachments().import(PdfFixture.bytes().inputStream(),"Study.pdf",AttachmentKind.PDF)
        DocumentRepository(deps.database(),deps.repository(),deps.workspace(),deps.content()).add(asset,StudyDocument("doc","s","u","Study PDF",asset.id))
    }
    private fun waitText(text: String){rule.waitUntil(30000){rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()}}
    private fun show(matcher: SemanticsMatcher){rule.waitUntil(30000){
        if(rule.onAllNodes(matcher).fetchSemanticsNodes().isEmpty())runCatching {rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(matcher)}
        rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
    }}
    private fun reach(matcher: SemanticsMatcher,scroll: Boolean){
        rule.runOnUiThread {androidx.core.view.WindowCompat.getInsetsController(rule.activity.window,rule.activity.window.decorView).hide(androidx.core.view.WindowInsetsCompat.Type.ime())}
        show(matcher)
        rule.waitUntil(30000){runCatching {
            // Scrolling can recycle a lazy item's semantics node. Requery the current
            // control after the non-mutating scroll; never retry its save/click action.
            if(scroll)rule.onNode(matcher).performScrollTo()
            rule.onNode(matcher).assertIsDisplayed()
        }.isSuccess}
    }
    private fun click(text: String,scroll: Boolean=true){val match=(hasText(text) or hasContentDescription(text)) and hasClickAction() and !hasSetTextAction();reach(match,scroll);rule.onNode(match).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick){it()}}
    private fun input(label: String,value: String,scroll: Boolean=true){val match=hasText(label) and hasSetTextAction();reach(match,scroll);rule.onNode(match).performTextReplacement(value)}
    private fun open(){waitText("Document science");click("Document science");click("PDF documents");click("Study PDF");waitText("Page 1 of 3");rule.waitUntil(30000){rule.onAllNodesWithContentDescription("PDF page 1").fetchSemanticsNodes().isNotEmpty()};rule.waitForIdle()}
    @Test fun pageCheckpointsBookmarksAndRealActivityRecreationKeepTheLastPage() {
        open();click("Next page");click("Next page")
        rule.waitUntil(30000){runBlocking(Dispatchers.IO){deps.repository().snapshot().workspace.documents.single().lastPage==2}}
        click("Bookmark page");rule.waitUntil(30000){runBlocking(Dispatchers.IO){deps.repository().snapshot().workspace.documents.single().bookmarks.size==1}}
        rule.activityRule.scenario.recreate();click("Bookmarks (1)");click("Page 3");show(hasText("Page 3 of 3"));rule.onNodeWithText("Page 3 of 3").assertExists()
        click("Page 3 of 3");input("Page number (1–3)","1",false);click("Go to page",false)
        rule.waitUntil(30000){runBlocking(Dispatchers.IO){deps.repository().snapshot().workspace.documents.single().lastPage==0}}
    }
    @Test fun exactSelectionAnnotationsAndPassageNotesCardsSurviveRecreation() {
        open();click("Selection & study tools");click("Set selection bounds")
        input("Selection left percent","5");input("Selection top percent","10");input("Selection right percent","80");input("Selection bottom percent","40")
        rule.activityRule.scenario.recreate();waitText("Selection right percent");rule.onNode(hasText("Selection right percent") and hasSetTextAction()).assert(hasText("80"));click("Apply selection",false)
        // The recreated activity loads its page asynchronously behind the bounds
        // dialog. Wait for the restored viewport before scrolling into authoring tools.
        rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToIndex(0)
        rule.waitUntil(30000){rule.onAllNodesWithContentDescription("PDF page 1").fetchSemanticsNodes().isNotEmpty()}
        click("Highlight selected area");input("Highlight note (optional)","Important transport");click("Save annotation",false)
        rule.waitUntil(30000){runBlocking(Dispatchers.IO){deps.repository().snapshot().workspace.documents.single().annotations.size==1}}
        click("Add page note");input("Annotation text","Remember diffusion");click("Save annotation",false)
        rule.waitUntil(30000){runBlocking(Dispatchers.IO){deps.repository().snapshot().workspace.documents.single().annotations.size==2}}
        input("Selected passage or your excerpt","Membrane transport depends on gradients.");click("Create note from passage")
        input("Note title","Transport excerpt");click("Create note",false)
        rule.waitUntil(30000){rule.onAllNodesWithText("Note from PDF passage").fetchSemanticsNodes().isEmpty()}
        val note=runBlocking {deps.repository().snapshot().notes.single()};assertEquals("u",note.chapterId);assertEquals(listOf("doc"),note.sourceIds);assertTrue(note.markdown.contains("document:doc?page=1"))
        val images=RichText.mediaIds(note.markdown);assertEquals(1,images.size);assertNotNull(ImageStorage(context).readVerified(images.single()))
        click("Create flashcard from passage");input("Card question","What drives membrane transport?");click("Deck: Choose deck");click("Recall deck");click("Create flashcard",false)
        rule.waitUntil(30000){runBlocking(Dispatchers.IO){deps.repository().snapshot().decks.single().cards.size==1}}
        val pack=runBlocking {deps.repository().snapshot()};assertTrue(pack.decks.single().cards.single().back.contains("gradients"));assertEquals(2,pack.learningStates.size)
        assertEquals(PdfRegion(500,1000,8000,4000),pack.workspace.documents.single().annotations.first().region)
    }
    @Test fun delayedTextExtractionCannotOverwriteAnEditedSelection() {
        open();click("Selection & study tools");click("Select whole page")
        input("Selected passage or your excerpt","Keep my excerpt")
        val extract=hasText("Use text lines in selected area") and hasClickAction()
        show(extract)
        if(android.os.Build.VERSION.SDK_INT<35){rule.onNode(extract).assertIsNotEnabled();return}
        val started=java.util.concurrent.CountDownLatch(1);val release=java.util.concurrent.CountDownLatch(1)
        val worker=Thread {deps.attachments().stable {started.countDown();check(release.await(30,java.util.concurrent.TimeUnit.SECONDS))}}.apply {isDaemon=true;start()}
        assertTrue(started.await(5,java.util.concurrent.TimeUnit.SECONDS))
        try {
            click("Use text lines in selected area");click("Set selection bounds")
            input("Selection bottom percent","20");click("Apply selection",false)
        } finally {release.countDown();worker.join(5000)}
        waitText("The page, selection or excerpt changed. Read the selected text again.")
        show(hasText("Selected passage or your excerpt") and hasSetTextAction())
        rule.onNode(hasText("Selected passage or your excerpt") and hasSetTextAction()).assert(hasText("Keep my excerpt"))
    }
    @Test fun sourcePageLinksNavigateFromRichNoteIntoTheCorrectLocalPdfPage() {
        val doc=runBlocking {deps.repository().snapshot().workspace.documents.single()}
        runBlocking {deps.content().save(DocumentStudy.note(doc,2,"A useful passage",null,"note","Source note",System.currentTimeMillis()))}
        waitText("Document science");click("Document science");click("Notes");click("Source note")
        val probe=RichViewProbe(rule)
        var view: com.studyapp.android.core.ui.RichWebView?=null
        rule.waitUntil(30000){view=probe.find("document.querySelector('a[href^=\"document:\"]')!==null");view!=null}
        probe.evaluate(view!!,"document.querySelector('a[href^=\"document:\"]').click();true")
        waitText("Page 3 of 3")
        rule.waitUntil(30000){rule.onAllNodesWithContentDescription("PDF page 3").fetchSemanticsNodes().isNotEmpty()}
        rule.mainClock.advanceTimeBy(500);rule.waitForIdle();PhaseSixScreenshots.capture("phase6-pdf-reader.png")
    }
}
