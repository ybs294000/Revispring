package com.studyapp.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Parcel
import androidx.activity.compose.setContent
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.ui.semantics.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.core.ReminderDependencies
import com.studyapp.android.data.*
import com.studyapp.android.features.app.AppViewModel
import com.studyapp.android.features.app.ui.StudyApp
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.time.Duration.Companion.minutes

@RunWith(AndroidJUnit4::class) class CardDraftUiTest {
    @get:Rule val rule=createAndroidComposeRule<MainActivity>(ComposeUiTestConfig(testTimeout=3.minutes))
    private val app get()=ApplicationProvider.getApplicationContext<Context>()
    private val deps get()=EntryPointAccessors.fromApplication(app,TestDependencies::class.java)
    private val original=Flashcard("card-ui-card","Energy?","ATP")
    private val deck=Deck("card-ui-deck","card-ui-subject",title="Cells",cards=listOf(original))
    @Before fun setup()=runBlocking(Dispatchers.IO){
        deps.editors().resetForTests();deps.database().clearAllTables()
        EntryPointAccessors.fromApplication(app,ReminderDependencies::class.java).settings().update {Preferences(shuffleCards=false)}
        deps.repository().save(Subject("card-ui-subject","Biology"));deps.content().save(deck,100);deps.content().save(deck.copy(id="card-ui-dest",title="Rescue deck",cards=emptyList()),100)
    }
    @After fun cleanup()=runBlocking {deps.editors().resetForTests()}
    private fun waitText(text:String){rule.waitUntil(30000){if(rule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty())runCatching {rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(text))};rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()}}
    private fun healthy(){val root=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.rootInActiveWindow;assertTrue("System error dialog blocks app",root?.findAccessibilityNodeInfosByViewId("android:id/aerr_wait").isNullOrEmpty())}
    private fun click(text:String){healthy();waitText(text);val m=hasText(text) and hasClickAction() and !hasSetTextAction();runCatching {rule.onNode(m).performScrollTo()};rule.onNode(m).performSemanticsAction(SemanticsActions.OnClick){it()}}
    private fun input(label:String,text:String){waitText(label);val m=hasText(label) and hasSetTextAction();rule.waitUntil(15000){rule.onAllNodes(m and isEnabled()).fetchSemanticsNodes().isNotEmpty()};rule.onNode(m).performScrollTo().performTextReplacement(text)}
    private fun field(label:String,text:String){rule.waitUntil(15000){rule.onAllNodes(hasText(label) and hasSetTextAction()).fetchSemanticsNodes().singleOrNull()?.config?.getOrNull(SemanticsProperties.EditableText)?.text==text}}
    private fun open(){waitText("Biology");click("Biology");click("Flashcards");click("Cells");click("Edit");waitText("Card type: Basic")}
    private fun openImage(){waitText("Biology");click("Biology");click("Flashcards");click("Cells");click("Edit");waitText("Card type: Image occlusion")}
    private fun recreate(){lateinit var old:MainActivity;rule.runOnUiThread {old=rule.activity;old.recreate()};rule.waitUntil(30000){var ready=false;rule.runOnUiThread {ready=androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).any {it is MainActivity && it!==old}};ready}}
    private fun snapshot()=runBlocking(Dispatchers.IO){deps.repository().snapshot()}
    private fun drafts()=runBlocking(Dispatchers.IO){deps.editors().store.list().drafts}
    private fun settings(){repeat(5){if(rule.onAllNodesWithText("Settings").fetchSemanticsNodes().isNotEmpty()){click("Settings");return};click("Back")};error("Could not reach root settings")}
    @Test fun rawTypedAnswersSurviveRecreationKeepResumeUndoAndCanonicalSave(){
        open();input("Back","Unfinished नमस्ते 😀");rule.onNodeWithContentDescription("Typed recall").performScrollTo().performSemanticsAction(SemanticsActions.OnClick){it()};input("Accepted typed answers (one per line)"," ATP\n\nनमस्ते 😀\n")
        recreate();waitText("Accepted typed answers (one per line)");field("Accepted typed answers (one per line)"," ATP\n\nनमस्ते 😀\n");field("Back","Unfinished नमस्ते 😀")
        click("Cancel");click("Keep draft");waitText("Add card");assertEquals(original,snapshot().decks.single {it.id==deck.id}.cards.single())
        settings();click("Saved drafts");click("Resume Energy?");waitText("Front");click("Undo");field("Accepted typed answers (one per line)","");click("Redo");field("Accepted typed answers (one per line)"," ATP\n\nनमस्ते 😀\n");click("Save");waitText("Saved drafts")
        val saved=snapshot().decks.single {it.id==deck.id}.cards.single();assertNull(saved.native);assertEquals("Unfinished नमस्ते 😀",saved.back);assertEquals(listOf("ATP","नमस्ते 😀"),saved.typed!!.alternatives);assertTrue(drafts().isEmpty())
    }
    @Test fun sourceConflictCopyDestinationAndSaveSurviveBlockedWriterRecreation(){
        open();input("Back","Private answer")
        runBlocking(Dispatchers.IO){deps.content().save(deck.copy(cards=listOf(original.copy(back="External answer"))),200)}
        click("Save");waitText("Saved card group changed or was removed. Your draft is kept; save a copy or review the saved version.")
        click("Save a copy");input("Find deck for copy","Rescue");click("Rescue deck · Biology");recreate();waitText("Save card group as a copy");field("Find deck for copy","Rescue");rule.onNodeWithText("Rescue deck · Biology").assertIsSelected()
        val acquired=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>();val scope=CoroutineScope(Dispatchers.IO+SupervisorJob());val blocker=scope.launch {deps.database().withTransaction {acquired.complete(Unit);release.await()}};runBlocking {withTimeout(10000){acquired.await()}}
        try{click("Save card group copy");recreate();waitText("Saving…");rule.onNodeWithText("Saving…").assertIsNotEnabled();release.complete(Unit);waitText("Add card");waitText("Rescue deck")
            val p=snapshot();assertEquals("External answer",p.decks.single {it.id==deck.id}.cards.single().back);assertEquals("Private answer",p.decks.single {it.id=="card-ui-dest"}.cards.single().back);assertEquals(1,p.workspace.editorSaves.size);assertTrue(drafts().isEmpty())
        }finally{release.complete(Unit);runBlocking {blocker.join()};scope.cancel()}
    }
    @Test fun clozeWithoutOrdinalOneReanchorsNormalSaveIntoTheCurrentDeck(){
        open();click("Card type: Basic");click("Cloze deletions");input("Cloze text","Only {{c2::ATP}}");click("Save");waitText("Add card")
        val p=snapshot();val saved=p.decks.single {it.id==deck.id}.cards.single();assertEquals(NativeCards.id(original.id,2),saved.id);assertEquals(2,saved.native!!.variant);assertEquals(saved.id,p.workspace.editorSaves.single().created.id);assertNull(p.workspace.editorSaves.single().copyParent);assertTrue(drafts().isEmpty())
    }
    @Test fun oversizedCardTextRetainsItsUnicodeTailOutsideSavedState(){
        lateinit var registry:SaveableStateRegistry
        rule.runOnUiThread {val vm=ViewModelProvider(rule.activity)[AppViewModel::class.java];rule.activity.setContent {val current=LocalSaveableStateRegistry.current;SideEffect {registry=requireNotNull(current)};StudyApp(vm)}}
        open();val front="f".repeat(20001)+" CARD-FRONT-नमस्ते-😀";val back="b".repeat(40001)+" CARD-BACK-😀";input("Front",front);input("Back",back)
        rule.waitUntil(30000){drafts().single().draft.text.current.contains("CARD-BACK")}
        var size=0;rule.runOnUiThread {val parcel=Parcel.obtain();try{parcel.writeMap(registry.performSave());size=parcel.dataSize()}finally{parcel.recycle()}};assertTrue("Card text leaked into saved state: $size bytes",size<32768)
        click("Save");waitText("Use a card front of 1–20,000 characters. Your draft text is kept.");field("Front",front);field("Back",back);assertEquals(original,snapshot().decks.single {it.id==deck.id}.cards.single())
        click("Cancel");click("Keep draft");waitText("Add card");assertTrue(drafts().single().draft.text.current.contains("CARD-BACK"))
    }
    @Test fun imageRegionRawDigitsSurviveRotationAndGenerateTheReviewedMask(){
        runBlocking(Dispatchers.IO){
            val bitmap=Bitmap.createBitmap(100,80,Bitmap.Config.ARGB_8888).apply {eraseColor(Color.GREEN)};val bytes=try{ByteArrayOutputStream().also {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}.toByteArray()}finally{bitmap.recycle()}
            val images=ImageStorage(app);val asset=images.importLeased(bytes.inputStream(),"Diagram.png","card-ui-fixture");val plan=OcclusionRenderer(images,app).prepare(ImageOcclusion(asset.id,listOf(OcclusionRegion(1,2500,2500,7500,7500,"Nucleus"))),"card-ui-fixture")
            deps.content().save(deck.copy(cards=NativeCards.generate(NativeCardSource("image-group",NativeCardMode.IMAGE_OCCLUSION,"Identify","",occlusion=plan))),100);images.releaseLease("card-ui-fixture")
        }
        openImage();click("Adjust region 1");input("Left percent","-");recreate();waitText("Adjust region 1");field("Left percent","-");click("Apply region");waitText("Enter valid left percent");healthy();PhaseSixScreenshots.capture("phase6-card-region-draft.png")
        input("Left percent","12.50");click("Apply region");click("Save");waitText("Add card");val plan=snapshot().decks.single {it.id==deck.id}.cards.single().native!!.occlusion!!;assertEquals(1250,plan.regions.single().left);assertNotNull(ImageStorage(app).readVerified(plan.maskedImages.getValue(1)))
    }
    @Test fun audioBoundsUsePrivateRawDigitsThroughRotationAndSaveExactMilliseconds(){
        runBlocking(Dispatchers.IO){
            val data=64000;val bytes=ByteBuffer.allocate(44+data).order(ByteOrder.LITTLE_ENDIAN).apply {put("RIFF".toByteArray());putInt(36+data);put("WAVEfmt ".toByteArray());putInt(16);putShort(1);putShort(1);putInt(8000);putInt(16000);putShort(2);putShort(16);put("data".toByteArray());putInt(data)}.array()
            val asset=deps.attachments().import(bytes.inputStream(),"Recall.wav",AttachmentKind.AUDIO);deps.workspace().update {it.copy(attachments=listOf(asset))};deps.content().save(deck.copy(cards=listOf(original.copy(frontAudio=CardAudio(asset.id,1000,3000,"Recall excerpt")))),100)
        }
        open();click("Edit Front audio bounds");input("Front audio start (seconds)","-");input("Front audio end (seconds)","2.500");recreate();waitText("Edit Front audio bounds");field("Front audio start (seconds)","-");field("Front audio end (seconds)","2.500");click("Apply bounds");waitText("Enter valid start seconds")
        input("Front audio start (seconds)","1.125");click("Apply bounds");click("Save");waitText("Add card");val cue=snapshot().decks.single {it.id==deck.id}.cards.single().frontAudio!!;assertEquals(1125L,cue.startMs);assertEquals(2500L,cue.endMs)
    }
}
