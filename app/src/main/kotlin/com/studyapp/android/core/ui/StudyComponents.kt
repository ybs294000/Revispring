package com.studyapp.android.core.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studyapp.engine.*

@Composable fun ChapterPicker(chapters: List<Chapter>, selected: String?, onSelect: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton({ open = true }, Modifier.fillMaxWidth()) { Text("Chapter: " + (chapters.find { it.id == selected }?.name ?: "None")) }
    if (open) AlertDialog(onDismissRequest = { open = false }, title = { Text("Choose chapter") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            TextButton({ onSelect(null); open = false }) { Text("No chapter") }
            chapters.forEach { c -> TextButton({ onSelect(c.id); open = false }) { Text(c.name) } }
        }
    }, confirmButton = { TextButton({ open = false }) { Text("Close") } })
}
@Composable fun SubjectPicker(subjects: List<Subject>, selected: String?, onSelect: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton({ open = true }, Modifier.fillMaxWidth()) { Text("Subject: " + (subjects.find { it.id == selected }?.name ?: "General study")) }
    if (open) AlertDialog(onDismissRequest = { open = false }, title = { Text("Choose subject") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            TextButton({ onSelect(null); open = false }) { Text("General study") }
            subjects.filter { !it.archived }.forEach { s -> TextButton({ onSelect(s.id); open = false }) { Text(s.name) } }
        }
    }, confirmButton = { TextButton({ open = false }) { Text("Close") } })
}
@Composable fun EditorActions(dirty: Boolean, saving: Boolean, onSave: () -> Unit, onBack: () -> Unit) {
    var discard by rememberSaveable { mutableStateOf(false) }
    BackHandler(saving) { /* Complete the in-flight save before leaving the editor. */ }
    BackHandler(dirty && !saving) { discard = true }
    Button(onSave, Modifier.fillMaxWidth(), enabled = !saving) { Text(if (saving) "Saving…" else "Save") }
    TextButton({ if (dirty) discard = true else onBack() }, enabled = !saving) { Text("Cancel") }
    if (discard) ConfirmDialog("Discard changes?", "Your unsaved changes will be lost.", { discard = false }, onBack)
}
@Composable private fun InlineMarkdown(text: String, modifier: Modifier = Modifier, style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodyLarge) {
    val formatted = remember(text) { buildAnnotatedString {
        val pattern = Regex("\\*\\*([^*]+)\\*\\*|`([^`]+)`|\\*([^*]+)\\*")
        var position = 0
        pattern.findAll(text).forEach { match ->
            append(text.substring(position, match.range.first))
            when {
                match.groups[1] != null -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(match.groupValues[1]) }
                match.groups[2] != null -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(match.groupValues[2]) }
                else -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(match.groupValues[3]) }
            }
            position = match.range.last + 1
        }
        append(text.substring(position))
    } }
    Text(formatted, modifier, style = style)
}
@Composable fun MarkdownContent(markdown: String,reading:ReadingPreferences?=null) {
    val body=if(reading==null)MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyLarge.copy(fontSize=reading.fontSp.sp,lineHeight=(reading.fontSp*reading.lineHeightPercent/100f).sp,fontFamily=if(reading.serif)FontFamily.Serif else FontFamily.Default)
    @Composable fun heading(level:Int):androidx.compose.ui.text.TextStyle=if(reading==null)when(level){1->MaterialTheme.typography.headlineMedium;2->MaterialTheme.typography.headlineSmall;else->MaterialTheme.typography.titleLarge} else body.copy(fontSize=(reading.fontSp*when(level){1->1.65f;2->1.4f;else->1.2f}).sp,lineHeight=(reading.fontSp*when(level){1->2f;2->1.8f;else->1.6f}).sp,fontWeight=FontWeight.SemiBold)
    if (RichDocument.needsWebRenderer(markdown)) { RichContent(markdown,style=body); return }
    val blocks = remember(markdown) { MarkdownNotes.blocks(markdown) }
    SelectionContainer {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            blocks.forEach { block -> when (block.kind) {
                MarkdownKind.HEADING -> InlineMarkdown(block.text, style = heading(block.level))
                MarkdownKind.BULLET -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Text("•"); InlineMarkdown(block.text, Modifier.weight(1f),style=body) }
                MarkdownKind.CODE -> Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.small) { Text(block.text, Modifier.fillMaxWidth().padding(12.dp), fontFamily = FontFamily.Monospace,style=body) }
                MarkdownKind.QUOTE -> Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) { InlineMarkdown(block.text, Modifier.fillMaxWidth().padding(12.dp),style=body) }
                MarkdownKind.PARAGRAPH -> InlineMarkdown(block.text,style=body)
            } }
        }
    }
}
