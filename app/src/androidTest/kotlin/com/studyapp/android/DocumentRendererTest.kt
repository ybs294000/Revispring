package com.studyapp.android

import android.content.Context
import android.content.ContextWrapper
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.os.Build
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.data.*
import com.studyapp.engine.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File

internal object PdfFixture {
    fun bytes(): ByteArray {
        val pdf=PdfDocument()
        return try {
            for(index in 0..2){val page=pdf.startPage(PdfDocument.PageInfo.Builder(300,400,index+1).create());val paint=Paint().apply {color=Color.BLACK;textSize=18f}
                page.canvas.drawText("Study page ${index+1}",20f,40f,paint);paint.color=listOf(Color.GREEN,Color.BLUE,Color.RED)[index];page.canvas.drawRect(20f,80f,150f,140f,paint)
                paint.color=Color.BLACK;paint.textSize=14f;page.canvas.drawText("Recall membrane transport.",20f,200f,paint);pdf.finishPage(page)}
            ByteArrayOutputStream().also {pdf.writeTo(it)}.toByteArray()
        } finally {pdf.close()}
    }
}
@RunWith(AndroidJUnit4::class) class DocumentRendererTest {
    private val real=ApplicationProvider.getApplicationContext<Context>()
    private lateinit var root: File
    private fun context(name: String): Context {val folder=File(root,name).apply {check(mkdir())};val cache=File(folder,"cache").apply {check(mkdir())};return object:ContextWrapper(real){override fun getFilesDir()=folder;override fun getCacheDir()=cache}}
    @Before fun setup(){root=File(real.cacheDir,"pdf-test-${newId()}");check(root.mkdir())}
    @After fun cleanup(){check(root.canonicalFile.parentFile==real.cacheDir.canonicalFile);root.deleteRecursively()}
    @Test fun actualPdfPagesRenderBoundedPixelsTextExtractionAndPrivateCrops() {
        val ctx=context("source");val storage=AttachmentStorage(ctx);val images=ImageStorage(ctx);val bytes=PdfFixture.bytes();val asset=storage.import(bytes.inputStream(),"Study.pdf",AttachmentKind.PDF);val renderer=DocumentRenderer(storage,images,ctx)
        val first=renderer.render(asset,0);try {
            assertEquals(600,first.bitmap.width);assertEquals(800,first.bitmap.height);assertEquals(Color.GREEN,first.bitmap.getPixel(100,200))
            if(Build.VERSION.SDK_INT>=35){
                assertTrue(first.hasTextExtraction)
                val text=first.text.joinToString(" "){it.text}.replace(Regex("\\s+")," ")
                assertTrue("Extracted PDF runs: ${first.text}",text.contains("Study page 1"))
                val selected=renderer.selectedText(asset,0,PdfRegion(0,0,10000,2000)).replace(Regex("\\s+")," ")
                assertEquals("Study page 1",selected.trim())
                assertEquals("Recall membrane transport.",renderer.selectedText(asset,0,PdfRegion(0,4500,10000,5500)).trim())
                assertEquals("",renderer.selectedText(asset,0,PdfRegion(6000,6000,9000,9000)))
                assertThrows(CancellationException::class.java){renderer.selectedText(asset,0,PdfRegion(0,0,10000,2000)){throw CancellationException("cancelled")}}
            }
            else {assertFalse(first.hasTextExtraction);assertTrue(first.text.isEmpty());assertEquals("",renderer.selectedText(asset,0,PdfRegion(0,0,10000,2000)))}
        }finally{first.bitmap.recycle()}
        val second=renderer.render(asset,1);try{assertEquals(Color.BLUE,second.bitmap.getPixel(100,200))}finally{second.bitmap.recycle()}
        val cropped=renderer.crop(asset,0,PdfRegion(0,0,5000,5000),"draft");assertEquals(300,cropped.width);assertEquals(400,cropped.height)
        val bitmap=BitmapFactory.decodeFile(images.readVerified(cropped.id)!!.file.path);try{assertEquals(Color.GREEN,bitmap.getPixel(100,200))}finally{bitmap.recycle()}
        val exported=ByteArrayOutputStream();renderer.exportOriginal(asset,exported);assertArrayEquals(bytes,exported.toByteArray())
    }
    @Test fun cancellationCorruptionAndInvalidPagesDoNotChangeTheOriginal() {
        val ctx=context("source");val storage=AttachmentStorage(ctx);val bytes=PdfFixture.bytes();val asset=storage.import(bytes.inputStream(),"Study.pdf",AttachmentKind.PDF);val renderer=DocumentRenderer(storage,ImageStorage(ctx),ctx)
        assertThrows(CancellationException::class.java){renderer.render(asset,0){throw CancellationException("cancelled")}}
        assertThrows(IllegalArgumentException::class.java){renderer.render(asset,3)}
        val file=storage.readVerified(asset.id)!!.second;file.appendBytes(byteArrayOf(0));assertThrows(IllegalArgumentException::class.java){renderer.render(asset,0)}
        val repaired=storage.import(bytes.inputStream(),"Recovered.pdf",AttachmentKind.PDF);assertEquals(asset,repaired);assertArrayEquals(bytes,storage.readVerified(asset.id)!!.second.readBytes())
    }
    @Test fun freshBinaryBundleRestoreKeepsOriginalPdfAndAnnotations(): Unit=runBlocking {
        val source=context("source");val storage=AttachmentStorage(source);val images=ImageStorage(source);val bytes=PdfFixture.bytes();val asset=storage.import(bytes.inputStream(),"Study.pdf",AttachmentKind.PDF)
        val doc=StudyDocument("doc","s",title="Study",assetId=asset.id,lastPage=2,annotations=listOf(PdfAnnotation("ann",1,PdfAnnotationKind.NOTE,text="My note",createdAt=100)),bookmarks=listOf(PdfBookmark("bookmark",2,"Later")))
        val pack=StudyPack(subjects=listOf(Subject("s","Science")),workspace=StudyWorkspace(attachments=listOf(asset),documents=listOf(doc)))
        val exported=BundleFiles(source,images,storage).export(pack);val destination=context("destination");val target=AttachmentStorage(destination);val targetImages=ImageStorage(destination);val bundles=BundleFiles(destination,targetImages,target)
        val db=Room.inMemoryDatabaseBuilder(real,StudyDatabase::class.java).build()
        try{exported.inputStream().use {bundles.preview(it).use {candidate->assertArrayEquals(bytes,candidate.attachment(asset.id).readBytes());bundles.publishImages(candidate);val repo=StudyRepository(db);repo.import(candidate.pack);assertEquals(pack,repo.snapshot())}}
            val restored=DocumentRenderer(target,targetImages,destination).render(asset,2);try{assertEquals(Color.RED,restored.bitmap.getPixel(100,200))}finally{restored.bitmap.recycle()}
        }finally{db.close();exported.delete()}
    }
}
