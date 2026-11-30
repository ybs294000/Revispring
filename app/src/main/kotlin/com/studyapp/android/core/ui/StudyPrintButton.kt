package com.studyapp.android.core.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.print.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.studyapp.engine.*
import kotlinx.coroutines.*

@Composable fun StudyPrintButton(id: String,count: Int,prepare: suspend (StudyPrintRequest)->StudyPrintContent, assessmentControls: Boolean=true) {
    var options by rememberSaveable(id){mutableStateOf(false)};var preview by rememberSaveable(id){mutableStateOf(false)}
    var first by rememberSaveable(id){mutableStateOf("1")};var last by rememberSaveable(id){mutableStateOf(minOf(count,100).toString())}
    var answers by rememberSaveable(id){mutableStateOf(false)};var hints by rememberSaveable(id){mutableStateOf(false)}
    val valid=first.toIntOrNull()?.let {a->last.toIntOrNull()?.let {b->a>=1 && b in a..count && b-a<100}}==true
    TextButton({options=true},enabled=count>0){Text("Print / Save as PDF")}
    if(options)AlertDialog(onDismissRequest={options=false},title={Text("Printable study content")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text("Choose up to 100 items (of $count). Preview a white-paper worksheet, then use Android Print or Save as PDF. This export is separate from your backup.")
        NumberField("First item",first,{first=it},maxCharacters=5);NumberField("Last item",last,{last=it},maxCharacters=5)
        if(assessmentControls)SwitchRow("Include answers",answers,"Shows model answers and explanations."){answers=it}
        if(assessmentControls)SwitchRow("Include hints",hints,"Hints can reveal clues even with answers hidden."){hints=it}
    }},confirmButton={TextButton({options=false;preview=true},enabled=valid){Text("Prepare print preview")}},dismissButton={TextButton({options=false}){Text("Cancel")}})
    if(preview)StudyPrintPreview(StudyPrintRequest(id,first.toInt(),last.toInt(),answers,hints),prepare){preview=false}
}

@Composable private fun StudyPrintPreview(request: StudyPrintRequest,prepare: suspend (StudyPrintRequest)->StudyPrintContent,dismiss: ()->Unit) {
    val context=LocalContext.current;val app=context.applicationContext
    var session by remember {mutableStateOf<StudyPrintSession?>(null)};var failure by remember {mutableStateOf<String?>(null)}
    var warnings by remember {mutableStateOf<List<String>>(emptyList())}
    LaunchedEffect(request) {
        var material: StudyPrintMaterial?=null;var adopted=false
        try {
            val content=prepare(request);warnings=content.warnings
            withContext(Dispatchers.IO){material=StudyPrintMaterial.prepare(app,content)}
            session=StudyPrintSession(app,requireNotNull(material));adopted=true
        }catch(cancelled: CancellationException){throw cancelled}catch(error: Exception){failure=error.message ?: "Could not prepare this worksheet"}
        finally{if(!adopted)material?.close()}
    }
    DisposableEffect(Unit){onDispose{session?.detach()}}
    Dialog(onDismissRequest={if(session?.status!=StudyPrintStatus.PRINTING)dismiss()},properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(shape=MaterialTheme.shapes.large,modifier=Modifier.fillMaxWidth(.95f).fillMaxHeight(.92f)) {Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("Print preview",style=MaterialTheme.typography.titleLarge)
            val current=session
            when {
                failure!=null->Text(failure!!,color=MaterialTheme.colorScheme.error)
                current==null->LinearProgressIndicator(Modifier.fillMaxWidth())
                else->{
                    AndroidView(factory={current.view},modifier=Modifier.fillMaxWidth().weight(1f))
                    if(current.status==StudyPrintStatus.LOADING)LinearProgressIndicator(Modifier.fillMaxWidth())
                    if(current.status==StudyPrintStatus.ERROR)Text("Could not finish rendering. Close and retry with a smaller worksheet.",color=MaterialTheme.colorScheme.error)
                    if(current.rendererWarnings>0)Text("${current.rendererWarnings} formulas use source text because they could not render. Check the preview before printing.")
                }
            }
            if(warnings.any {it.startsWith("Audio")})Text("Audio is omitted from this worksheet.",style=MaterialTheme.typography.bodySmall)
            Text("Android's final preview controls paper size and pages. Review it before saving; very wide formulas or tables may need landscape paper.",style=MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Button({
                    val activity=context.activity();val manager=activity?.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                    if(manager==null){failure="Printing is unavailable on this device"}
                    else current?.takeIf {it.status==StudyPrintStatus.READY}?.let {owner->
                        var activeAdapter:PrintDocumentAdapter?=null
                        try{val adapter=owner.adapter();activeAdapter=adapter;manager.print("Revispring worksheet",adapter,PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).setColorMode(PrintAttributes.COLOR_MODE_COLOR).build())}
                        catch(_: Exception){activeAdapter?.onFinish();failure="Could not open Android printing. Close and retry."}
                    }
                },enabled=current?.status==StudyPrintStatus.READY){Text("Open Android print")}
                TextButton(dismiss,enabled=current?.status!=StudyPrintStatus.PRINTING){Text("Close print preview")}
            }
        }}
    }
}
private fun Context.activity(): Activity?=when(this){is Activity->this;is ContextWrapper->if(baseContext!==this)baseContext.activity() else null;else->null}
