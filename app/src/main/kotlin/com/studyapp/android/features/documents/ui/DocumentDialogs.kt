package com.studyapp.android.features.documents.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studyapp.android.core.ui.*
import com.studyapp.android.features.app.*
import com.studyapp.engine.*
import kotlinx.serialization.encodeToString

@Composable internal fun AnnotationDialog(documentId: String,initial: PdfAnnotation,expected: PdfAnnotation?,vm: AppViewModel,dismiss: ()->Unit) {
    val original=rememberSaveable(initial.id){Portability.json.encodeToString(expected)}.let {Portability.json.decodeFromString<PdfAnnotation?>(it)}
    var text by rememberSaveable(initial.id){mutableStateOf(initial.text)}
    var color by rememberSaveable(initial.id){mutableStateOf(initial.color)}
    val focus=LocalFocusManager.current
    val busy by vm.busy.collectAsStateWithLifecycle()
    AlertDialog(onDismissRequest={if(!busy)dismiss()},title={Text(if(initial.kind==PdfAnnotationKind.HIGHLIGHT)"Highlight selected area" else "Page note")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        BoundedTextField(text,{text=it},label={Text(if(initial.kind==PdfAnnotationKind.HIGHLIGHT)"Highlight note (optional)" else "Annotation text")},minLines=3,maxLines=8,modifier=Modifier.fillMaxWidth(),maxCharacters=5000)
        Text("Color")
        FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {HighlightColor.entries.forEach {value->FilterChip(color==value,{color=value},label={Text(value.name.lowercase().replaceFirstChar {it.uppercase()})})}}
    }},confirmButton={TextButton({focus.clearFocus();vm.documentAnnotation(documentId,initial.copy(text=text,color=color),original,dismiss)},enabled=!busy && (initial.kind==PdfAnnotationKind.HIGHLIGHT || text.isNotBlank())){Text("Save annotation")}},dismissButton={TextButton(dismiss,enabled=!busy){Text("Cancel")}})
}
@Composable internal fun DocumentMetadataDialog(document: StudyDocument,state: AppState,vm: AppViewModel,dismiss: ()->Unit) {
    val expected=rememberSaveable(document.id){Portability.json.encodeToString(document.copy(lastPage=0,annotations=emptyList(),bookmarks=emptyList()))}.let {Portability.json.decodeFromString<StudyDocument>(it)}
    var title by rememberSaveable(document.id){mutableStateOf(expected.title)};var unit by rememberSaveable(document.id){mutableStateOf(expected.unitId)}
    val focus=LocalFocusManager.current
    val busy by vm.busy.collectAsStateWithLifecycle()
    AlertDialog(onDismissRequest={if(!busy)dismiss()},title={Text("Document details")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        BoundedTextField(title,{title=it},label={Text("Document title")},modifier=Modifier.fillMaxWidth(),maxCharacters=300)
        ChapterPicker(state.library.chapters.filter {it.subjectId==document.subjectId},unit){unit=it}
    }},confirmButton={TextButton({focus.clearFocus();vm.documentMetadata(expected,title,unit,dismiss)},enabled=!busy && title.isNotBlank()){Text("Save details")}},dismissButton={TextButton(dismiss,enabled=!busy){Text("Cancel")}})
}
@Composable internal fun BookmarkDialog(doc: StudyDocument,choose: (Int)->Unit,dismiss: ()->Unit) {
    AlertDialog(onDismissRequest=dismiss,title={Text("PDF bookmarks")},text={
        if(doc.bookmarks.isEmpty())Text("Bookmark a page to find it quickly.") else LazyColumn(Modifier.heightIn(max=400.dp)) {items(doc.bookmarks.sortedBy {it.page},key={it.id}) {mark->TextButton({choose(mark.page);dismiss()}){Text("Page ${mark.page+1}"+mark.label.takeIf {it.isNotBlank()}?.let {" · $it"}.orEmpty())}}}
    },confirmButton={TextButton(dismiss){Text("Close")}})
}
@Composable internal fun ExcerptDialog(doc: StudyDocument,page: Int,quote: String,region: PdfRegion?,card: Boolean,state: AppState,vm: AppViewModel,dismiss: ()->Unit) {
    val actionId=rememberSaveable {newId()};val owner=rememberSaveable {newId()}
    var text by rememberSaveable {mutableStateOf(quote)}
    var title by rememberSaveable {mutableStateOf(if(card)"" else "${doc.title} · page ${page+1}".take(300))}
    var image by rememberSaveable {mutableStateOf(region!=null)}
    var deckId by rememberSaveable {mutableStateOf<String?>(null)}
    var choosing by remember {mutableStateOf(false)}
    val decks=state.library.study.decks.filter {it.subjectId==doc.subjectId}
    val focus=LocalFocusManager.current
    val busy by vm.busy.collectAsStateWithLifecycle()
    val close={vm.closeImageDraft(owner,dismiss)}
    AlertDialog(onDismissRequest={if(!busy)close()},title={Text(if(card)"Card from PDF passage" else "Note from PDF passage")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Text("Review the excerpt before saving. Source page ${page+1} is linked; the new content uses ordinary note/card recall settings.")
        BoundedTextField(title,{title=it},label={Text(if(card)"Card question" else "Note title")},minLines=if(card)2 else 1,modifier=Modifier.fillMaxWidth(),maxCharacters=if(card)20000 else 300)
        BoundedTextField(text,{text=it},label={Text("Excerpt text")},minLines=4,maxLines=10,modifier=Modifier.fillMaxWidth(),maxCharacters=20000)
        if(region!=null)SwitchRow("Include selected page image",image,"The cropped region is copied into the new content."){image=it}
        if(card) Box {
            OutlinedButton({choosing=true}){Text("Deck: "+(decks.find {it.id==deckId}?.title ?: "Choose deck"))}
            DropdownMenu(choosing,{choosing=false}) {decks.forEach {deck->DropdownMenuItem({Text(deck.title)},{deckId=deck.id;choosing=false})}}
        }
        if(card && decks.isEmpty())Text("Create a flashcard deck in this subject first.")
    }},confirmButton={TextButton({focus.clearFocus();vm.documentExcerpt(doc,page,text,if(image)region else null,actionId,title,if(card)deckId else null,owner,dismiss)},enabled=!busy && title.isNotBlank() && (text.isNotBlank() || (image && region!=null)) && (!card || deckId!=null)){Text(if(card)"Create flashcard" else "Create note")}},dismissButton={TextButton(close,enabled=!busy){Text("Cancel")}})
}
