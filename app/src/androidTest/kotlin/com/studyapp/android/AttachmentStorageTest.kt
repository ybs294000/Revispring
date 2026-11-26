package com.studyapp.android

import android.content.Context
import android.content.ContextWrapper
import android.graphics.pdf.PdfDocument
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.data.AttachmentStorage
import com.studyapp.engine.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal object AudioFixture {
    fun wav(seconds: Int=3): ByteArray {
        val rate=16000;val count=rate*seconds;val data=ByteBuffer.allocate(44+count*2).order(ByteOrder.LITTLE_ENDIAN)
        data.put("RIFF".toByteArray());data.putInt(36+count*2);data.put("WAVEfmt ".toByteArray());data.putInt(16);data.putShort(1);data.putShort(1);data.putInt(rate);data.putInt(rate*2);data.putShort(2);data.putShort(16);data.put("data".toByteArray());data.putInt(count*2)
        repeat(count) { index -> data.putShort((kotlin.math.sin(index*2.0*Math.PI*220/rate)*2000).toInt().toShort()) };return data.array()
    }
}
@RunWith(AndroidJUnit4::class) class AttachmentStorageTest {
    private val context=ApplicationProvider.getApplicationContext<Context>()
    private lateinit var folder: File;private lateinit var storage: AttachmentStorage
    @Before fun setup() {
        folder=File(context.cacheDir,"attachment-test-${newId()}");assertTrue(folder.mkdir())
        storage=AttachmentStorage(object: ContextWrapper(context) { override fun getFilesDir()=folder })
    }
    @After fun cleanup() { require(folder.canonicalFile.parentFile==context.cacheDir.canonicalFile);folder.deleteRecursively() }
    @Test fun realWavAndPdfAreInspectedHashedAndDeduplicated() {
        val bytes=AudioFixture.wav();val audio=storage.import(bytes.inputStream(),"Lecture.wav",AttachmentKind.AUDIO)
        assertEquals(3000L,audio.durationMs);assertEquals(bytes.size.toLong(),audio.bytes)
        assertEquals(audio,storage.import(bytes.inputStream(),"Renamed.wav",AttachmentKind.AUDIO))
        assertArrayEquals(bytes,storage.readVerified(audio.id)!!.second.readBytes())
        val pdf=ByteArrayOutputStream();val document=PdfDocument();try {
            val page=document.startPage(PdfDocument.PageInfo.Builder(300,400,1).create());page.canvas.drawText("Study passage",20f,30f,android.graphics.Paint());document.finishPage(page);document.writeTo(pdf)
        } finally { document.close() }
        val asset=storage.import(pdf.toByteArray().inputStream(),"Notes.pdf",AttachmentKind.PDF);assertEquals(1,asset.pages);assertEquals("application/pdf",asset.mimeType)
    }
    @Test fun cancellationBadContainersAndTamperCannotPublishOrReadInvalidFiles() {
        try {storage.import(byteArrayOf(1,2,3).inputStream(),"Bad.wav",AttachmentKind.AUDIO);fail()} catch(_:IllegalArgumentException) {} catch(_:IllegalStateException) {}
        try {storage.import(AudioFixture.wav().inputStream(),"Cancelled.wav",AttachmentKind.AUDIO){throw java.util.concurrent.CancellationException()};fail()}catch(_:java.util.concurrent.CancellationException){}
        assertTrue(File(folder,"study-attachments").listFiles().orEmpty().none { it.name.startsWith(".stage-") })
        val bytes=AudioFixture.wav();val audio=storage.import(bytes.inputStream(),"Original.wav",AttachmentKind.AUDIO)
        storage.readVerified(audio.id)!!.second.appendBytes(byteArrayOf(0));assertNull(storage.readVerified(audio.id))
        val repaired=storage.import(bytes.inputStream(),"Repaired.wav",AttachmentKind.AUDIO);assertEquals(audio.id,repaired.id);assertArrayEquals(bytes,storage.readVerified(audio.id)!!.second.readBytes())
    }
}
