package com.studyapp.android

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.engine.*
import com.studyapp.android.core.ReminderDependencies
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlin.time.Duration.Companion.minutes
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class RecallSettingsUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>(ComposeUiTestConfig(testTimeout = 5.minutes))
    @Test fun inheritedPauseOverridesRecurrenceDraftRestorationAndScopedReviewUseRealScreens() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val deps = EntryPointAccessors.fromApplication(context, TestDependencies::class.java)
        val reminders = EntryPointAccessors.fromApplication(context, ReminderDependencies::class.java)
        val subject = Subject("recall-class", "Recall classroom")
        val unit = Chapter("recall-unit", subject.id, "Cells")
        val deck = Deck("recall-deck", subject.id, unit.id, "Recall cards", listOf(Flashcard("recall-card", "Cell?", "A unit of life")))
        runBlocking(Dispatchers.IO) { deps.database().clearAllTables(); reminders.settings().update { Preferences() }; deps.repository().save(subject); deps.repository().save(unit); deps.content().save(deck, 1000) }
        fun click(text: String) {
            val matcher = hasText(text) and hasClickAction()
            rule.waitUntil(30000) { rule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() || rule.onAllNodes(hasScrollToNodeAction()).fetchSemanticsNodes().isNotEmpty() }
            if (rule.onAllNodes(matcher).fetchSemanticsNodes().isEmpty()) rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(matcher)
            val node = rule.onNode(matcher)
            if (runCatching { node.assertIsDisplayed() }.isFailure) node.performScrollTo()
            node.performClick()
        }
        fun back() = rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitUntil(30000) { rule.onAllNodesWithText(subject.name).fetchSemanticsNodes().isNotEmpty() }
        click("Settings"); click("Recall schedules"); click(subject.name); click("Edit recall settings")
        rule.onNodeWithContentDescription("Pause this scope").performClick().assertIsOn()
        rule.activityRule.scenario.recreate()
        rule.onNodeWithContentDescription("Pause this scope").assertIsOn()
        click("Save")
        rule.waitUntil(10000) { runBlocking(Dispatchers.IO) { deps.repository().snapshot().recallPolicies.any { it.paused } } }
        rule.onNodeWithText("Review this scope").assertIsNotEnabled()
        click("Cells"); click("Recall cards"); click("1. Cell?"); click("Edit recall settings")
        rule.onNodeWithContentDescription("Review inclusion: Include").performClick()
        click("Save"); rule.onNodeWithText("Review this scope").assertIsNotEnabled()
        back(); back(); back(); click("Edit recall settings")
        rule.onNodeWithContentDescription("Pause this scope").performClick().assertIsOff()
        rule.onNodeWithContentDescription("Recurrence: Fixed interval").performScrollTo().performClick()
        val days = rule.onNode(hasSetTextAction() and hasText("Every how many days (1–3650)"))
        days.performScrollTo().performTextReplacement("0"); rule.onNodeWithText("Save").assertIsNotEnabled()
        days.performTextReplacement("3")
        rule.onNodeWithContentDescription("Notifications: Off").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Inherit reminder time").performScrollTo().performClick()
        rule.onNode(hasSetTextAction() and hasText("Reminder time (HH:mm)")).performScrollTo().performTextReplacement("13:00")
        click("Save")
        rule.waitUntil(10000) { runBlocking(Dispatchers.IO) { deps.repository().snapshot().recallPolicies.any { it.scope.kind == RecallScopeKind.SUBJECT && it.recurrence?.intervalDays == 3 && it.reminderMinute == 780 && it.notifications == false } } }
        click("Review this scope"); click("Reveal answer")
        val good = hasText("Good ·", substring = true) and hasClickAction()
        rule.onNode(good).performScrollTo().performClick()
        rule.waitUntil(10000) { runBlocking(Dispatchers.IO) { deps.repository().snapshot().learningEvents.isNotEmpty() } }
        val pack = runBlocking(Dispatchers.IO) { deps.repository().snapshot() }
        val event = pack.learningEvents.single()
        assertEquals("Cell?", event.snapshot.prompt)
        assertTrue(event.nextDueAt!! > pack.learningStates.single().dueAt)
        assertEquals(2, pack.recallPolicies.size)
    }
}
