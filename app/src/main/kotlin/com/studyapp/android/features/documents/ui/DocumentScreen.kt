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
import com.studyapp.android.core.ui.*
import com.studyapp.android.data.DocumentPage
import com.studyapp.android.features.app.*
import com.studyapp.engine.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString

@Composable fun DocumentScreen(id: String,requestedPage: Int,state: AppState,vm: AppViewModel,open: (String)->Unit) {
    val doc=state.library.workspace.documents.find {it.id==id} ?: run {EmptyState("Document unavailable","Return to your document library or restore its bundle.");return}
    val asset=state.library.workspace.attachments.find {it.id==doc.assetId}
    val pages=asset?.pages ?: 0
    if(pages==0){EmptyState("PDF file unavailable","Restore a document bundle containing its original file.");return}
    var page by rememberSaveable(id,requestedPage){mutableIntStateOf((if(requestedPage>=0)requestedPage else doc.lastPage).coerceIn(0,pages-1))}
    var zoom by rememberSaveable(id){mutableFloatStateOf(1f)}
    var reload by remember {mutableIntStateOf(0)}
    var tools by rememberSaveable(id){mutableStateOf(false)}
    var options by rememberSaveable(id){mutableStateOf(false)}
    var annotations by rememberSaveable(id){mutableStateOf(true)}
    var selectionJson by rememberSaveable(id,page){mutableStateOf<String?>(null)}
    val region=selectionJson?.let {Portability.json.decodeFromString<PdfRegion>(it)}
    var quote by rememberSaveable(id,page){mutableStateOf("")}
    var selecting by rememberSaveable {mutableStateOf(false)}
    var jumping by rememberSaveable {mutableStateOf(false)}
    var bookmarks by rememberSaveable {mutableStateOf(false)}
    var metadata by rememberSaveable {mutableStateOf(false)}
    var annotating by rememberSaveable {mutableStateOf<String?>(null)}
    var existingAnnotation by rememberSaveable {mutableStateOf(false)}
    var removing by rememberSaveable {mutableStateOf<String?>(null)}
    var creating by rememberSaveable {mutableStateOf<String?>(null)}
    val output=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")){uri->if(uri!=null)vm.exportPdf(uri,doc)}
    LaunchedEffect(id,page){vm.documentPage(id,page)}
    val rendered by produceState<kotlin.Result<DocumentPage>?>(null,id,doc.assetId,page,reload) {
        value=null
        try {value=kotlin.Result.success(vm.renderDocument(doc,page))}catch(cancelled: CancellationException){throw cancelled}catch(error: Exception){value=kotlin.Result.failure(error)}
    }
    val loaded=rendered?.getOrNull()
    val stale=loaded!=null && (loaded.assetId!=doc.assetId || loaded.index!=page)
    val current=loaded?.takeIf {!stale}
    val scope=rememberCoroutineScope()
    var extracting by remember {mutableStateOf(false)}
    val notes=doc.annotations.filter {it.page==page}
    fun choose(region: PdfRegion){selectionJson=Portability.json.encodeToString(region)}
    fun annotation(kind: PdfAnnotationKind) {
        existingAnnotation=false
        annotating=Portability.json.encodeToString(PdfAnnotation(page=page,kind=kind,region=region,createdAt=System.currentTimeMillis()))
    }
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item {Text(doc.title,style=MaterialTheme.typography.titleLarge)}
        item {FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedButton({page--},enabled=page>0){Text("Previous page")}
            TextButton({jumping=true}){Text("Page ${page+1} of $pages")}
            OutlinedButton({page++},enabled=page<pages-1){Text("Next page")}
        }}
        item {
            when {
                rendered==null || stale->Column {LinearProgressIndicator(Modifier.fillMaxWidth());Text("Opening page…")}
                current==null->Column {Text(rendered?.exceptionOrNull()?.message ?: "Could not open this PDF page. It may be damaged or encrypted.");TextButton({reload++}){Text("Retry page")}}
                else->PdfViewport(current.bitmap,page,zoom,region,notes,::choose)
            }
        }
        item {FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            TextButton({zoom=(zoom-.5f).coerceAtLeast(1f)},enabled=zoom>1f){Text("Zoom out")}
            Text("${(zoom*100).toInt()}%",modifier=Modifier.padding(top=12.dp))
            TextButton({zoom=(zoom+.5f).coerceAtMost(4f)},enabled=zoom<4f){Text("Zoom in")}
            TextButton({zoom=1f}){Text("Fit page width")}
        }}
        item {FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            TextButton({vm.documentBookmark(id,page)}){Text(if(doc.bookmarks.any {it.page==page})"Remove page bookmark" else "Bookmark page")}
            TextButton({bookmarks=true}){Text("Bookmarks (${doc.bookmarks.size})")}
            TextButton({tools=!tools}){Text(if(tools)"Hide selection tools" else "Selection & study tools")}
            TextButton({options=!options}){Text(if(options)"Hide document options" else "Document options")}
        }}
        if(options)item {Column(verticalArrangement=Arrangement.spacedBy(6.dp)) {
            TextButton({metadata=true}){Text("Edit document details")}
            ExportBundleButton(BundleSelection(collectionIds=setOf(id)),label="Export document bundle",export=vm::exportSelection)
            TextButton({output.launch(doc.title.filter {it !in "/\\:*?\"<>|\r\n"}.take(100).ifBlank {"Document"}+".pdf")}){Text("Export original PDF")}
            Text("The original PDF export excludes Revispring annotations. Use a document bundle to preserve those annotations and bookmarks.",style=MaterialTheme.typography.bodySmall)
        }}
        if(tools) {
            item {Text("Select a region by long-press and drag, or enter exact bounds. Scroll inside a zoomed page to move around it.")}
            item {FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                OutlinedButton({selecting=true}){Text("Set selection bounds")}
                TextButton({choose(PdfRegion(0,0,10000,10000))}){Text("Select whole page")}
                TextButton({selectionJson=null}){Text("Clear page selection")}
            }}
            if(region!=null)item {Text("Area: ${region.left/100f}%–${region.right/100f}% across, ${region.top/100f}%–${region.bottom/100f}% down",style=MaterialTheme.typography.bodySmall)}
            item {TextButton({
                val selectedPage=page;val selectedRegion=region;val selectedRegionKey=selectionJson;val previousQuote=quote
                scope.launch {
                    extracting=true
                    try {
                        val text=if(selectedRegion==null)DocumentStudy.selectedText(current?.text.orEmpty(),null) else vm.selectedDocumentText(doc,selectedPage,selectedRegion)
                        if(page!=selectedPage || selectionJson!=selectedRegionKey || quote!=previousQuote)vm.message.value="The page, selection or excerpt changed. Read the selected text again."
                        else if(text.isBlank())vm.message.value="No selectable text was found. Use a page image or enter an excerpt."
                        else quote=text
                    }catch(cancelled: CancellationException){throw cancelled}catch(_: Exception){vm.message.value="Could not extract this passage. Use its page image or enter text instead."}
                    finally {extracting=false}
                }
            },enabled=current?.hasTextExtraction==true && !extracting){Text(if(region==null)"Use page text" else "Use text lines in selected area")}
                if(extracting)LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("PDF extraction includes complete text lines touching the selected area, up to 200 lines per page and 20,000 excerpt characters. Review and trim the editable excerpt before saving; scanned or unusual pages may need manual text or a cropped image.",style=MaterialTheme.typography.bodySmall)
            }
            if(current!=null && current.text.isEmpty())item {Text("Text extraction is unavailable on this Android version or this page is scanned. Use a cropped region or enter an excerpt below.",style=MaterialTheme.typography.bodySmall)}
            item {BoundedTextField(quote,{quote=it},label={Text("Selected passage or your excerpt")},minLines=3,maxLines=8,modifier=Modifier.fillMaxWidth(),maxCharacters=20000)}
            item {FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                OutlinedButton({annotation(PdfAnnotationKind.HIGHLIGHT)},enabled=region!=null){Text("Highlight selected area")}
                OutlinedButton({annotation(PdfAnnotationKind.NOTE)}){Text("Add page note")}
                Button({creating="note"},enabled=quote.isNotBlank() || region!=null){Text("Create note from passage")}
                OutlinedButton({creating="card"},enabled=quote.isNotBlank() || region!=null){Text("Create flashcard from passage")}
            }}
        }
        item {TextButton({annotations=!annotations}){Text((if(annotations)"Hide" else "Show")+" page annotations (${notes.size})")}}
        if(annotations)items(notes,key={it.id}) {record->OutlinedCard(Modifier.fillMaxWidth()) {Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Text(if(record.kind==PdfAnnotationKind.HIGHLIGHT)"Highlighted area · ${record.color.name.lowercase()}" else "Page note",style=MaterialTheme.typography.labelLarge)
            if(record.text.isNotBlank())RichContent(record.text)
            FlowRow {TextButton({existingAnnotation=true;annotating=Portability.json.encodeToString(record)}){Text("Edit annotation")};TextButton({removing=Portability.json.encodeToString(record)}){Text("Delete annotation")}}
        }}}
    }
    if(jumping) PageDialog(page,pages,{jumping=false}){page=it;jumping=false}
    if(selecting) SelectionDialog(region ?: PdfRegion(2500,2500,7500,7500),{selecting=false}){choose(it);selecting=false}
    if(bookmarks)BookmarkDialog(doc,{page=it},{bookmarks=false})
    if(metadata)DocumentMetadataDialog(doc,state,vm){metadata=false}
    annotating?.let {encoded->val initial=Portability.json.decodeFromString<PdfAnnotation>(encoded);AnnotationDialog(id,initial,if(existingAnnotation)initial else null,vm){annotating=null}}
    removing?.let {encoded->val expected=Portability.json.decodeFromString<PdfAnnotation>(encoded);ConfirmDialog("Delete annotation?","The PDF original and other annotations stay unchanged.",{removing=null}){vm.documentAnnotation(id,null,expected){removing=null}}}
    creating?.let {kind->ExcerptDialog(doc,page,quote,region,kind=="card",state,vm){creating=null}}
}
