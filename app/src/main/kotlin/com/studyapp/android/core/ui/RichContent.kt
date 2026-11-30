package com.studyapp.android.core.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.studyapp.engine.RichDocument
import com.studyapp.engine.RichDocumentStyle
import com.studyapp.engine.FormattedRichDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID

val LocalOpenDocument = staticCompositionLocalOf<((com.studyapp.engine.DocumentTarget) -> Unit)?> { null }
val LocalOpenNote = staticCompositionLocalOf<((String) -> Unit)?> { null }

/** Plain fields stay native. Formatting runs off the UI thread; WebView renders only safe content. */
@Composable fun RichContent(
    source: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.bodyLarge,
    color: Color = LocalContentColor.current, maxLines: Int = Int.MAX_VALUE, maxHeightDp: Int = 2000, onContentTap: (() -> Unit)? = null,
) {
    if (!RichDocument.needsWebRenderer(source)) { Text(source, modifier, color = color, style = style, maxLines = maxLines); return }
    val fontScale = LocalDensity.current.fontScale
    val docStyle = RichDocumentStyle(foreground = color.hex(), background = "transparent", accent = MaterialTheme.colorScheme.primary.hex(), fontSize = if (style.fontSize.isSp) style.fontSize.value else 16f,lineHeight=if(style.lineHeight.isSp && style.fontSize.isSp)(style.lineHeight.value/style.fontSize.value).coerceIn(1.2f,2.2f) else 1.55f,serif=style.fontFamily==androidx.compose.ui.text.font.FontFamily.Serif)
    val token = remember(source, docStyle, fontScale) { UUID.randomUUID().toString() }
    var document by remember(token) { mutableStateOf<Result<FormattedRichDocument>?>(null) }
    var height by remember(token) { mutableIntStateOf(32) }
    var errors by remember(token) { mutableIntStateOf(0) }
    var ready by remember(token) { mutableStateOf(false) }
    var failed by remember(token) { mutableStateOf(false) }
    var full by rememberSaveable(source) { mutableStateOf(false) }
    var inspect by rememberSaveable(source) { mutableStateOf(false) }
    LaunchedEffect(token) {
        document = withContext(Dispatchers.Default) {
            try { Result.success(RichDocument.format(source, docStyle, token)) }
            catch (error: IllegalArgumentException) { Result.failure(error) }
        }
    }
    val formatted = document?.getOrNull()
    val html = formatted?.html
    val descriptions = formatted?.images.orEmpty()
    val imageIds = descriptions.keys.toList()
    LaunchedEffect(html) {
        if (html != null) { delay(20_000); if (!ready) failed = true }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        when {
            document?.isFailure == true || failed -> {
                Text("Formatting unavailable; original source is shown.", style = MaterialTheme.typography.bodySmall)
                Text(source, color = color, style = style)
            }
            html == null -> Text(source, color = color, style = style)
            else -> {
                if (height > maxHeightDp) TextButton({ full = true }) { Text("Open full reader") }
                if (imageIds.isNotEmpty()) TextButton({ inspect = true }) { Text(if (imageIds.size == 1) "Inspect image" else "Inspect ${imageIds.size} images") }
                if (errors > 0) Text("Some formulas could not be rendered; their source is shown.", style = MaterialTheme.typography.bodySmall)
                RichFrame(html, fontScale, Modifier.fillMaxWidth().height(height.coerceIn(32, maxHeightDp.coerceAtLeast(32)).dp), onContentTap,
                    onReady = { docToken, pixels, count -> if (docToken == token) { height = pixels.coerceAtLeast(32); errors = count; ready = true } },
                    onFailed = { failed = true })
            }
        }
    }
    if (inspect && imageIds.isNotEmpty()) ImageInspectDialog(imageIds, descriptions) { inspect = false }
    if (full && html != null) Dialog(onDismissRequest = { full = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Study content", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    TextButton({ full = false }) { Text("Done") }
                }
                RichFrame(html, fontScale, Modifier.fillMaxWidth().weight(1f), null, onReady = { _, _, _ -> }, onFailed = { failed = true; full = false })
            }
        }
    }
}

@Composable fun RichPreviewDialog(title: String, fields: List<Pair<String, String>>, close: () -> Unit) {
    var help by rememberSaveable { mutableStateOf(false) }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    TextButton({ help = true }) { Text("Help") }
                    TextButton(close) { Text("Done") }
                }
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    itemsIndexed(fields.filter { it.second.isNotBlank() }) { _, (label, source) ->
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            RichContent(source)
                            HorizontalDivider()
                        }
                    }
                    if (fields.none { it.second.isNotBlank() }) item { Text("Add some content to preview it here.") }
                }
            }
        }
    }
    if (help) AlertDialog(onDismissRequest = { help = false }, title = { Text("Formatting help") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("Inline maths: \\(x^2\\) or \$x^2\$\n\nDisplay maths: \\[x^2\\] or \$\$x^2\$\$\n\nCommon AMS structures, such as aligned equations and matrices, work offline.\n\nChemistry: \\(\\ce{H2O}\\)\n\nUnsupported formulas keep their original source visible. Executable HTML and remote resources are disabled.")
        }
    }, confirmButton = { TextButton({ help = false }) { Text("Close") } })
}

@Composable fun PreviewContentButton(open: () -> Unit) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    TextButton({ focus.clearFocus(); keyboard?.hide(); open() }) { Text("Preview content") }
}

@Composable private fun RichFrame(html: String, fontScale: Float, modifier: Modifier, tap: (() -> Unit)?, onReady: (String, Int, Int) -> Unit, onFailed: () -> Unit) {
    val openNote = LocalOpenNote.current
    val openDocument = LocalOpenDocument.current
    val ready = rememberUpdatedState(onReady)
    val failed = rememberUpdatedState(onFailed)
    AndroidView(factory = { context -> RichWebView(context, { token, height, errors -> ready.value(token, height, errors) }, { failed.value() }) },
        modifier = modifier.clipToBounds(), onRelease = { it.dispose() }, update = { it.onContentTap = tap; it.onOpenNote = openNote; it.onOpenDocument = openDocument; it.showDocument(html, fontScale) })
}

private fun Color.hex(): String = String.format(Locale.ROOT, "#%06x", toArgb() and 0xffffff)
