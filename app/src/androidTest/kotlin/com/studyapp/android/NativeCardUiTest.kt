package com.studyapp.android

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.core.ReminderDependencies
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class NativeCardUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val deps get() = EntryPointAccessors.fromApplication(context, TestDependencies::class.java)
    @Before fun seed(): Unit = runBlocking(Dispatchers.IO) {
        deps.editors().resetForTests();deps.database().clearAllTables()
        EntryPointAccessors.fromApplication(context, ReminderDependencies::class.java).settings().update { Preferences(shuffleCards = false) }
        deps.repository().save(Subject("s", "Native science")); deps.content().save(Deck("d", "s", title = "Native cards"))
    }
    private fun waitText(text: String) { rule.waitUntil(30000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() } }
    private fun click(text: String) {
        val match = (hasText(text) or hasContentDescription(text)) and hasClickAction() and !hasSetTextAction()
        rule.waitUntil(30000){if(rule.onAllNodes(match).fetchSemanticsNodes().isEmpty())runCatching {rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(match)};rule.onAllNodes(match).fetchSemanticsNodes().isNotEmpty()}
        rule.onNode(match).performScrollTo().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() }
    }
    private fun input(label:String,value:String){val match=hasText(label) and hasSetTextAction();rule.waitUntil(30000){rule.onAllNodes(match and isEnabled()).fetchSemanticsNodes().isNotEmpty()};rule.onNode(match).performScrollTo().performTextReplacement(value)}
    private fun open() { waitText("Native science"); click("Native science"); click("Flashcards"); click("Native cards") }
    private fun save() { click("Save"); waitText("Add card") }
    @Test fun nativeClozeAuthoringSurvivesRecreationAndCreatesStableVariants() {
        open(); click("Add card"); click("Card type: Basic"); click("Cloze deletions")
        input("Cloze text", "Water is {{c1::liquid}}; ice is {{c2::solid::state}}.")
        rule.activityRule.scenario.recreate(); waitText("Cloze text")
        input("Extra explanation (optional)", "States of matter"); save()
        val cards = runBlocking { deps.repository().snapshot().decks.single().cards }
        assertEquals(2, cards.size); assertFalse(cards[0].front.contains("liquid")); assertTrue(cards[1].front.contains("[state]"))
        assertEquals(cards[0].native!!.groupId, cards[1].native!!.groupId)
    }
    @Test fun typedRecallRemainsGuidanceAndPersistsHistoricalResponseAndPolicy() {
        open(); click("Add card"); input("Front", "Capital of France?"); input("Back", "Paris")
        click("Typed recall"); input("Accepted typed answers (one per line)", "Paris\nCity of Paris"); save()
        click("Practice all"); input("Type your answer", "PARIS"); rule.activityRule.scenario.recreate(); waitText("Type your answer")
        rule.onNode(hasText("Type your answer") and hasSetTextAction()).assert(hasText("PARIS"))
        click("Reveal answer"); waitText("Matches an accepted answer")
        assertTrue(runBlocking { deps.repository().snapshot().learningEvents.isEmpty() })
        rule.waitForIdle(); PhaseSixScreenshots.capture("phase6-typed-card.png")
        click("Good · practice"); waitText("Session complete")
        val event = runBlocking { deps.repository().snapshot().learningEvents.single() }
        assertEquals("PARIS", event.response); assertTrue(event.snapshot.typed!!.matches(event.response)); assertFalse(event.scheduled)
    }
    @Test fun reverseAndTemplateAuthoringHaveIndependentRenderedFaces() {
        open(); click("Add card"); click("Card type: Basic"); click("Forward and reverse")
        input("Front", "Term"); input("Back", "Meaning"); save()
        assertEquals(listOf("Term", "Meaning"), runBlocking { deps.repository().snapshot().decks.single().cards.map { it.front } })
        click("Add card"); click("Card type: Basic"); click("Custom template")
        input("Front", "Prompt"); input("Back", "Answer"); input("Front template", "**{{front}}**"); input("Back template", "Explanation: {{back}}")
        save()
        val last = runBlocking { deps.repository().snapshot().decks.single().cards.last() }
        assertEquals("**Prompt**", last.front); assertEquals("Explanation: Answer", last.back)
    }
}
