package com.studyapp.android.core.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.webkit.*
import androidx.annotation.Keep
import androidx.webkit.WebViewAssetLoader
import com.studyapp.engine.RichDocument
import com.studyapp.engine.validMediaId
import com.studyapp.engine.NoteLinks
import com.studyapp.engine.ImageMarkup
import com.studyapp.android.data.ImageStorage
import java.io.ByteArrayInputStream
import java.util.UUID

/** Javascript runs only the bundled maths renderer. Source HTML is sanitized by RichDocument;
 * CSP and this resource allowlist independently block navigation, user scripts and networking.
 */
@SuppressLint("SetJavaScriptEnabled")
internal class RichWebView(context: Context, private val ready: (String, Int, Int) -> Unit, private val failed: () -> Unit = {}) : WebView(context) {
    private val assets = WebViewAssetLoader.Builder().addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context)).build()
    private val images = ImageStorage(context.applicationContext)
    private data class Document(val html: String, val path: String)
    @Volatile private var currentDocument: Document? = null
    private var closed = false
    var onContentTap: (() -> Unit)? = null
    var onOpenNote: ((String) -> Unit)? = null
    var onOpenDocument: ((com.studyapp.engine.DocumentTarget) -> Unit)? = null
    var onImageScale: ((Float) -> Unit)? = null
    var onImageLoaded: (() -> Unit)? = null
    var onImageLoading: (() -> Unit)? = null
    private var imageDocument: Pair<String, String>? = null
    private var initialImageScale: Float? = null
    private var imageScale = 1f
    private var previousY = 0f
    private val taps = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onSingleTapUp(e: MotionEvent): Boolean = onContentTap?.let { it(); true } ?: false
    })
    init {
        setBackgroundColor(Color.TRANSPARENT)
        outlineProvider = ViewOutlineProvider.BOUNDS
        clipToOutline = true
        settings.apply {
            javaScriptEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            blockNetworkLoads = true
            domStorageEnabled = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            defaultTextEncodingName = "UTF-8"
        }
        addJavascriptInterface(Bridge(), "RevispringBridge")
        webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) = request.deny()
        }
        webViewClient = object : WebViewClient() {
            override fun onScaleChanged(view: WebView, oldScale: Float, newScale: Float) {
                if (!closed && onImageScale != null && newScale.isFinite() && newScale > 0f) {
                    imageScale = newScale
                    onImageScale?.invoke(newScale / (initialImageScale ?: 1f))
                }
            }
            override fun onPageFinished(view: WebView, url: String) {
                val path = currentDocument?.path
                if (!closed && onImageScale != null && path != null && url == RichDocument.ORIGIN + path) {
                    postVisualStateCallback(0L, object : VisualStateCallback() {
                        override fun onComplete(requestId: Long) {
                            if (!closed && currentDocument?.path == path) { onImageScale?.invoke(imageScale / (initialImageScale ?: 1f)); onImageLoaded?.invoke() }
                        }
                    })
                }
            }
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val id = if (request.isForMainFrame) NoteLinks.target(request.url.toString()) else null
                if (id != null) post { if (!closed) onOpenNote?.invoke(id) }
                val document=if(request.isForMainFrame)com.studyapp.engine.DocumentLinks.target(request.url.toString()) else null
                if(document!=null)post {if(!closed)onOpenDocument?.invoke(document)}
                return true
            }
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse = resource(request.url)
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                failed(); dispose(); return true
            }
        }
    }
    fun enableImageZoom(changed: (Float) -> Unit) {
        onImageScale = changed
        // The image viewport explicitly starts at CSS scale 1; Android reports physical/CSS
        // scale, including density. Page-finished can precede the first scale callback.
        initialImageScale = resources.displayMetrics.density
        imageScale = initialImageScale ?: 1f
        settings.setSupportZoom(true)
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.useWideViewPort = true
    }
    fun resetImageZoom() { if (!closed) zoomBy((initialImageScale ?: 1f) / imageScale.coerceAtLeast(.01f)) }
    fun showImage(id: String, description: String) {
        imageDocument = id to description
        updateImageDocument()
    }
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateImageDocument()
    }
    private fun updateImageDocument() {
        val source = imageDocument ?: return
        if (closed || width <= 0 || height <= 0) return
        val density = resources.displayMetrics.density
        val html = ImageMarkup.document(source.first, source.second, (width / density).toInt().coerceAtLeast(1), (height / density).toInt().coerceAtLeast(1))
        if (currentDocument?.html != html) onImageLoading?.invoke()
        showDocument(html, 1f)
    }
    fun showDocument(html: String, fontScale: Float) {
        if (closed) return
        val zoom = (fontScale * 100).toInt().coerceAtLeast(1)
        val zoomChanged = settings.textZoom != zoom
        settings.textZoom = zoom
        if ((currentDocument?.html == html && !zoomChanged) || closed) return
        val document = Document(html, "/document/${UUID.randomUUID()}/index.html")
        currentDocument = document
        loadUrl(RichDocument.ORIGIN + document.path)
    }
    internal fun resource(uri: Uri): WebResourceResponse {
        val path = uri.path.orEmpty()
        val local = uri.scheme == "https" && uri.host == "appassets.androidplatform.net" && (uri.port == -1 || uri.port == 443) && uri.query == null && uri.fragment == null
        val document = currentDocument
        if (local && document != null && path == document.path) return WebResourceResponse("text/html", "UTF-8", 200, "OK", mapOf("Cache-Control" to "no-store"), ByteArrayInputStream(document.html.toByteArray(Charsets.UTF_8)))
        if (local && path.startsWith("/media/")) {
            val id = path.removePrefix("/media/")
            if (!validMediaId(id)) return blocked()
            val image = images.readVerified(id) ?: return blocked()
            return try {
                WebResourceResponse(image.asset.mimeType, null, 200, "OK", mapOf("Cache-Control" to "no-store", "X-Content-Type-Options" to "nosniff"), image.open())
            } catch (_: java.io.IOException) { blocked() }
        }
        val allowed = local && (
            path in setOf("/assets/math/katex.min.js", "/assets/math/katex.min.css", "/assets/math/contrib/mhchem.min.js", "/assets/study-renderer.js") ||
                path.matches(Regex("/assets/math/fonts/[A-Za-z0-9_-]+\\.woff2"))
            )
        return if (allowed) assets.shouldInterceptRequest(uri) ?: blocked() else blocked()
    }
    private fun blocked() = WebResourceResponse("text/plain", "UTF-8", 404, "Unavailable", mapOf("Cache-Control" to "no-store"), ByteArrayInputStream(byteArrayOf()))
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (taps.onTouchEvent(event) && event.actionMasked == MotionEvent.ACTION_UP) { performClick(); return true }
        if (event.actionMasked == MotionEvent.ACTION_DOWN) previousY = event.y
        val direction = if (previousY - event.y >= 0) 1 else -1
        val handled = super.onTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_MOVE) previousY = event.y
        // Let Compose scroll the surrounding study page when this document has no more to scroll.
        parent?.requestDisallowInterceptTouchEvent(canScrollVertically(direction))
        return handled
    }
    override fun performClick(): Boolean = super.performClick()
    fun dispose() {
        if (closed) return
        closed = true
        onOpenNote=null;onOpenDocument=null
        (parent as? ViewGroup)?.removeView(this)
        stopLoading(); removeJavascriptInterface("RevispringBridge"); destroy()
    }
    @Keep private inner class Bridge {
        @JavascriptInterface fun contentReady(token: String, height: Int, errors: Int) {
            if (token.length > 64 || height !in 0..10_000_000 || errors !in 0..500) return
            post { if (!closed) ready(token, height, errors) }
        }
    }
}
