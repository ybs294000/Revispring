package com.studyapp.android.core.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import com.studyapp.engine.MediaAsset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext

data class ImageField(val id: String, val label: String)

/** URI/target/description survive recreation. The composition's import job cancels when its
 * editor leaves; a recreated editor resumes a saved pending URI and deduplicates exact bytes.
 */
@Composable fun AttachImageButton(
    fields: List<ImageField>, importImage: suspend (Uri) -> MediaAsset,
    label: String = "Attach image",
    insert: (String, MediaAsset, String) -> Unit,
) {
    var show by rememberSaveable { mutableStateOf(false) }
    var field by rememberSaveable { mutableStateOf(fields.firstOrNull()?.id.orEmpty()) }
    var description by rememberSaveable { mutableStateOf("") }
    var pendingUri by rememberSaveable { mutableStateOf<String?>(null) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    val currentInsert = rememberUpdatedState(insert)
    val currentImport = rememberUpdatedState(importImage)
    val focus = LocalFocusManager.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingUri = uri.toString()
    }
    LaunchedEffect(pendingUri) {
        val uri = pendingUri ?: return@LaunchedEffect
        var finished = false
        try {
            val asset = currentImport.value(Uri.parse(uri))
            currentCoroutineContext().ensureActive()
            currentInsert.value(field, asset, description)
            show = false
            description = ""
            finished = true
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { error = failure.message ?: "Could not attach image"; finished = true }
        finally { if (finished && pendingUri == uri) pendingUri = null }
    }
    TextButton({ error = null; show = true }, enabled = fields.isNotEmpty() && pendingUri == null) { Text(label) }
    if (show) AlertDialog(onDismissRequest = { pendingUri = null; show = false }, title = { Text(label) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (fields.size > 1) Box {
                TextButton({ menu = true }, enabled = pendingUri == null) { Text("Field: ${fields.find { it.id == field }?.label ?: "Choose field"}") }
                DropdownMenu(menu, { menu = false }) {
                    fields.forEach { target -> DropdownMenuItem({ Text(target.label) }, { field = target.id; menu = false }) }
                }
            }
            BoundedTextField(description, { description = it.replace('\n', ' ').replace('\r', ' ').replace('\t', ' '); error = null }, singleLine = true,
                enabled = pendingUri == null, label = { Text("Image description") }, modifier = Modifier.fillMaxWidth(),maxCharacters=300)
            Text("Describe what matters for someone who cannot see the image. It will be inserted at the end of the selected field. Raster images up to 20 MiB; plain SVG drawings up to 2 MiB.", style = MaterialTheme.typography.bodySmall)
            if (pendingUri != null) { LinearProgressIndicator(Modifier.fillMaxWidth()); Text("Importing image…") }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = {
        TextButton({ focus.clearFocus(); error = null; picker.launch(arrayOf("image/png", "image/jpeg", "image/webp", "image/gif", "image/svg+xml")) },
            enabled = description.isNotBlank() && fields.any { it.id == field } && pendingUri == null) { Text("Choose image") }
    }, dismissButton = { TextButton({ pendingUri = null; show = false }) { Text("Cancel") } })
}
