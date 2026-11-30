package com.studyapp.android.features.documents.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studyapp.android.core.ui.*
import com.studyapp.android.features.app.*
import com.studyapp.engine.*

@Composable fun DocumentsScreen(subjectId: String?,state: AppState,vm: AppViewModel,open: (String)->Unit) {
    var selected by rememberSaveable(subjectId) {mutableStateOf(subjectId ?: state.library.subjects.firstOrNull { !it.archived }?.id)}
    var unit by rememberSaveable(selected) {mutableStateOf<String?>(null)}
    var search by rememberSaveable {mutableStateOf("")}
    var pendingId by rememberSaveable {mutableStateOf<String?>(null)}
    var pendingSubject by rememberSaveable {mutableStateOf<String?>(null)}
    var pendingUnit by rememberSaveable {mutableStateOf<String?>(null)}
    val busy by vm.busy.collectAsStateWithLifecycle()
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {uri->
        val id=pendingId;val subject=pendingSubject;val chapter=pendingUnit;pendingId=null;pendingSubject=null;pendingUnit=null
        if(uri!=null && id!=null && subject!=null)vm.importPdf(uri,subject,chapter,id)
    }
    val docs=state.library.workspace.documents.filter {it.subjectId==selected && (unit==null || it.unitId==unit) && it.title.contains(search,true)}
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item {PageTitle("PDF documents","Read and annotate your own documents offline. Original files stay unchanged; use a document bundle to keep annotations and bookmarks.")}
        if(subjectId==null)item {SubjectPicker(state.library.subjects,selected){selected=it}}
        if(selected!=null) {
            item {ChapterPicker(state.library.chapters.filter {it.subjectId==selected},unit){unit=it}}
            item {Button({pendingId=newId();pendingSubject=selected;pendingUnit=unit;picker.launch(arrayOf("application/pdf","application/octet-stream"))},enabled=!busy && pendingId==null){Text("Import PDF")}}
            item {BoundedTextField(search,{search=it},label={Text("Find a document")},modifier=Modifier.fillMaxWidth(),maxCharacters=300)}
            if(docs.isEmpty())item {EmptyState("No matching documents","Import a PDF, or change the selected chapter or search.")}
            items(docs,key={it.id}) {doc->OutlinedCard(onClick={open("document/${doc.id}")},modifier=Modifier.fillMaxWidth()) {Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                Text(doc.title,style=MaterialTheme.typography.titleMedium)
                val pages=state.library.workspace.attachments.find {it.id==doc.assetId}?.pages ?: 0
                Text("$pages pages · resume page ${doc.lastPage+1} · ${doc.annotations.size} annotations · ${doc.bookmarks.size} bookmarks")
            }}}
        } else item {EmptyState("Choose a subject","Create a subject in Library before importing documents.")}
    }
}
