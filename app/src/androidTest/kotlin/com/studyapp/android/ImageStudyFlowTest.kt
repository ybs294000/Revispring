package com.studyapp.android

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.os.Build
import android.os.ParcelFileDescriptor
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.platform.io.PlatformTestStorageRegistry
import com.studyapp.android.core.ui.RichWebView
import com.studyapp.android.data.ImageStorage
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class ImageStudyFlowTest {
    // This flow performs three real activity/configuration recreations and WebView starts.
    // Keep each readiness assertion bounded, but allow the whole flow on loaded emulators.
    @get:Rule val rule = createAndroidComposeRule<MainActivity>(ComposeUiTestConfig(testTimeout = 3.minutes))
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var oldScale = "1.0"
    private var imageId: String? = null
    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).bufferedReader().use { it.readText().trim() }
    private fun waitText(text: String) = rule.waitUntil(30000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    @After fun restore() {
        val previous = runCatching { rule.activity }.getOrNull()
        previous?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        val scale = oldScale.toFloatOrNull() ?: 1f
        shell("settings put system font_scale $scale")
        rule.waitUntil(15000) { runCatching { !rule.activity.isDestroyed && kotlin.math.abs(rule.activity.resources.configuration.fontScale - scale) < .1f }.getOrDefault(false) }
        rule.waitForIdle()
        imageId?.let { ImageStorage(context).readVerified(it)?.file?.parentFile?.deleteRecursively() }
    }
    @SuppressLint("PrivateApi") // Test-only root discovery before the public API29 WindowInspector.
    private fun viewer(): RichWebView? {
        var found: RichWebView? = null
        rule.runOnUiThread {
            val roots: List<View> = if (Build.VERSION.SDK_INT >= 29) WindowInspector.getGlobalWindowViews() else {
                val type = Class.forName("android.view.WindowManagerGlobal")
                val global = type.getDeclaredMethod("getInstance").invoke(null)
                @Suppress("UNCHECKED_CAST")
                (type.getDeclaredField("mViews").apply { isAccessible = true }.get(global) as List<View>).toList()
            }
            fun scan(view: View) {
                if (view is RichWebView && view.settings.builtInZoomControls && view.isAttachedToWindow && view.isShown) found = view
                if (view is ViewGroup) for (i in 0 until view.childCount) scan(view.getChildAt(i))
            }
            roots.forEach(::scan)
        }
        return found
    }
    private fun evaluate(web: RichWebView, script: String): String {
        val ready = CountDownLatch(1); val result = AtomicReference<String>()
        rule.runOnUiThread { web.evaluateJavascript(script) { result.set(it); ready.countDown() } }
        assertTrue(ready.await(10, TimeUnit.SECONDS)); return result.get()
    }
    private fun inspectorReady() {
        waitText("Image 1 of 1")
        rule.waitUntil(30000) { rule.onAllNodes(hasContentDescription("Zoom in") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
    }
    private fun capturePaintedImage(web: RichWebView) {
        val deadline = android.os.SystemClock.uptimeMillis() + 10000
        var last: Bitmap? = null
        while (android.os.SystemClock.uptimeMillis() < deadline) {
            rule.waitForIdle()
            instrumentation.waitForIdleSync()
            val rectangle = Rect()
            rule.runOnUiThread { val xy = IntArray(2); web.getLocationOnScreen(xy); rectangle.set(xy[0], xy[1], xy[0] + web.width, xy[1] + web.height) }
            val screenshot = instrumentation.uiAutomation.takeScreenshot() ?: continue
            var blue = 0
            for (y in rectangle.top.coerceAtLeast(0) until rectangle.bottom.coerceAtMost(screenshot.height) step 4) {
                for (x in rectangle.left.coerceAtLeast(0) until rectangle.right.coerceAtMost(screenshot.width) step 4) {
                    val colour = screenshot.getPixel(x, y)
                    if (Color.blue(colour) > 130 && Color.red(colour) < 120 && Color.blue(colour) > Color.red(colour) + 40) blue++
                }
            }
            val done = rule.onNodeWithText("Done").fetchSemanticsNode().boundsInWindow
            val offset = IntArray(2)
            rule.runOnUiThread {
                val screen = IntArray(2); val window = IntArray(2)
                web.rootView.getLocationOnScreen(screen); web.rootView.getLocationInWindow(window)
                offset[0] = screen[0] - window[0]; offset[1] = screen[1] - window[1]
            }
            val doneBounds = Rect(done.left.toInt() + offset[0], done.top.toInt() + offset[1], done.right.toInt() + offset[0], done.bottom.toInt() + offset[1])
            var minimum = 255
            var maximum = 0
            for (y in doneBounds.top.coerceAtLeast(0) until doneBounds.bottom.coerceAtMost(screenshot.height) step 2) {
                for (x in doneBounds.left.coerceAtLeast(0) until doneBounds.right.coerceAtMost(screenshot.width) step 2) {
                    val colour = screenshot.getPixel(x, y)
                    val value = (Color.red(colour) + Color.green(colour) + Color.blue(colour)) / 3
                    minimum = minOf(minimum, value); maximum = maxOf(maximum, value)
                }
            }
            last?.recycle(); last = screenshot
            if (blue > 30 && maximum - minimum > 40) {
                PlatformTestStorageRegistry.getInstance().openOutputFile("image-inspector-large-landscape.png").use { assertTrue(screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                screenshot.recycle()
                return
            }
            Thread.sleep(100)
        }
        last?.let { bitmap ->
            PlatformTestStorageRegistry.getInstance().openOutputFile("image-inspector-draw-failure.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
        error("Decoded image did not become visibly painted in the native viewer")
    }
    @Test fun noteImageInspectionZoomResetAndLargeLandscapeSurviveRecreation() {
        oldScale = shell("settings get system font_scale")
        val bitmap = Bitmap.createBitmap(1600, 1000, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap); canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.rgb(25, 65, 110); paint.textSize = 64f; canvas.drawText("CELL STRUCTURE", 70f, 100f, paint)
        paint.color = Color.rgb(206, 230, 249); canvas.drawCircle(800f, 540f, 310f, paint)
        paint.color = Color.rgb(53, 115, 170); canvas.drawCircle(800f, 540f, 95f, paint)
        paint.textSize = 44f; canvas.drawText("Nucleus", 1010f, 550f, paint); canvas.drawLine(900f, 540f, 990f, 540f, paint)
        canvas.drawText("Cell membrane", 60f, 900f, paint)
        val bytes = ByteArrayOutputStream().use { output -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, output); bitmap.recycle(); output.toByteArray() }
        val asset = ImageStorage(context).import(bytes.inputStream(), "cell-diagram.png"); imageId = asset.id
        val deps = EntryPointAccessors.fromApplication(context, TestDependencies::class.java)
        runBlocking(Dispatchers.IO) {
            deps.database().clearAllTables()
            deps.repository().save(Subject("image-subject", "Illustrations"))
            deps.content().save(Note("image-note", "image-subject", title = "Cell diagrams", markdown = "![Cell structure with a labelled nucleus](media:${asset.id})"))
        }
        waitText("Illustrations"); rule.onNodeWithText("Illustrations").performClick()
        rule.onNodeWithText("Notes").performClick(); waitText("Cell diagrams")
        rule.onNodeWithText("Cell diagrams").performScrollTo().performClick()
        waitText("Inspect image"); rule.onNodeWithText("Inspect image").performClick()
        rule.waitUntil(30000) { rule.onAllNodes(hasContentDescription("Zoom in") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("Zoom in").performClick()
        rule.waitUntil(10000) { rule.onAllNodesWithText("1600 × 1000 · 100%").fetchSemanticsNodes().isEmpty() }
        rule.onNodeWithContentDescription("Reset zoom").performClick(); waitText("1600 × 1000 · 100%")
        rule.activityRule.scenario.recreate(); inspectorReady()
        val beforeFont = rule.activity
        if (beforeFont.resources.configuration.fontScale < 1.9f) {
            shell("settings put system font_scale 2.0")
            rule.waitUntil(15000) { runCatching { rule.activity !== beforeFont && !rule.activity.isDestroyed && rule.activity.resources.configuration.fontScale >= 1.9f }.getOrDefault(false) }
        }
        inspectorReady()
        val beforeRotate = rule.activity
        val rotateNeeded = beforeRotate.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        beforeRotate.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        if (rotateNeeded) {
            rule.waitUntil(15000) { runCatching { rule.activity !== beforeRotate && !rule.activity.isDestroyed && rule.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE }.getOrDefault(false) }
        }
        inspectorReady()
        rule.onNodeWithText("Done").assertIsDisplayed()
        rule.onNodeWithContentDescription("Zoom in").assertIsDisplayed()
        val web = viewer() ?: error("Image viewer was not attached")
        assertEquals("\"Image\"", evaluate(web, "document.title"))
        assertEquals("\"Cell structure with a labelled nucleus\"", evaluate(web, "document.querySelector('img').alt"))
        val nativeSize = AtomicReference<String>()
        rule.runOnUiThread { nativeSize.set("${web.width}x${web.height}") }
        val viewport = evaluate(web, "JSON.stringify({w:innerWidth,h:innerHeight,natural:document.querySelector('img').naturalWidth,rect:document.querySelector('img').getBoundingClientRect().toJSON(),max:getComputedStyle(document.querySelector('img')).maxHeight})")
        assertEquals("Image layout ${nativeSize.get()} $viewport", "true", evaluate(web, "document.querySelector('img').naturalWidth === 1600 && document.querySelector('img').getBoundingClientRect().height > 5 && document.querySelector('img').getBoundingClientRect().height <= innerHeight + 1"))
        if (InstrumentationRegistry.getArguments().getString("captureImageScreenshots") == "true") {
            capturePaintedImage(web)
        }
        rule.onNodeWithText("Done").performClick(); waitText("Record reading")
    }
}
