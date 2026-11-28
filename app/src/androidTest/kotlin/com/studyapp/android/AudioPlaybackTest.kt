package com.studyapp.android

import android.content.Context
import android.content.Intent
import androidx.media3.common.MediaItem
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.features.audio.AudioPlaybackService
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class AudioPlaybackTest {
    private val context=ApplicationProvider.getApplicationContext<Context>()
    private val deps get()=EntryPointAccessors.fromApplication(context,TestDependencies::class.java)
    private var activity: ActivityScenario<MainActivity>?=null
    @Before fun setup(): Unit = runBlocking {
        withContext(Dispatchers.Main){deps.audio().disconnect()};context.stopService(Intent(context,AudioPlaybackService::class.java));delay(300)
        withContext(Dispatchers.IO) {
            deps.database().clearAllTables();deps.audioCheckpoint().write(AudioPlaybackState());deps.repository().save(Subject("audio-subject","Audio science"))
            val asset=deps.attachments().import(AudioFixture.wav(12).inputStream(),"Lecture.wav",AttachmentKind.AUDIO)
            deps.workspace().addAudio(asset,AudioNote("audio-one","audio-subject",title="Lecture one",assetId=asset.id))
            deps.workspace().addAudio(asset,AudioNote("audio-two","audio-subject",title="Lecture two",assetId=asset.id))
        }
    }
    @After fun cleanup(): Unit = runBlocking {
        withContext(Dispatchers.Main){deps.audio().pause()};delay(200);activity?.close();withContext(Dispatchers.Main){deps.audio().disconnect()};context.stopService(Intent(context,AudioPlaybackService::class.java));delay(300)
    }
    private suspend fun waitFor(condition: ()->Boolean) {withTimeout(30000) {while(!condition())delay(100)}}
    @Test fun actualLocalPlayerAdvancesInBackgroundSeeksChangesTrackAndRestoresExplicitly(): Unit = runBlocking {
        activity=ActivityScenario.launch(MainActivity::class.java)
        deps.audio().play(listOf("audio-one","audio-two"))
        waitFor {deps.audio().state.value.playing && deps.audio().state.value.position>500}
        activity!!.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        val old=deps.audio().state.value.position;waitFor {deps.audio().state.value.position>old+600}
        deps.audio().flushForExport();assertTrue(withContext(Dispatchers.IO){deps.repository().snapshot().workspace.audioNotes.single {it.id=="audio-one"}.resumeMs}>500)
        withContext(Dispatchers.Main){deps.audio().seek(4000);deps.audio().speed(1.5f);deps.audio().repeat(2)}
        waitFor {deps.audio().state.value.position>=4000 && deps.audio().state.value.speed==1.5f && deps.audio().state.value.repeat==2}
        withContext(Dispatchers.Main){deps.audio().skip(1)};waitFor {deps.audio().state.value.trackId=="audio-two" && deps.audio().state.value.position>800}
        withContext(Dispatchers.Main){deps.audio().pause()};waitFor { !deps.audio().state.value.playing }
        waitFor {deps.audioCheckpoint().read().index==1 && deps.audioCheckpoint().read().positionMs>=800}
        val saved=deps.audioCheckpoint().read()
        withContext(Dispatchers.Main){deps.audio().disconnect()};context.stopService(Intent(context,AudioPlaybackService::class.java));delay(500)
        activity!!.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        deps.audio().connect();delay(500);assertFalse(deps.audio().state.value.playing)
        deps.audio().play(listOf("audio-one","audio-two"),1)
        waitFor {deps.audio().state.value.playing && deps.audio().state.value.position>=saved.positionMs}
        assertEquals("Lecture two",deps.audio().state.value.title)
    }
    @Test fun controllerUriAndMetadataCannotOverridePrivateAssetResolution(): Unit = runBlocking(Dispatchers.IO) {
        val resolved=deps.audioResolver().resolve(listOf(MediaItem.Builder().setMediaId("audio-one").setUri("https://invalid.example/untrusted.mp3").build())).single()
        assertEquals("file",resolved.localConfiguration!!.uri.scheme);assertEquals("Lecture one",resolved.mediaMetadata.title)
        try {deps.audioResolver().resolve(listOf(MediaItem.Builder().setMediaId("missing").setUri(resolved.localConfiguration!!.uri).build()));fail()}catch(_:IllegalArgumentException){}
        assertEquals(2,deps.repository().snapshot().workspace.audioNotes.size)
    }
    @Test fun autoAdvanceResetsCompletedTrackWhileKeepingTheNextTrackPlayable(): Unit = runBlocking {
        activity=ActivityScenario.launch(MainActivity::class.java)
        withContext(Dispatchers.IO){deps.workspace().recordPosition("audio-one",10000)}
        deps.audio().play(listOf("audio-one","audio-two"))
        waitFor {deps.audio().state.value.trackId=="audio-two" && deps.audio().state.value.playing}
        waitFor {runBlocking(Dispatchers.IO){deps.repository().snapshot().workspace.audioNotes.single {it.id=="audio-one"}.resumeMs==0L}}
        assertEquals("Lecture two",deps.audio().state.value.title)
    }

    @Test fun deletingCurrentAudioPausesTheNextTrackAndSubjectRestoreDoesNotAutoPlay():Unit=runBlocking {
        activity=ActivityScenario.launch(MainActivity::class.java)
        deps.audio().play(listOf("audio-one","audio-two"));waitFor {deps.audio().state.value.playing}
        activity!!.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        val recovery=com.studyapp.android.data.RecoveryRepository(deps.database(),deps.repository())
        withContext(Dispatchers.IO){val ref=ContentRef(ContentKind.AUDIO,"audio-one");recovery.delete(ref,recovery.preview(ref).definitionVersion(),"delete-current",200)}
        waitFor {deps.audio().state.value.trackId=="audio-two" && !deps.audio().state.value.playing}
        waitFor {deps.audioCheckpoint().read().trackIds==listOf("audio-two")}
        withContext(Dispatchers.IO){deps.repository().deleteSubject("audio-subject")}
        waitFor {deps.audio().state.value.trackId==null && !deps.audio().state.value.playing}
        waitFor {deps.audioCheckpoint().read().trackIds.isEmpty()}
        withContext(Dispatchers.IO){val subject=deps.repository().snapshot().workspace.trash.single {it.root.kind==ContentKind.SUBJECT};recovery.restore(subject.id,"restore-subject",now=300);recovery.restore("delete-current","restore-current",now=400)}
        delay(600);assertFalse(deps.audio().state.value.playing);assertNull(deps.audio().state.value.trackId);assertTrue(deps.audioCheckpoint().read().trackIds.isEmpty())
    }
    @Test fun deletingQueuedAudioKeepsTheCurrentTrackPlayingAndRemovesItFromTheCheckpoint():Unit=runBlocking {
        activity=ActivityScenario.launch(MainActivity::class.java)
        deps.audio().play(listOf("audio-one","audio-two"));waitFor {deps.audio().state.value.playing}
        val recovery=com.studyapp.android.data.RecoveryRepository(deps.database(),deps.repository())
        withContext(Dispatchers.IO){val ref=ContentRef(ContentKind.AUDIO,"audio-two");recovery.delete(ref,recovery.preview(ref).definitionVersion(),"delete-queued",200)}
        waitFor {deps.audioCheckpoint().read().trackIds==listOf("audio-one")}
        assertEquals("audio-one",deps.audio().state.value.trackId);assertTrue(deps.audio().state.value.playing)
        val player=withContext(Dispatchers.Main){deps.audio().connect()}
        assertEquals(listOf("audio-one"),withContext(Dispatchers.Main){(0 until player.mediaItemCount).map {player.getMediaItemAt(it).mediaId}})
    }

}
