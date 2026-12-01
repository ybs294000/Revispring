package com.studyapp.android

import android.content.Context
import android.os.ParcelFileDescriptor
import android.view.KeyEvent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.studyapp.android.core.ReminderDependencies
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.time.Duration.Companion.minutes

@RunWith(AndroidJUnit4::class) class KeyboardTabletUiTest {
    @get:Rule val rule=createAndroidComposeRule<MainActivity>(ComposeUiTestConfig(testTimeout=4.minutes))
    private val context get()=ApplicationProvider.getApplicationContext<Context>()
    private val deps get()=EntryPointAccessors.fromApplication(context,TestDependencies::class.java)
    private val automation get()=InstrumentationRegistry.getInstrumentation().uiAutomation
    private fun shell(command:String)=ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use {it.readBytes().toString(Charsets.UTF_8)}
    @Before fun seed()=runBlocking(Dispatchers.IO){deps.editors().resetForTests();deps.database().clearAllTables();EntryPointAccessors.fromApplication(context,ReminderDependencies::class.java).settings().update {Preferences(onboardingComplete=true)};deps.repository().save(Subject("keyboard-subject","Reading science"));deps.content().save(Note("keyboard-note","keyboard-subject",title="A useful idea",markdown="Original note"),100)}
    @After fun cleanup()=runBlocking {deps.editors().resetForTests()}
    private fun waitText(text:String){rule.waitUntil(30000){if(rule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty())runCatching {rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(text))};rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()}}
    private fun click(text:String){waitText(text);val node=rule.onNode(hasText(text) and hasClickAction() and !hasSetTextAction());runCatching {node.performScrollTo()};node.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick){it()}}
    private fun input(label:String,text:String){waitText(label);rule.onNode(hasText(label) and hasSetTextAction()).performScrollTo().performTextReplacement(text)}
    private fun key(number:Int){
        rule.waitForIdle()
        rule.waitUntil(15000){rule.activity.hasWindowFocus()}
        automation.waitForIdle(200,5000)
        val now=android.os.SystemClock.uptimeMillis()
        for(action in listOf(KeyEvent.ACTION_DOWN,KeyEvent.ACTION_UP)){
            val event=KeyEvent(now,android.os.SystemClock.uptimeMillis(),action,KeyEvent.KEYCODE_1+number-1,0,KeyEvent.META_CTRL_ON or KeyEvent.META_ALT_ON,android.view.KeyCharacterMap.VIRTUAL_KEYBOARD,0,0,android.view.InputDevice.SOURCE_KEYBOARD)
            assertTrue(automation.injectInputEvent(event,true))
        }
        rule.waitForIdle()
    }
    @Test fun hardwareShortcutsRetainRootSearchAndDoNotNavigateOutOfEditors(){
        waitText("Reading science")
        input("Search subjects","Reading")
        key(5)
        waitText("Make it yours")
        key(1)
        waitText("Reading science")
        rule.onNode(hasText("Search subjects") and hasSetTextAction()).assert(hasText("Reading"))
        click("Reading science");click("Notes");click("A useful idea");click("Edit");input("Markdown content","Private unfinished body");key(5)
        waitText("Markdown content");rule.onAllNodesWithText("Make it yours").assertCountEquals(0);rule.onNode(hasText("Markdown content") and hasSetTextAction()).assert(hasText("Private unfinished body"))
        click("Cancel");click("Keep draft");waitText("Focus reading");assertEquals("Original note",runBlocking(Dispatchers.IO){deps.repository().snapshot().notes.single().markdown})
    }
}
