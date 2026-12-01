package com.studyapp.android

import android.content.Context
import android.accessibilityservice.AccessibilityService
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
import org.junit.runner.RunWith
import kotlin.time.Duration.Companion.minutes

@RunWith(AndroidJUnit4::class) class StudyPrintingUiTest {
    @get:Rule val rule=createAndroidComposeRule<MainActivity>(ComposeUiTestConfig(testTimeout=3.minutes))
    private val context get()=ApplicationProvider.getApplicationContext<Context>()
    private fun waitText(text:String){
        try{rule.waitUntil(30000){runCatching {rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()}.getOrDefault(false)}}
        catch(failure:Throwable){
            val automation=InstrumentationRegistry.getInstrumentation().uiAutomation
            android.util.Log.e("PrintUiFailure","Expected $text; active owner: ${automation.rootInActiveWindow?.packageName}")
            runCatching {rule.onRoot(useUnmergedTree=true).printToString()}.getOrNull()?.chunked(3000)?.forEach {android.util.Log.d("PrintUiFailure",it)}
            val capture=automation.executeShellCommand("screencap -p /data/local/tmp/print-ui-failure.png")
            android.os.ParcelFileDescriptor.AutoCloseInputStream(capture).use {it.readBytes()}
            throw failure
        }
    }
    private fun click(text:String){rule.onNode(hasText(text) and hasClickAction() and !hasSetTextAction()).performScrollTo().performClick()}
    @Before fun setup():Unit=runBlocking(Dispatchers.IO){
        val deps=EntryPointAccessors.fromApplication(context,TestDependencies::class.java)
        deps.database().clearAllTables();EntryPointAccessors.fromApplication(context,ReminderDependencies::class.java).settings().update {Preferences(theme=ThemeMode.LIGHT)}
        deps.repository().save(Subject("print-subject","Print science"))
        deps.content().save(Note("print-note","print-subject",title="Printable note",markdown="# Recall\n\nA useful formula: \\[\\frac{a}{b}\\]"))
    }
    @Test fun notePrintControlsValidateRangeRestorePreviewAndLaunchAndroidPrinting(){
        waitText("Print science");click("Print science");click("Notes");click("Printable note");click("Print / Save as PDF")
        waitText("First item");rule.onNodeWithText("Include answers").assertDoesNotExist()
        rule.onNode(hasText("Last item") and hasSetTextAction()).performTextReplacement("2")
        rule.onNodeWithText("Prepare print preview").assertIsNotEnabled()
        rule.onNode(hasText("Last item") and hasSetTextAction()).performTextReplacement("1")
        rule.onNodeWithText("Prepare print preview").performClick()
        rule.waitUntil(30000){rule.onAllNodes(hasText("Open Android print") and isEnabled()).fetchSemanticsNodes().isNotEmpty()}
        rule.activityRule.scenario.recreate()
        rule.waitUntil(30000){rule.onAllNodes(hasText("Open Android print") and isEnabled()).fetchSemanticsNodes().isNotEmpty()}
        rule.mainClock.advanceTimeBy(500);rule.waitForIdle();PhaseSixScreenshots.capture("phase6-print-preview.png")
        rule.onNodeWithText("Open Android print").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick){click->click();click()}
        val automation=InstrumentationRegistry.getInstrumentation().uiAutomation
        try {rule.waitUntil(30000){automation.rootInActiveWindow?.packageName?.toString()=="com.android.printspooler"}}
        finally{automation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)}
        waitText("Close print preview")
        rule.onNodeWithText("Close print preview").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick){it()}
        waitText("Printable note")
    }
}
