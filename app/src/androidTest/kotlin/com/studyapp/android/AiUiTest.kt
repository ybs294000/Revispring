package com.studyapp.android

import androidx.activity.compose.setContent
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.core.ReminderDependencies
import com.studyapp.android.features.ai.*
import com.studyapp.android.features.app.AppViewModel
import com.studyapp.android.features.app.ui.StudyApp
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.minutes

@RunWith(AndroidJUnit4::class) class AiUiTest {
    @get:Rule val rule=createAndroidComposeRule<MainActivity>(ComposeUiTestConfig(testTimeout=3.minutes))
    private val deps get()=EntryPointAccessors.fromApplication(ApplicationProvider.getApplicationContext(),TestDependencies::class.java)
    private val settings get()=EntryPointAccessors.fromApplication(ApplicationProvider.getApplicationContext(),ReminderDependencies::class.java).settings()
    private val calls=AtomicInteger();private val key="test-only-provider-key-not-valid"
    private lateinit var originalFactory:(java.net.URL)->javax.net.ssl.HttpsURLConnection
    @Before fun setup()=runBlocking {
        deps.ai().resetForTests();deps.editors().resetForTests()
        withContext(Dispatchers.IO){deps.database().clearAllTables();settings.update {Preferences()};deps.repository().save(Subject("ai-ui-subject","Biology"));deps.content().save(Note("ai-ui-source","ai-ui-subject",title="Cells",markdown="ATP transfers energy."));deps.content().save(Note("ai-ui-hidden","ai-ui-subject",title="Hidden",markdown="DO_NOT_SEND_THIS"))}
        val transport=deps.aiTransport() as GroqTransport;originalFactory=transport.connectionFactory
        val raw=AiAuthoring.json.encodeToString(AiOutput(1,"ATP study note",text="ATP supports cellular energy transfer."))
        val body=buildJsonObject {put("choices",buildJsonArray {add(buildJsonObject {put("finish_reason","stop");put("message",buildJsonObject {put("content",raw)})})})}.toString()
        transport.connectionFactory={url->calls.incrementAndGet();AiFakeConnection(url,body=body.toByteArray(Charsets.UTF_8))}
    }
    @After fun cleanup()=runBlocking {deps.ai().resetForTests();(deps.aiTransport() as GroqTransport).connectionFactory=originalFactory}
    private fun healthy(){val root=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.rootInActiveWindow;assertTrue("System error dialog blocks app",root?.findAccessibilityNodeInfosByViewId("android:id/aerr_wait").isNullOrEmpty())}
    private fun waitText(text:String){rule.waitUntil(30000){if(rule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty())runCatching {rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(text))};rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()}}
    private fun click(text:String){healthy();waitText(text);val match=hasText(text) and hasClickAction() and !hasSetTextAction();runCatching {rule.onNode(match).performScrollTo()};rule.onNode(match).performSemanticsAction(SemanticsActions.OnClick){it()}}
    private fun input(label:String,text:String){waitText(label);val match=hasText(label) and hasSetTextAction();rule.onNode(match).performScrollTo().performTextReplacement(text)}
    private fun toggle(label:String){val node=rule.onNodeWithContentDescription(label);node.performScrollTo();node.performSemanticsAction(SemanticsActions.OnClick){it()}}
    private fun recreate(){lateinit var old:MainActivity;rule.runOnUiThread {old=rule.activity;old.recreate()};rule.waitUntil(30000){var ready=false;rule.runOnUiThread {ready=androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).any {it is MainActivity && it!==old}};ready}}
    private fun openAi(){waitText("Biology");click("Settings");click("Optional AI assistant (BYOK)");waitText("Online AI is off")}
    private fun configure(){toggle("I am 18 or older and eligible to use Groq");toggle("I accept the provider terms and selected-text processing");input("Groq API key",key);toggle("Enable online AI");click("Apply AI settings");waitText("Online AI is enabled");click("Hide AI settings")}
    private fun composer(){click("Choose destination subject");click("Biology");input("What should the AI help with?","Explain ATP clearly");click("Choose source text · 0/5");click("Note / sheet: Cells")}
    private fun snapshot()=runBlocking(Dispatchers.IO){deps.repository().snapshot()}

    @Test fun unsavedProviderKeyDoesNotEnterTheSavedStateRegistry(){
        lateinit var registry:SaveableStateRegistry
        rule.runOnUiThread {val vm=ViewModelProvider(rule.activity)[AppViewModel::class.java];rule.activity.setContent {val current=LocalSaveableStateRegistry.current;SideEffect {registry=requireNotNull(current)};StudyApp(vm)}}
        openAi();input("Groq API key",key)
        var saved="";rule.runOnUiThread {saved=registry.performSave().toString()};assertFalse("Provider key entered saved-state registry",saved.contains(key))
        assertEquals(0,calls.get())
    }
    @Test fun secureKeyEntryReviewExplicitSendRotationAndCanonicalSave(){
        openAi();input("Groq API key",key)
        recreate();waitText("Groq API key");rule.onNode(hasText("Groq API key") and hasSetTextAction()).assertTextEquals("Groq API key","")
        configure();composer();click("Review request before sending");waitText("Review what will be sent")
        assertEquals(0,calls.get());val request=deps.ai().state.value.record!!.request!!;assertTrue(AiAuthoring.outgoing(request).contains("ATP transfers energy."));assertFalse(AiAuthoring.outgoing(request).contains("DO_NOT_SEND_THIS"));assertEquals("",request.profileText)
        healthy();PhaseSixScreenshots.capture("phase6-ai-send-preview.png")
        click("Send reviewed request");waitText("Review generated result");assertEquals(1,calls.get());assertEquals(2,snapshot().notes.size)
        recreate();waitText("Review generated result");click("Save result to library");waitText("Saved to your library");assertEquals(3,snapshot().notes.size);assertEquals(1,snapshot().workspace.aiSaves.size)
        healthy();PhaseSixScreenshots.capture("phase6-ai-saved-result.png");assertEquals(1,calls.get());click("Open saved note");waitText("ATP study note")
    }
    @Test fun localProfilePersistsAndOnlyExplicitInclusionEntersTheFrozenPreview(){
        waitText("Biology");click("Settings");click("AI study profile");input("Course or qualification","Biology honours");input("Preferred explanation style","Hints before answers");click("Save study profile")
        rule.waitUntil(15000){runBlocking(Dispatchers.IO){settings.preferences.first().aiStudyProfile.course=="Biology honours"}}
        recreate();waitText("AI study profile");rule.onNode(hasText("Course or qualification") and hasSetTextAction()).assertTextContains("Biology honours")
        click("Back");click("Optional AI assistant (BYOK)");waitText("Online AI is off");configure();composer();toggle("Include my study profile");click("Review request before sending");waitText("Review what will be sent")
        val frozen=deps.ai().state.value.record!!.request!!;assertTrue(frozen.profileText.contains("Biology honours"));assertTrue(frozen.profileText.contains("Hints before answers"));assertEquals(0,calls.get())
        runBlocking(Dispatchers.IO){settings.update {it.copy(aiStudyProfile=AiStudyProfile())}}
        recreate();waitText("Review what will be sent");assertEquals(frozen,deps.ai().state.value.record!!.request)
        click("Send reviewed request");waitText("Review generated result");click("Edit generated JSON");input("Generated JSON","{broken");click("Validate edited result");waitText("This output is not a valid result for the selected task. Check its JSON fields and content limits.")
        rule.onNodeWithText("Save result to library").assertIsNotEnabled();assertEquals(2,snapshot().notes.size)
        recreate();waitText("Review generated result");assertEquals("{broken",deps.ai().state.value.record!!.outputText);assertEquals(1,calls.get())
    }
    @Test fun numericalQuizPreviewShowsToleranceAndOpensTheSavedQuizWithFrozenDefaults(){
        val defaults=QuizConfig(marking=Marking(correct=2000,wrong=-500),totalSeconds=600)
        runBlocking(Dispatchers.IO){settings.update {it.copy(defaults=defaults)}}
        val output=AiOutput(1,"Numerical practice",items=listOf(AiItem("Approximate pi",answer="3.14",type=QuestionType.NUMERICAL,absoluteTolerance="0.01")))
        val body=buildJsonObject {put("choices",buildJsonArray {add(buildJsonObject {put("finish_reason","stop");put("message",buildJsonObject {put("content",AiAuthoring.json.encodeToString(output))})})})}.toString()
        (deps.aiTransport() as GroqTransport).connectionFactory={url->calls.incrementAndGet();AiFakeConnection(url,body=body.toByteArray(Charsets.UTF_8))}
        openAi();configure();composer();click("Generate notes");click("Generate quiz");input("Number of items (1–10)","1")
        click("Review request before sending");waitText("Review what will be sent");assertEquals(defaults,deps.ai().state.value.record!!.request!!.quizConfig)
        click("Send reviewed request");waitText("Absolute tolerance: 0.01 · Relative tolerance: 0");click("Save result to library");waitText("Saved to your library")
        click("Open saved quiz");waitText("Numerical practice")
        val quiz=snapshot().quizzes.single();assertEquals(defaults,quiz.config);assertTrue(Grading.question(quiz.questions.single(),Answer(text="3.145"),quiz.config).correct);assertEquals(1,calls.get())
    }
}
