package com.studyapp.android.features.knowledge.ui

import com.studyapp.android.core.ui.BoundedTextField
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studyapp.android.features.app.AppViewModel
import com.studyapp.engine.*
import com.studyapp.android.data.asPack
import kotlinx.coroutines.CancellationException

@Composable internal fun DuplicateContentDialog(ref:ContentRef,vm:AppViewModel,dismiss:()->Unit,created:(ContentRef)->Unit) {
    val operationId=rememberSaveable(ref){newId()}
    val appState by vm.state.collectAsStateWithLifecycle()
    val receipt=appState.library.workspace.copies.find {it.id==operationId}
    var name by rememberSaveable(ref){mutableStateOf("")};var version by rememberSaveable(ref){mutableStateOf<String?>(null)}
    var originalTitle by rememberSaveable(ref){mutableStateOf("")};var flatten by rememberSaveable(ref){mutableStateOf(false)}
    var error by remember {mutableStateOf<String?>(null)};val busy by vm.busy.collectAsStateWithLifecycle()
    val focus=LocalFocusManager.current;val keyboard=LocalSoftwareKeyboardController.current
    fun close(){focus.clearFocus();keyboard?.hide();dismiss()}
    LaunchedEffect(ref){if(version==null)try {
        val preview=vm.duplicationPreview(ref);originalTitle=preview.title;flatten=preview.flattenAnki
        if(name.isBlank())name=com.studyapp.engine.DraftForms.label(preview.title,295)+" copy"
        version=preview.version
    }catch(cancelled:CancellationException){throw cancelled}catch(failure:Exception){error=failure.message ?: "Could not read this source"}}
    LaunchedEffect(receipt,appState.loaded){receipt?.let {saved->
        if(!saved.matches(ref,name,version.orEmpty()))error="This saved copy request changed. Cancel and start a new copy."
        else if(!ContentDuplication.contains(appState.library.asPack(),saved.created))error="This copy was already created and later removed. Start a new copy."
        else {focus.clearFocus();keyboard?.hide();created(saved.created)}
    }}
    AlertDialog(onDismissRequest={if(!busy)close()},title={Text("Duplicate collection")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
        if(version==null && error==null)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(originalTitle.isNotBlank())Text("Source: $originalTitle")
        Text("Copy the authored content and direct tags with fresh identities. Attempts, ratings, personal shortcuts and recall overrides are not copied; folder recall settings apply to the new copy.")
        Text("Internal relationships are copied. Manual relationships to other collections are omitted; embedded note/document links keep their original targets.")
        if(flatten)Text("Imported Anki cards become rendered native cards in the copy. Original Anki fields/templates/provenance stay with the original deck.")
        BoundedTextField(name,{name=it},label={Text("Copy title")},singleLine=true,enabled=version!=null && !busy,modifier=Modifier.fillMaxWidth(),maxCharacters=300)
        error?.let {Text(it,color=MaterialTheme.colorScheme.error)}
    }},confirmButton={TextButton({version?.let {expected->vm.duplicateContent(ref,name,expected,operationId)}},enabled=version!=null && name.isNotBlank() && !busy){Text("Create independent copy")}},dismissButton={TextButton(::close,enabled=!busy){Text("Cancel")}})
}
