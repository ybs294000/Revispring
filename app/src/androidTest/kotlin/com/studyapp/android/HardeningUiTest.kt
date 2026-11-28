package com.studyapp.android

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.semantics.SemanticsActions
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.studyapp.android.core.ReminderDependencies
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import kotlin.time.Duration.Companion.minutes
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class HardeningUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>(ComposeUiTestConfig(testTimeout=3.minutes))
    private val deps get() = EntryPointAccessors.fromApplication(ApplicationProvider.getApplicationContext(), TestDependencies::class.java)
    private var originalScale = "1.0"
    private fun shell(command: String): String = android.os.ParcelFileDescriptor.AutoCloseInputStream(InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)).bufferedReader().use { it.readText().trim() }
    @Before fun setup() {
        originalScale = shell("settings get system font_scale")
        runBlocking {
            deps.noteEditors().resetForTests();deps.database().clearAllTables()
            EntryPointAccessors.fromApplication(ApplicationProvider.getApplicationContext(), ReminderDependencies::class.java).settings().update { Preferences() }
            deps.repository().save(Subject("subject", "Biology"))
            deps.content().save(Note("note", "subject", title = "Cell notes", markdown = "Original body"), 1000)
            val s = deps.content().startSession(null, "Focus cells", 0, SessionKind.FOCUS, 1000)
            deps.content().changeSession(s.id, 2000) { SessionEngine.finish(it, 2000) }
        }
        waitFor("Biology")
    }
    @After fun restore() {
        shell("settings put system font_scale ${originalScale.toFloatOrNull() ?: 1f}")
        rule.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
    private fun recreate(){lateinit var old:MainActivity;rule.runOnUiThread {old=rule.activity;old.recreate()};rule.waitUntil(30000){var ready=false;rule.runOnUiThread {ready=androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).any {it is MainActivity && it!==old}};ready}}
    private fun waitFor(text: String) { rule.waitUntil(15000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() } }
    private fun click(text: String) { rule.waitUntil(15000) { rule.onAllNodes(hasText(text) and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }; rule.onNode(hasText(text) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick) { it() } }
    private fun edit(label: String, value: String) { rule.waitUntil(15000){rule.onAllNodes(hasText(label) and hasSetTextAction() and isEnabled()).fetchSemanticsNodes().isNotEmpty()};rule.onNode(hasText(label) and hasSetTextAction()).performScrollTo().performTextReplacement(value) }
    private fun hideKeyboard() { rule.runOnIdle { rule.activity.currentFocus?.clearFocus(); androidx.core.view.WindowCompat.getInsetsController(rule.activity.window, rule.activity.window.decorView).hide(androidx.core.view.WindowInsetsCompat.Type.ime()) } }
    @Test fun noteDiscardDialogAndDraftSurviveActivityRecreation() {
        click("Biology"); click("Notes"); click("Cell notes"); click("Edit")
        edit("Markdown content", "A durable draft")
        rule.onNodeWithText("Cancel").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        waitFor("Leave editor?"); recreate(); waitFor("Leave editor?")
        rule.onNode(hasText("Continue editing") and hasClickAction() and hasAnyAncestor(isDialog())).performSemanticsAction(SemanticsActions.OnClick) { it() }
        rule.onNode(hasSetTextAction() and hasText("Markdown content")).assert(hasText("A durable draft"))
        rule.onNodeWithText("Save").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { action -> action(); action() }
        rule.waitUntil(10000) { runBlocking { deps.repository().snapshot().notes.single().markdown == "A durable draft" } }
        waitFor("Record reading")
    }
    @Test fun toolbarBackProtectsReflectionAndDialogSurvivesRecreation() {
        click("Today"); click("Focus cells"); edit("Next step", "Review ATP"); hideKeyboard(); click("Back")
        waitFor("Discard reflection changes?"); rule.activityRule.scenario.recreate(); waitFor("Discard reflection changes?")
        click("Cancel")
        rule.onNodeWithText("Save reflection").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        rule.waitUntil(10000) { runBlocking { deps.repository().snapshot().sessions.single().reflection?.nextStep == "Review ATP" } }
        click("Back"); waitFor("Your plan")
    }
    @Test fun largeFontHistoryAndLandscapeReflectionControlsStayUsable() {
        shell("settings put system font_scale 2.0"); rule.activityRule.scenario.recreate()
        rule.waitUntil(10000) { rule.activity.resources.configuration.fontScale >= 1.9f }
        click("Navigate · Library"); click("History")
        listOf("Quizzes", "Reviews", "Sessions").forEach { label ->
            val node = rule.onNode(hasText(label) and hasClickAction()).assertIsDisplayed().fetchSemanticsNode()
            val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
            assertTrue("$label clipped horizontally", node.boundsInRoot.left >= root.left && node.boundsInRoot.right <= root.right)
        }
        click("Sessions"); click("Focus cells"); edit("Next step", "A landscape draft")
        rule.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        rule.waitUntil(15000) { rule.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE }
        waitFor("Session complete")
        rule.onNode(hasSetTextAction() and hasText("Next step")).performScrollTo().assert(hasText("A landscape draft"))
        rule.onNode(hasText("5") and hasClickAction()).performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        rule.onNodeWithText("Save reflection").performScrollTo().assertIsDisplayed().performSemanticsAction(SemanticsActions.OnClick) { it() }
        rule.waitUntil(10000) { runBlocking { deps.repository().snapshot().sessions.single().reflection?.feeling == 5 } }
    }
    @Test fun disablingRevisionPreservesTheDueOnlyReminderChoice() {
        click("Settings")
        rule.onNodeWithContentDescription("Spaced revision").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        val settings = EntryPointAccessors.fromApplication(ApplicationProvider.getApplicationContext(), ReminderDependencies::class.java).settings()
        rule.waitUntil(10000) { runBlocking { !settings.preferences.first().revisionEnabled } }
        assertTrue(runBlocking { settings.preferences.first().dueOnlyReminder })
    }

    @Test fun timerPrecisionAccessHasAnExplicitAndroidSettingsAction() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        if (android.os.Build.VERSION.SDK_INT >= 33) instrumentation.uiAutomation.grantRuntimePermission(rule.activity.packageName, android.Manifest.permission.POST_NOTIFICATIONS)
        click("Settings")
        rule.onNodeWithContentDescription("Timer-completion notifications").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        val settings = EntryPointAccessors.fromApplication(ApplicationProvider.getApplicationContext(), ReminderDependencies::class.java).settings()
        rule.waitUntil(10000) { runBlocking { settings.preferences.first().timerNotifications } }
        if (android.os.Build.VERSION.SDK_INT >= 31 && !com.studyapp.android.core.TimerAlarms.precise(rule.activity)) {
            val monitor = android.app.Instrumentation.ActivityMonitor(android.content.IntentFilter(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply { addDataScheme("package") }, android.app.Instrumentation.ActivityResult(android.app.Activity.RESULT_CANCELED, null), true)
            instrumentation.addMonitor(monitor)
            try {
                rule.onNodeWithText("Allow precise timer alerts").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
                assertEquals(1, monitor.hits)
            } finally { instrumentation.removeMonitor(monitor) }
        }
        assertTrue(runBlocking { settings.preferences.first().timerNotifications })
    }

    @Test fun paletteSurvivesRecreationAndPermissionsPageIsOptional() {
        rule.onNodeWithText("Revispring").assertDoesNotExist()
        click("Settings")
        click("Forest · soft green")
        val settings = EntryPointAccessors.fromApplication(ApplicationProvider.getApplicationContext(), ReminderDependencies::class.java).settings()
        rule.waitUntil(10000) { runBlocking { settings.preferences.first().palette == ColorPalette.FOREST } }
        rule.activityRule.scenario.recreate()
        waitFor("Forest · soft green")
        rule.onNodeWithText("Forest · soft green").assertIsSelected()
        click("Permissions & device access")
        waitFor("Notifications")
        rule.onNodeWithText("Open notification settings").assertIsDisplayed()
        assertFalse(runBlocking { settings.preferences.first().timerNotifications })
        assertFalse(runBlocking { settings.preferences.first().reminders })
        click("Back")
        waitFor("Make it yours")
    }

}
