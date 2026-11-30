package com.studyapp.android

import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.core.ReminderDependencies
import com.studyapp.android.features.audio.AudioPlaybackService
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class AudioCardUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val deps get() = EntryPointAccessors.fromApplication(context, TestDependencies::class.java)
    @Before fun seed(): Unit = runBlocking {
        withContext(Dispatchers.Main) { deps.audio().disconnect() }; context.stopService(Intent(context, AudioPlaybackService::class.java)); delay(300)
        withContext(Dispatchers.IO) {
            deps.editors().resetForTests();deps.database().clearAllTables(); deps.audioCheckpoint().resumeLibraryWrites(); deps.audioCheckpoint().write(AudioPlaybackState())
            EntryPointAccessors.fromApplication(context, ReminderDependencies::class.java).settings().update { Preferences(shuffleCards = false) }
            deps.repository().save(Subject("s", "Listening science")); deps.content().save(Deck("d", "s", title = "Listening cards"))
            val asset = deps.attachments().import(AudioFixture.wav(12).inputStream(), "Recall.wav", AttachmentKind.AUDIO)
            deps.workspace().addAudio(asset, AudioNote("track", "s", title = "Recall recording", assetId = asset.id))
        }
    }
    @After fun stop(): Unit = runBlocking {
        withContext(Dispatchers.Main) { deps.audio().pause(); deps.audio().disconnect() }; context.stopService(Intent(context, AudioPlaybackService::class.java)); delay(300); deps.audioCheckpoint().resumeLibraryWrites()
    }
    private fun waitText(text: String) { rule.waitUntil(30000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() } }
    private fun click(text: String, scroll: Boolean = true) {
        val match = (hasText(text) or hasContentDescription(text)) and hasClickAction() and !hasSetTextAction()
        rule.waitUntil(30000){if(rule.onAllNodes(match).fetchSemanticsNodes().isEmpty())runCatching {rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(match)};rule.onAllNodes(match).fetchSemanticsNodes().isNotEmpty()}
        if(scroll) rule.onNode(match).performScrollTo()
        rule.onNode(match).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() }
    }
    private fun input(label:String,value:String){val match=hasText(label) and hasSetTextAction();rule.waitUntil(30000){rule.onAllNodes(match and isEnabled()).fetchSemanticsNodes().isNotEmpty()};rule.onNode(match).performScrollTo().performTextReplacement(value)}
    @Test fun authorBoundedExcerptRestoreDialogAndStudyWithoutAutomaticPlayback() {
        waitText("Listening science"); click("Listening science"); click("Flashcards"); click("Listening cards"); click("Add card")
        input("Front", "Listen, then recall the idea"); input("Back", "Explanation after recall")
        click("Add audio excerpts"); click("Choose Front audio"); click("Recall recording"); click("Edit Front audio bounds")
        input("Front audio start (seconds)", "2"); input("Front audio end (seconds)", "99"); click("Apply bounds", false)
        waitText("Audio excerpt exceeds the recording duration")
        input("Front audio end (seconds)", "4"); rule.activityRule.scenario.recreate(); waitText("Front audio end (seconds)")
        rule.onNode(hasText("Front audio end (seconds)") and hasSetTextAction()).assert(hasText("4")); click("Apply bounds", false); click("Save"); waitText("Add card")
        val card = runBlocking { deps.repository().snapshot().decks.single().cards.single() }
        assertEquals(2000L, card.frontAudio!!.startMs); assertEquals(4000L, card.frontAudio!!.endMs)
        click("Practice all"); waitText("Play question audio"); assertFalse(deps.audio().state.value.playing)
        click("Play question audio"); rule.waitUntil(30000) { deps.audio().state.value.trackId == card.frontAudio!!.mediaId && deps.audio().state.value.playing }
        click("Reveal answer"); waitText("Explanation after recall"); rule.waitForIdle(); PhaseSixScreenshots.capture("phase6-audio-card.png")
        click("Good · practice"); waitText("Session complete"); rule.waitUntil(30000) { !deps.audio().state.value.playing }
        assertEquals(card.frontAudio, runBlocking { deps.repository().snapshot().learningEvents.single().snapshot.frontAudio })
    }
}
