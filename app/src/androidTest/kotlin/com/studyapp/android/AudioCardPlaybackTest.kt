package com.studyapp.android

import android.content.Context
import android.content.Intent
import androidx.media3.common.MediaItem
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.data.*
import com.studyapp.android.features.audio.AudioPlaybackService
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class AudioCardPlaybackTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val deps get() = EntryPointAccessors.fromApplication(context, TestDependencies::class.java)
    private lateinit var cue: CardAudio
    private lateinit var source: NativeCardSource
    private var activity: ActivityScenario<MainActivity>? = null
    @Before fun setup(): Unit = runBlocking {
        withContext(Dispatchers.Main) { deps.audio().disconnect() }; context.stopService(Intent(context, AudioPlaybackService::class.java)); delay(300)
        withContext(Dispatchers.IO) {
            deps.database().clearAllTables(); deps.audioCheckpoint().resumeLibraryWrites(); deps.audioCheckpoint().write(AudioPlaybackState())
            deps.repository().save(Subject("s", "Audio science"))
            val asset = deps.attachments().import(AudioFixture.wav(12).inputStream(), "Lecture.wav", AttachmentKind.AUDIO)
            deps.workspace().addAudio(asset, AudioNote("track", "s", title = "Lecture", assetId = asset.id))
            cue = CardAudio(asset.id, 2000, 4000, "Card question")
            source = NativeCardSource("card", NativeCardMode.BASIC, "Listen and recall", "Explanation", frontAudio = cue)
            deps.content().save(Deck("d", "s", title = "Audio cards", cards = NativeCards.generate(source)))
        }
    }
    @After fun cleanup(): Unit = runBlocking {
        withContext(Dispatchers.Main) { deps.audio().pause() }; activity?.close(); withContext(Dispatchers.Main) { deps.audio().disconnect() }
        context.stopService(Intent(context, AudioPlaybackService::class.java)); delay(300); deps.audioCheckpoint().resumeLibraryWrites()
    }
    private suspend fun waitFor(condition: () -> Boolean) { withTimeout(30000) { while(!condition()) delay(100) } }
    @Test fun actualClippedPlaybackEndsAndPreservesExplicitLibraryResume(): Unit = runBlocking {
        activity = ActivityScenario.launch(MainActivity::class.java)
        deps.audio().play(listOf("track")); waitFor { deps.audio().state.value.playing }
        withContext(Dispatchers.Main) { deps.audio().seek(6000); deps.audio().pause() }
        waitFor { !deps.audio().state.value.playing && deps.audio().state.value.position >= 6000 }
        deps.audio().playCue(cue.mediaId)
        waitFor { deps.audio().state.value.trackId == cue.mediaId && deps.audio().state.value.playing && deps.audio().state.value.position > 100 }
        assertEquals(2000L, deps.audio().state.value.duration)
        val checkpoint = deps.audioCheckpoint().read(); assertEquals(listOf("track"), checkpoint.trackIds); assertTrue(checkpoint.positionMs >= 6000)
        waitFor { !deps.audio().state.value.playing && deps.audio().state.value.position >= 1900 }
        assertEquals(checkpoint, deps.audioCheckpoint().read())
        deps.audio().resumeLibrary(); waitFor { deps.audio().state.value.trackId == "track" && deps.audio().state.value.playing && deps.audio().state.value.position >= 6000 }
    }
    @Test fun resolverUsesOnlySavedCueBoundsAndHistoricalAssetsAfterEditing(): Unit = runBlocking(Dispatchers.IO) {
        val forged = MediaItem.Builder().setMediaId(cue.mediaId).setUri("https://invalid.example/audio.mp3")
            .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs(0).setEndPositionMs(9000).build()).build()
        val resolved = deps.audioResolver().resolve(listOf(forged)).single()
        assertEquals("file", resolved.localConfiguration!!.uri.scheme); assertEquals(2000L, resolved.clippingConfiguration.startPositionMs); assertEquals(4000L, resolved.clippingConfiguration.endPositionMs)
        deps.content().rate("card", Rating.GOOD, "", false, null, "review", Preferences(), System.currentTimeMillis())
        val old = deps.repository().snapshot().decks.single().cards
        deps.content().saveCards("d", source.copy(frontAudio = null), old)
        assertEquals(cue.mediaId, deps.audioResolver().resolve(listOf(forged)).single().mediaId)
        val pack = SelectedBundle.select(deps.repository().snapshot(), BundleSelection(collectionIds = setOf("d")), true)
        val images = ImageStorage(context); val bundles = BundleFiles(context, images, deps.attachments()); val exported = bundles.export(pack)
        try {
            exported.inputStream().use { stream -> bundles.preview(stream).use { candidate ->
                assertArrayEquals(AudioFixture.wav(12), candidate.attachment(cue.assetId).readBytes())
                assertEquals(cue, candidate.pack.learningEvents.single().snapshot.frontAudio)
                deps.database().clearAllTables(); bundles.publishImages(candidate); deps.repository().import(candidate.pack)
            } }
            assertEquals(2000L, deps.audioResolver().resolve(listOf(forged)).single().clippingConfiguration.startPositionMs)
        } finally { exported.delete() }
        try { deps.audioResolver().resolve(listOf(forged.buildUpon().setMediaId("card-audio-" + "0".repeat(64)).build())); fail("Unknown cue") } catch(_: IllegalArgumentException) {}
    }
    @Test fun lateTransportWritesCannotOverwriteTheHeldLibraryQueue(): Unit = runBlocking(Dispatchers.IO) {
        val saved = AudioPlaybackState(trackIds = listOf("track"), positionMs = 6000)
        deps.audioCheckpoint().holdForCue(saved)
        deps.audioCheckpoint().writeTransport(saved.copy(positionMs = 1000))
        assertEquals(saved, deps.audioCheckpoint().read())
        deps.audioCheckpoint().resumeLibraryWrites(); deps.audioCheckpoint().writeTransport(saved.copy(positionMs = 7000))
        assertEquals(7000L, deps.audioCheckpoint().read().positionMs)
    }
}
