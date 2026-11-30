package com.studyapp.android

import android.content.Context
import androidx.activity.compose.setContent
import android.graphics.*
import android.graphics.pdf.PdfRenderer
import android.os.*
import android.print.*
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.viewinterop.AndroidView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.core.ui.*
import com.studyapp.android.data.ImageStorage
import com.studyapp.engine.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration.Companion.minutes

@RunWith(AndroidJUnit4::class) class StudyPrintingTest {
    @get:Rule val rule=createAndroidComposeRule<MainActivity>(ComposeUiTestConfig(testTimeout=3.minutes))
    private val context get()=ApplicationProvider.getApplicationContext<Context>()
    private val owner="print-fixture-${newId()}"
    private var session: StudyPrintSession?=null
    private var ownJob:PrintJob?=null
    private var imageId:String?=null
    private var originalBytes:ByteArray?=null
    private var printPin:String?=null
    @After fun cleanup(){ownJob?.cancel();if(nodes().any {it.packageName?.toString()=="com.android.printspooler"})automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);rule.runOnUiThread{session?.detach()};ImageStorage(context).releaseLease(owner)}
    private fun prepare(): StudyPrintSession {
        val bitmap=Bitmap.createBitmap(80,40,Bitmap.Config.ARGB_8888).apply {eraseColor(Color.BLUE)}
        val bytes=try{ByteArrayOutputStream().also {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}.toByteArray()}finally{bitmap.recycle()}
        val image=ImageStorage(context).importLeased(bytes.inputStream(),"Print figure.png",owner)
        imageId=image.id;originalBytes=bytes
        val content=StudyPrintContent("Math worksheet","# Math worksheet\n\nMatrix \\[\\begin{bmatrix}1&2\\\\3&4\\end{bmatrix}\\]\n\n![Blue figure](media:${image.id})\n\n[Source](document:doc?page=1)",listOf("Keep a native bundle for backup."))
        val before=printPins()
        val material=StudyPrintMaterial.prepare(context,content)
        printPin=(printPins()-before).single {it.matches(Regex("print-[a-f0-9-]{36}"))}
        lateinit var value:StudyPrintSession
        rule.runOnUiThread{value=StudyPrintSession(context,material);session=value}
        rule.runOnUiThread {rule.activity.setContent {AndroidView(factory={value.view},modifier=Modifier.fillMaxSize())}}
        rule.waitUntil(30000){value.status==StudyPrintStatus.READY || value.status==StudyPrintStatus.ERROR}
        assertEquals(StudyPrintStatus.READY,value.status);assertEquals(0,value.rendererWarnings)
        val probe=RichViewProbe(rule)
        assertEquals("true",probe.evaluate(value.view,"document.querySelectorAll('.katex').length===1 && document.fonts.status==='loaded' && document.images[0].naturalWidth===80 && document.querySelectorAll('a').length===0"))
        return value
    }

    private fun printPins():Set<String> = ImageStorage(context).withStableImages {com.studyapp.android.data.MediaLeases(context.filesDir).read().owners.keys.toSet()}
    private fun awaitPinRelease(){rule.waitUntil(10000){printPin !in printPins()}}
    private val automation get()=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation
    private fun nodes():List<android.view.accessibility.AccessibilityNodeInfo> {
        val all=mutableListOf<android.view.accessibility.AccessibilityNodeInfo>()
        fun walk(node:android.view.accessibility.AccessibilityNodeInfo){all+=node;for(i in 0 until node.childCount)node.getChild(i)?.let(::walk)}
        automation.rootInActiveWindow?.let(::walk);return all
    }
    private fun waitNode(description:String,predicate:(android.view.accessibility.AccessibilityNodeInfo)->Boolean):android.view.accessibility.AccessibilityNodeInfo {
        var found:android.view.accessibility.AccessibilityNodeInfo?=null
        try{rule.waitUntil(30000){found=nodes().firstOrNull {node->val bounds=Rect();node.getBoundsInScreen(bounds);node.isVisibleToUser && !bounds.isEmpty && predicate(node)};found!=null}}
        catch(error:Throwable){if(Build.VERSION.SDK_INT==26)shell("screencap -p /data/local/tmp/phase6-print-api26-failure.png");throw AssertionError("Missing $description; controls: "+nodes().joinToString(" | "){"${it.viewIdResourceName}:${it.text}:${it.contentDescription}"},error)}
        return found!!
    }
    private fun click(node:android.view.accessibility.AccessibilityNodeInfo){
        if(node.isClickable && node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK))return
        val bounds=Rect();node.getBoundsInScreen(bounds);assertFalse("System control has no touch bounds",bounds.isEmpty)
        val now=SystemClock.uptimeMillis()
        for(action in listOf(android.view.MotionEvent.ACTION_DOWN,android.view.MotionEvent.ACTION_UP)) {
            val event=android.view.MotionEvent.obtain(now,now+if(action==android.view.MotionEvent.ACTION_UP)32 else 0,action,bounds.exactCenterX(),bounds.exactCenterY(),0).apply {source=android.view.InputDevice.SOURCE_TOUCHSCREEN}
            try {assertTrue("System touch rejected",automation.injectInputEvent(event,true))}finally{event.recycle()}
        }
    }
    private fun begin(value:StudyPrintSession):PrintJob {
        lateinit var job:PrintJob
        rule.runOnUiThread{job=(rule.activity.getSystemService(Context.PRINT_SERVICE) as PrintManager).print("Revispring print fixture",value.adapter(),PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).setColorMode(PrintAttributes.COLOR_MODE_COLOR).build())}
        ownJob=job
        assertTrue("Print images lost their lifetime pin",printPin in printPins())
        val destination=waitNode("Printer destination"){it.viewIdResourceName?.endsWith(":id/destination_spinner")==true}
        if(nodes().none {it.text?.toString()=="Save as PDF"}) {
            click(destination)
            // Wait for the popup window, not the identically labelled spinner behind it.
            rule.waitUntil(10000){nodes().none {it.viewIdResourceName?.endsWith(":id/destination_spinner")==true}}
            click(waitNode("Save as PDF destination"){it.text?.toString()=="Save as PDF"})
        }
        waitNode("Android rendered page preview"){(it.viewIdResourceName?.endsWith(":id/page_number")==true && it.text?.toString()?.contains("1")==true) || (it.viewIdResourceName?.endsWith(":id/preview_page")==true && it.contentDescription?.toString()?.startsWith("Page 1")==true)}
        waitNode("Android print button"){it.viewIdResourceName?.endsWith(":id/print_button")==true && it.isEnabled}
        return job
    }
    private fun shell(command:String)=automation.executeShellCommand(command).use {fd->android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use {it.readBytes()}}
    @Test fun systemSaveAsPdfContainsOfflineMathAndOriginalImage() {
        val value=prepare();val name="Revispring-print-test-${newId()}.pdf";val shared="/sdcard/Download/$name"
        val job=begin(value)
        val output=File.createTempFile("worksheet-",".pdf",context.cacheDir)
        try {
            click(waitNode("Save-as-PDF print action"){it.viewIdResourceName?.endsWith(":id/print_button")==true && it.isEnabled})
            click(waitNode("Destination navigation drawer"){it.contentDescription?.toString() in listOf("Show roots","Show navigation drawer","Open navigation drawer")})
            click(waitNode("Downloads destination"){it.text?.toString()=="Downloads" && it.isVisibleToUser && it.viewIdResourceName?.endsWith(":id/title")==true})
            val filename=waitNode("PDF file name"){it.isEditable && it.isVisibleToUser}
            assertTrue(filename.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SET_TEXT,Bundle().apply {putCharSequence(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,name)}))
            waitNode("Committed PDF file name"){it.isEditable && it.text?.toString()==name}
            click(waitNode("Save PDF"){it.isEnabled && (it.viewIdResourceName?.endsWith(":id/action_menu_save")==true || (it.text?.toString().equals("Save",true) && it.isClickable))})
            try {rule.waitUntil(30000){shell("stat -c %s $shared").toString(Charsets.UTF_8).trim().toLongOrNull()?.let {it>1000}==true}}
            catch(error:Throwable){
                shell("screencap -p /data/local/tmp/phase6-print-output-failure.png")
                System.err.println("PDF output missing; session=${value.status}; job=${job.info.state}; controls="+nodes().joinToString(" | "){"${it.viewIdResourceName}:${it.text}:${it.contentDescription}"}.take(12000)+"; Downloads="+shell("ls -lt /sdcard/Download").toString(Charsets.UTF_8).take(4000))
                throw error
            }
            output.writeBytes(shell("cat $shared"));assertTrue(output.length()>1000)
            ParcelFileDescriptor.open(output,ParcelFileDescriptor.MODE_READ_ONLY).use {fd->PdfRenderer(fd).use {pdf->
                assertTrue(pdf.pageCount in 1..3)
                pdf.openPage(0).use {page->
                    val rendered=Bitmap.createBitmap(page.width,page.height,Bitmap.Config.ARGB_8888)
                    try {
                        rendered.eraseColor(Color.WHITE);page.render(rendered,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        var blue=0;var ink=0;var blueTop=rendered.height
                        for(y in 0 until rendered.height step 2)for(x in 0 until rendered.width step 2){val color=rendered.getPixel(x,y);if(Color.blue(color)>200 && Color.red(color)<40 && Color.green(color)<40){blue++;blueTop=minOf(blueTop,y)};if(Color.red(color)<180 && Color.green(color)<180 && Color.blue(color)<180)ink++}
                        assertTrue("Original blue figure missing from actual PDF",blue>100);assertTrue("Text/formula pixels missing",ink>100)
                        var matrixInk=0
                        for(y in 0 until blueTop step 2)for(x in (rendered.width*4/10) until (rendered.width*6/10) step 2){val color=rendered.getPixel(x,y);if(Color.red(color)<120 && Color.green(color)<120 && Color.blue(color)<120)matrixInk++}
                        assertTrue("Centred matrix glyphs missing from actual PDF",matrixInk>5)
                        if(Build.VERSION.SDK_INT>=35)assertTrue(ModernPrintPdfText.text(page).contains("Math worksheet"))
                    }finally{rendered.recycle()}
                }
            }}
            rule.waitUntil(30000){value.status==StudyPrintStatus.FINISHED}
            rule.runOnUiThread {value.detach()} // Closing the still-visible preview ends its image ownership.
            awaitPinRelease()
            shell("cp $shared /data/local/tmp/phase6-print-fixture-api${Build.VERSION.SDK_INT}.pdf")
        }finally{
            job.cancel();if(nodes().any {it.packageName?.toString()=="com.android.printspooler"})automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
            output.delete();check(name.matches(Regex("Revispring-print-test-[a-f0-9-]+\\.pdf")));shell("rm -f $shared")
        }
    }
    @Test fun recreationRequestedDuringPrintingFinishesSafelyOnCancel() {
        val value=prepare();val activity=rule.activity;val job=begin(value)
        try {
            // ActivityScenario.recreate waits for RESUMED, which cannot happen while print UI owns focus.
            rule.runOnUiThread {activity.recreate();value.detach()} // Mirrors the real preview's DisposableEffect.
            if(nodes().any {it.packageName?.toString()=="com.android.printspooler"})automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
            rule.waitUntil(30000){value.status==StudyPrintStatus.FINISHED}
            awaitPinRelease();assertArrayEquals(originalBytes,ImageStorage(context).readVerified(imageId!!)!!.file.readBytes())
        }finally{job.cancel()}
    }
    @Test fun cancellingSystemPrintReleasesTheAdapterWithoutChangingTheOriginalImage() {
        val value=prepare();val job=begin(value)
        automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
        try {rule.waitUntil(30000){value.status==StudyPrintStatus.FINISHED};assertEquals(StudyPrintStatus.FINISHED,value.status);rule.runOnUiThread{value.detach()};awaitPinRelease();assertArrayEquals(originalBytes,ImageStorage(context).readVerified(imageId!!)!!.file.readBytes())}
        finally{job.cancel()}
    }
}

/** Keep new platform types out of the methods JUnit reflects over on API26. */
private object ModernPrintPdfText {
    @androidx.annotation.RequiresApi(35) fun text(page:PdfRenderer.Page):String=page.textContents.joinToString(" "){it.text}
}
