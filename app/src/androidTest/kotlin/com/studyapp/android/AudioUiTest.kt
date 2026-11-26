package com.studyapp.android

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class AudioUiTest {
    @get:Rule val rule=createAndroidComposeRule<MainActivity>()
    private val deps get()=EntryPointAccessors.fromApplication(ApplicationProvider.getApplicationContext<Context>(),TestDependencies::class.java)
    @Before fun setup(): Unit = runBlocking(Dispatchers.IO) {
        deps.database().clearAllTables();deps.repository().save(Subject("audio-subject","Audio science"))
        val asset=deps.attachments().import(AudioFixture.wav(12).inputStream(),"Lecture.wav",AttachmentKind.AUDIO)
        deps.workspace().addAudio(asset,AudioNote("audio-one","audio-subject",title="Lecture one",assetId=asset.id))
        deps.workspace().addAudio(asset,AudioNote("audio-two","audio-subject",title="Lecture two",assetId=asset.id))
    }
    private fun click(label: String) {
        val matcher=hasText(label) and hasClickAction()
        if(rule.onAllNodes(matcher).fetchSemanticsNodes().isEmpty())rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(matcher)
        rule.onNode(matcher).performClick()
    }

    @Test fun microphonePermissionCanBeDeniedWithoutBlockingOfflineAudioLibrary() {
        rule.waitUntil(30000){rule.onAllNodesWithText("Audio science").fetchSemanticsNodes().isNotEmpty()}
        click("Settings");click("Audio notes & playlists");click("Record audio")
        rule.onNodeWithText("Record an audio note?").assertExists()
        val context=ApplicationProvider.getApplicationContext<Context>()
        if(context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED) {
            click("Start recording")
            val automation=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation
            var deny: android.view.accessibility.AccessibilityNodeInfo?=null
            val packages=listOf("com.android.permissioncontroller","com.google.android.permissioncontroller","com.android.packageinstaller","com.google.android.packageinstaller")
            rule.waitUntil(15000) {
                val root=automation.rootInActiveWindow
                deny=packages.firstNotNullOfOrNull {root?.findAccessibilityNodeInfosByViewId("$it:id/permission_deny_button")?.firstOrNull()}
                deny!=null
            }
            assertTrue("Android microphone prompt could not be denied",deny!!.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK))
            rule.waitUntil(30000){rule.onAllNodesWithText("Microphone access was not granted. Import and playback still work.").fetchSemanticsNodes().isNotEmpty()}
        } else click("Cancel")
        assertFalse(deps.recorder().state.value.active)
        assertEquals(2,runBlocking {deps.repository().snapshot().workspace.audioNotes.size})
        rule.onNodeWithText("Import audio").assertIsEnabled()
    }
    @Test fun playlistOrderAndAudioTextBookmarksSurviveRecreationAndSave() {
        rule.waitUntil(30000){rule.onAllNodesWithText("Audio science").fetchSemanticsNodes().isNotEmpty()}
        click("Settings");click("Audio notes & playlists");rule.waitForIdle();PhaseSixScreenshots.capture("phase6-audio-sky.png");click("New playlist")
        rule.onNodeWithText("Playlist title").performTextReplacement("Commute revision")
        click("Add Lecture one");click("Add Lecture two")
        rule.onAllNodesWithText("Move earlier").onLast().performClick()
        rule.activityRule.scenario.recreate();rule.waitUntil(30000){rule.onAllNodesWithText("Commute revision").fetchSemanticsNodes().isNotEmpty()}
        click("Save playlist");rule.waitUntil(30000){runBlocking {deps.repository().snapshot().workspace.audioPlaylists.isNotEmpty()}}
        rule.waitUntil(30000){rule.onAllNodesWithText("Playlist title").fetchSemanticsNodes().isEmpty()}
        val list=runBlocking {deps.repository().snapshot().workspace.audioPlaylists.single()};assertEquals(listOf("audio-two","audio-one"),list.trackIds)
        // This screen remains entirely usable without granting microphone permission.
        val details=hasContentDescription("Notes and bookmarks for Lecture one")
        rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(details)
        rule.onNode(details).assertIsDisplayed()
        // Saved feedback is a transient overlay; wait for it before the next physical tap.
        rule.waitUntil(30000){rule.onAllNodesWithText("Playlist saved").fetchSemanticsNodes().isEmpty()}
        rule.onNode(details).performClick()
        rule.waitUntil(30000){rule.onAllNodesWithText("Recording title").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithText("Recording title").performTextReplacement("Cells lecture")
        rule.onNodeWithText("Listening notes").performTextReplacement("Revisit membrane transport")
        click("Bookmark at 0:00");rule.activityRule.scenario.recreate()
        rule.waitUntil(30000){rule.onAllNodesWithText("Cells lecture").fetchSemanticsNodes().isNotEmpty()}
        click("Save audio note");rule.waitUntil(30000){runBlocking {deps.repository().snapshot().workspace.audioNotes.any {it.title=="Cells lecture"}}}
        val saved=runBlocking {deps.repository().snapshot().workspace.audioNotes.single {it.title=="Cells lecture"}}
        assertEquals("Revisit membrane transport",saved.note);assertEquals(0L,saved.bookmarks.single().positionMs)
    }
}
