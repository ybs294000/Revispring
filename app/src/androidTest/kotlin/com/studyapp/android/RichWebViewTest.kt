package com.studyapp.android

import android.net.Uri
import android.view.ViewGroup
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.core.ui.RichWebView
import com.studyapp.engine.Portability
import com.studyapp.engine.RichDocument
import com.studyapp.engine.ImageMarkup
import com.studyapp.android.data.ImageStorage
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class RichWebViewTest {
    @get:Rule val activity = ActivityScenarioRule(MainActivity::class.java)
    private lateinit var web: RichWebView
    @After fun dispose() { if (::web.isInitialized) activity.scenario.onActivity { (web.parent as? ViewGroup)?.removeView(web); web.dispose() } }
    private fun show(source: String) {
        val latch = CountDownLatch(1)
        activity.scenario.onActivity {
            web = RichWebView(it, { token, _, _ -> if (token == "test-document") latch.countDown() })
            it.setContentView(web)
            web.showDocument(RichDocument.html(source, token = "test-document"), 1f)
        }
        if (!latch.await(30, TimeUnit.SECONDS)) fail("Offline renderer did not become ready: " + evaluate("JSON.stringify({url:location.href,body:document.body&&document.body.innerHTML.slice(0,1800),katex:typeof katex,bridge:typeof RevispringBridge})"))
    }
    private fun evaluate(script: String): String {
        val latch = CountDownLatch(1)
        val result = AtomicReference<String>()
        activity.scenario.onActivity { web.evaluateJavascript(script) { result.set(it); latch.countDown() } }
        assertTrue(latch.await(10, TimeUnit.SECONDS))
        return result.get()
    }
    @Test fun offlineAmsChemistryAndSyntaxFallbackUseActualBundledAssets() {
        show("Fraction \\(\\frac{1}{2}\\)\n\n\\[\\begin{bmatrix}a&b\\\\c&d\\end{bmatrix}\\]\n\n\\(\\ce{H2 + O2 -> H2O}\\)\n\n\\(\\unknownFunction{1}\\)")
        assertEquals("3", evaluate("document.querySelectorAll('.katex').length"))
        assertEquals("1", evaluate("Number(document.body.getAttribute('data-formula-errors'))"))
        assertEquals("3", evaluate("document.querySelectorAll('math').length"))
        assertEquals("true", evaluate("document.querySelector('.math-error').textContent.indexOf('unknownFunction') >= 0"))
        assertEquals("true", evaluate("document.body.getBoundingClientRect().height > 40"))
    }
    @Test fun executableMarkupUntrustedTexAndExternalResourcesCannotEscapeBoundary() {
        show("<script>window.injected=true</script><img src=\"https://invalid.example/remote.png\" onerror=\"window.injected=true\"><iframe src=\"file:///etc/passwd\"></iframe>\\(\\href{javascript:window.injected=true}{click}\\)")
        assertEquals("true", evaluate("window.injected !== true"))
        assertEquals("0", evaluate("document.querySelectorAll('iframe,form,object,embed,a').length"))
        assertEquals("3", evaluate("document.querySelectorAll('script').length"))
        assertEquals("0", evaluate("document.querySelectorAll('[onerror],[onclick]').length"))
        activity.scenario.onActivity {
            assertFalse(web.settings.allowFileAccess)
            assertFalse(web.settings.allowContentAccess)
            assertTrue(web.settings.blockNetworkLoads)
            for (uri in listOf("https://invalid.example/a", "file:///etc/passwd", "content://documents/a", "https://appassets.androidplatform.net/assets/other.txt", "https://appassets.androidplatform.net/assets/math/fonts/../secret.woff2")) {
                web.resource(Uri.parse(uri)).also { response -> assertEquals(uri, 404, response.statusCode); response.data.close() }
            }
        }
    }
    @Test fun privateImageRendersOfflineAndTamperedBytesAreBlocked() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bitmap = Bitmap.createBitmap(43, 27, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.GREEN)
        val bytes = ByteArrayOutputStream().use { output -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, output); bitmap.recycle(); output.toByteArray() }
        val storage = ImageStorage(context)
        val asset = storage.import(bytes.inputStream(), "diagram.png")
        val stored = storage.readVerified(asset.id)!!
        try {
            show("![A labelled diagram](media:${asset.id})")
            assertEquals("43", evaluate("document.querySelector('img').naturalWidth"))
            assertEquals("27", evaluate("document.querySelector('img').naturalHeight"))
            assertEquals("\"A labelled diagram\"", evaluate("document.querySelector('img').alt"))
            stored.file.writeBytes(byteArrayOf(1, 2, 3))
            activity.scenario.onActivity {
                web.resource(Uri.parse(RichDocument.ORIGIN + "/media/" + asset.id)).also { response -> assertEquals(404, response.statusCode); response.data.close() }
            }
        } finally { stored.file.parentFile!!.deleteRecursively() }
    }
    @Test fun safeSvgDecodesAsAnImageAndItsActualPixelsAreAvailableOffline() {
        val storage = ImageStorage(ApplicationProvider.getApplicationContext<Context>())
        val bytes = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"100\" height=\"60\"><rect width=\"100\" height=\"60\" fill=\"#1234cc\"/></svg>".toByteArray()
        val asset = storage.import(bytes.inputStream(), "vector.svg")
        val stored = storage.readVerified(asset.id)!!
        try {
            show("![Blue vector](media:${asset.id})")
            assertEquals("100", evaluate("document.querySelector('img').naturalWidth"))
            assertEquals("60", evaluate("document.querySelector('img').naturalHeight"))
            assertEquals("true", evaluate("document.querySelector('svg') === null"))
            assertEquals("\"18,52,204,255\"", evaluate("(function(){var c=document.createElement('canvas');c.width=100;c.height=60;c.getContext('2d').drawImage(document.querySelector('img'),0,0);return Array.from(c.getContext('2d').getImageData(50,30,1,1).data).join(',')})()"))
            activity.scenario.onActivity {
                web.resource(Uri.parse(RichDocument.ORIGIN + "/media/" + asset.id)).also { response ->
                    assertEquals(200, response.statusCode); assertEquals("image/svg+xml", response.mimeType); response.data.close()
                }
            }
        } finally { stored.file.parentFile!!.deleteRecursively() }
    }
    @Test fun localNoteLinkInvokesOnlyNativeNavigationAndKeepsPinnedDocument() {
        show("[Read the next note](note:local-note)")
        val opened = AtomicReference<String>()
        val latch = CountDownLatch(1)
        activity.scenario.onActivity { web.onOpenNote = { id -> opened.set(id); latch.countDown() } }
        evaluate("document.querySelector('a').click(); true")
        assertTrue("Local note callback was not invoked", latch.await(10, TimeUnit.SECONDS))
        assertEquals("local-note", opened.get())
        assertEquals("true", evaluate("location.href.startsWith('https://appassets.androidplatform.net/document/')"))
    }
    @Test fun scriptFreeImageDocumentSupportsNativeZoomAndReset() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bitmap = Bitmap.createBitmap(1200, 800, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.BLUE)
        val bytes = ByteArrayOutputStream().use { output -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, output); bitmap.recycle(); output.toByteArray() }
        val storage = ImageStorage(context)
        val asset = storage.import(bytes.inputStream(), "zoom-fixture.png")
        val file = storage.readVerified(asset.id)!!.file
        val loaded = CountDownLatch(1)
        val scale = AtomicReference(1f)
        try {
            activity.scenario.onActivity {
                web = RichWebView(it, { _, _, _ -> })
                web.enableImageZoom { value -> scale.set(value) }
                web.onImageLoaded = { loaded.countDown() }
                it.setContentView(web)
                web.showImage(asset.id, "Blue diagram")
            }
            assertTrue(loaded.await(30, TimeUnit.SECONDS))
            assertEquals("1200", evaluate("document.querySelector('img').naturalWidth"))
            assertEquals("0", evaluate("document.querySelectorAll('script').length"))
            assertEquals(1f, scale.get(), .05f)
            activity.scenario.onActivity { assertTrue(web.zoomIn()) }
            val zoomDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
            while (scale.get() <= 1.05f && System.nanoTime() < zoomDeadline) Thread.sleep(25)
            assertTrue("Zoom did not increase", scale.get() > 1.05f)
            activity.scenario.onActivity { web.resetImageZoom() }
            val resetDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
            while (kotlin.math.abs(scale.get() - 1f) > .05f && System.nanoTime() < resetDeadline) Thread.sleep(25)
            assertEquals(1f, scale.get(), .05f)
        } finally { file.parentFile!!.deleteRecursively() }
    }
}
