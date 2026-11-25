package com.studyapp.android.core.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.luminance
import androidx.core.view.WindowCompat
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import android.os.Build
import android.view.WindowManager
import com.studyapp.android.data.ImageStorage
import com.studyapp.engine.ImageMarkup
import com.studyapp.engine.MediaAsset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Original bytes stay private. Native WebView pinch/pan plus explicit accessible zoom controls. */
@Composable fun ImageInspectDialog(ids: List<String>, descriptions: Map<String, String> = emptyMap(), close: () -> Unit) {
    if (ids.isEmpty()) return
    var index by rememberSaveable(ids) { mutableIntStateOf(0) }
    val id = ids[index.coerceIn(ids.indices)]
    val context = LocalContext.current
    var asset by remember(id) { mutableStateOf<MediaAsset?>(null) }
    var loaded by remember(id) { mutableStateOf(false) }
    var scale by remember(id) { mutableFloatStateOf(1f) }
    var web by remember(id) { mutableStateOf<RichWebView?>(null) }
    var pageReady by remember(id) { mutableStateOf(false) }
    var renderFailed by remember(id) { mutableStateOf(false) }
    var retry by remember(id) { mutableIntStateOf(0) }
    LaunchedEffect(id) {
        asset = withContext(Dispatchers.IO) { ImageStorage(context.applicationContext).readVerified(id)?.asset }
        loaded = true
    }
    Dialog(close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val dialogView = LocalView.current
        val lightBars = MaterialTheme.colorScheme.surface.luminance() > .5f
        SideEffect {
            val window = (dialogView.parent as? DialogWindowProvider)?.window
            window?.let {
                WindowCompat.getInsetsController(it, it.decorView).apply {
                    isAppearanceLightStatusBars = lightBars
                    isAppearanceLightNavigationBars = lightBars
                }
            }
            if (Build.VERSION.SDK_INT >= 28 && window != null) {
                val attributes = window.attributes
                if (attributes.layoutInDisplayCutoutMode != WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES) {
                    attributes.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    window.attributes = attributes
                }
            }
        }
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    Text("Image ${index + 1} of ${ids.size}", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    TextButton(close) { Text("Done") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ImageControl("Zoom in", "+", pageReady) { web?.zoomIn() }
                        ImageControl("Zoom out", "−", pageReady) { web?.zoomOut() }
                        ImageControl("Reset zoom", "↺", pageReady) { web?.resetImageZoom() }
                        if (ids.size > 1) {
                            ImageControl("Previous image", "‹", index > 0) { index-- }
                            ImageControl("Next image", "›", index < ids.lastIndex) { index++ }
                        }
                }
                if (renderFailed) {
                    Text("The image renderer stopped. Your saved image is unchanged.")
                    TextButton({ renderFailed = false; pageReady = false; retry++ }) { Text("Retry image") }
                } else if (asset != null) {
                    Text("${asset!!.width} × ${asset!!.height} · ${(scale * 100).roundToInt()}%", style = MaterialTheme.typography.bodySmall)
                    key(id, retry) {
                        val description = descriptions[id]?.take(300)?.takeIf { it.isNotBlank() } ?: asset!!.name
                        AndroidView(factory = { ctx -> RichWebView(ctx, { _, _, _ -> }, { renderFailed = true; pageReady = false }).apply {
                            enableImageZoom { scale = it }; onImageLoaded = { pageReady = true }; onImageLoading = { pageReady = false }; web = this
                        } },
                            modifier = Modifier.fillMaxWidth().weight(1f).clipToBounds(), onRelease = { it.dispose() }, update = { it.showImage(id, description) })
                    }
                } else Text(if (loaded) "This image is missing or damaged. Restore it from a bundle backup." else "Opening image…")
            }
        }
    }
}

@Composable private fun ImageControl(label: String, glyph: String, enabled: Boolean, action: () -> Unit) {
    IconButton(action, enabled = enabled, modifier = Modifier.semantics { contentDescription = label }) { Text(glyph, fontSize = 16.sp) }
}
