package com.studyapp.android

import android.Manifest
import android.content.Context
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*

/** Emulator capture validates the platform service/container path, not human audibility. */
class ZAudioRecordingServiceTest {
    @get:Rule val rule=createAndroidComposeRule<MainActivity>()
    @Test fun microphoneServiceFinalizesARealRecordingAndPersistsItsPlayableAttachment(){
        val context=ApplicationProvider.getApplicationContext<Context>()
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        assertEquals("1",Runtime.getRuntime().exec(arrayOf("getprop","ro.kernel.qemu")).inputStream.bufferedReader().use {it.readText().trim()})
        val deps=EntryPointAccessors.fromApplication(context,TestDependencies::class.java)
        runBlocking(Dispatchers.IO){deps.database().clearAllTables();deps.repository().save(Subject("capture-test","Capture test"))}
        instrumentation.uiAutomation.executeShellCommand("pm grant ${context.packageName} ${Manifest.permission.RECORD_AUDIO}").close()
        rule.waitUntil(10000){context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==android.content.pm.PackageManager.PERMISSION_GRANTED}
        rule.runOnUiThread {deps.recorder().start("capture-test",null)}
        try {
            rule.waitUntil(15000){val state=deps.recorder().state.value;check(state.error==null){state.error.orEmpty()};state.active && state.elapsedMs>=5000}
            rule.runOnUiThread {deps.recorder().stop()}
            rule.waitUntil(30000){val state=deps.recorder().state.value;check(state.error==null){state.error.orEmpty()};!state.active && !state.busy && state.lastCreated!=null}
            val pack=runBlocking(Dispatchers.IO){deps.repository().snapshot()}
            val note=pack.workspace.audioNotes.single();val asset=pack.workspace.attachments.single {it.id==note.assetId}
            assertTrue("Recorded file bytes: ${asset.bytes}",asset.bytes>0);assertTrue("Encoded duration after five seconds of capture: ${asset.durationMs} ms",asset.durationMs!!>=500);assertEquals(AttachmentKind.AUDIO,asset.kind)
            Portability.validate(pack)
        }finally {if(deps.recorder().state.value.active)rule.runOnUiThread {deps.recorder().stop()}}
    }
}
