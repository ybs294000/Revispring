package com.studyapp.android.features.knowledge.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.studyapp.android.core.ui.*
import com.studyapp.android.data.asPack
import com.studyapp.android.features.app.*
import com.studyapp.android.features.knowledge.contentRoute
import com.studyapp.android.features.knowledge.contentDestination
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import com.studyapp.engine.*
import kotlinx.coroutines.*

internal data class IndexLoad(val index:ContentIndex?=null,val loading:Boolean=true,val error:String?=null)
/** Personal shortcut writes and study history do not invalidate the content-text index. */
@Composable internal fun rememberContentIndex(pack:StudyPack,subject:String?=null,unit:String?=null):IndexLoad {
    val input=remember(pack){pack.copy(attempts=emptyList(),reviews=emptyList(),reviewLogs=emptyList(),learningStates=emptyList(),learningEvents=emptyList(),sessions=emptyList(),plans=emptyList(),preferences=null,ankiArchives=emptyList(),recallPolicies=emptyList(),examPresets=emptyList(),workspace=pack.workspace.copy(assessments=emptyList(),trash=emptyList(),recoveryEvents=emptyList(),copies=emptyList(),editorSaves=emptyList(),knowledge=KnowledgeState(tags=pack.workspace.knowledge.tags,relations=pack.workspace.knowledge.relations)))}
    val loaded by produceState(IndexLoad(),input,subject,unit) {
        value=value.copy(loading=true,error=null)
        try {val index=withContext(Dispatchers.Default){val job=currentCoroutineContext();ContentIndex.build(input,subject,unit){job.ensureActive()}};value=IndexLoad(index,false)}
        catch(cancelled:CancellationException){throw cancelled}
        catch(error:Exception){value=IndexLoad(null,false,error.message ?: "Could not search this library. Try a smaller subject or chapter.")}
    }
    return loaded
}
private enum class KnowledgeView(val label:String){SEARCH("Search"),FAVOURITES("Favourites"),PINS("Pinned"),RECENT("Recent")}
@Composable fun KnowledgeScreen(state:AppState,vm:AppViewModel,open:(String)->Unit) {
    val focus=LocalFocusManager.current;val keyboard=LocalSoftwareKeyboardController.current
    fun navigate(route:String){focus.clearFocus();keyboard?.hide();open(route)}
    val pack=remember(state.library){state.library.asPack()};val knowledge=pack.workspace.knowledge
    var query by rememberSaveable {mutableStateOf("")};var modeName by rememberSaveable {mutableStateOf(KnowledgeView.SEARCH.name)}
    val mode=KnowledgeView.valueOf(modeName)
    val missing by produceState<Set<ContentRef>>(emptySet(),pack){value=withContext(Dispatchers.Default){val k=pack.workspace.knowledge;(k.favourites+k.pins+k.recent.map {it.ref})-ContentCatalog.refs(pack)}}
    var cleanup by remember {mutableStateOf<Set<ContentRef>?>(null)}
    var subject by rememberSaveable {mutableStateOf<String?>(null)};var unit by rememberSaveable(subject){mutableStateOf<String?>(null)}
    var kindName by rememberSaveable {mutableStateOf<String?>(null)};var tag by rememberSaveable {mutableStateOf<String?>(null)}
    var archived by rememberSaveable {mutableStateOf(false)};var filters by rememberSaveable {mutableStateOf(false)}
    var help by rememberSaveable {mutableStateOf(false)}
    var picker by rememberSaveable {mutableStateOf<String?>(null)};var offset by rememberSaveable {mutableIntStateOf(0)}
    val loaded=rememberContentIndex(pack,subject,unit);val index=loaded.index
    val allowed=when(mode){KnowledgeView.SEARCH->null;KnowledgeView.FAVOURITES->knowledge.favourites;KnowledgeView.PINS->knowledge.pins.toSet();KnowledgeView.RECENT->knowledge.recent.map {it.ref}.toSet()}
    val kinds=kindName?.let {setOf(ContentKind.valueOf(it))}.orEmpty()
    val tags=tag?.let(::setOf).orEmpty()
    LaunchedEffect(query,mode,subject,unit,kindName,tag,archived){offset=0}
    var result by remember {mutableStateOf<ContentSearch?>(null)};var searchError by remember {mutableStateOf<String?>(null)}
    LaunchedEffect(index,query,mode,allowed,kinds,tags,archived,offset,subject,unit) {
        result=null;searchError=null
        if(index!=null)try {
            delay(120)
            result=withContext(Dispatchers.Default){val job=currentCoroutineContext();index.search(query,subject,unit,kinds,tags,archived,allowed,offset,if(mode in listOf(KnowledgeView.PINS,KnowledgeView.RECENT))100 else 50){job.ensureActive()}}
        }catch(cancelled:CancellationException){throw cancelled}catch(error:Exception){searchError=error.message ?: "Check the search terms"}
    }
    val ordered=when(mode){KnowledgeView.PINS->knowledge.pins;KnowledgeView.RECENT->knowledge.recent.map {it.ref};else->emptyList()}
    val rows=result?.hits.orEmpty().let {hits->if(ordered.isEmpty())hits else hits.sortedBy {ordered.indexOf(it.entry.ref)}}
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item {Text("Find study content",style=MaterialTheme.typography.titleLarge)}
        item {FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)){KnowledgeView.entries.forEach {view->FilterChip(mode==view,{modeName=view.name},label={Text(view.label)})}}}
        item {BoundedTextField(query,{query=it},label={Text("Search titles and content")},singleLine=true,modifier=Modifier.fillMaxWidth(),maxCharacters=300)}
        item {FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)){TextButton({filters=!filters}){Text(if(filters)"Hide search filters" else "Search filters")};TextButton({help=true}){Text("Search help")}}}
        if(filters)item {Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                OutlinedButton({picker="subject"}){Text("Subject: "+(pack.subjects.find {it.id==subject}?.name ?: "All"))}
                OutlinedButton({picker="unit"}){Text("Chapter: "+(pack.chapters.find {it.id==unit}?.name ?: "All"))}
                OutlinedButton({picker="kind"}){Text("Type: "+(kindName?.let {ContentKind.valueOf(it).label} ?: "All"))}
                OutlinedButton({picker="tag"},enabled=index!=null){Text("Tag: "+(tag ?: "All"))}
            }
            SwitchRow("Include archived content",archived){archived=it}
            TextButton({subject=null;unit=null;kindName=null;tag=null;archived=false;query=""}){Text("Clear search filters")}
        }}
        if(loaded.loading || (index!=null && result==null && searchError==null))item {LinearProgressIndicator(Modifier.fillMaxWidth())}
        loaded.error?.let {item {Text(it,color=MaterialTheme.colorScheme.error);Text("Open Search filters to choose a smaller subject or chapter.")}}
        searchError?.let {item {Text(it,color=MaterialTheme.colorScheme.error)}}
        if(mode!=KnowledgeView.SEARCH && missing.isNotEmpty())item {
            TextButton({cleanup=missing}){Text("Remove unavailable shortcuts (${missing.size})")}
        }
        if(result!=null)item {Text("${result!!.total} matching items",style=MaterialTheme.typography.labelLarge)}
        if(result?.total==0)item {EmptyState("No matching content",if(mode==KnowledgeView.SEARCH)"Try fewer words or change the scope." else "Use Organize on a content screen to add favourites or pins. Opened content appears under Recent; unavailable items remain hidden.")}
        items(rows,key={it.entry.ref.key}) {hit->OutlinedCard(Modifier.fillMaxWidth()) {Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Text(hit.entry.title,style=MaterialTheme.typography.titleMedium)
            Text(hit.entry.flavor+(if(hit.entry.archived)" · Archived" else ""),style=MaterialTheme.typography.labelMedium)
            if(hit.snippet.isNotBlank())Text(hit.snippet,maxLines=3,overflow=TextOverflow.Ellipsis)
            if(hit.entry.tags.isNotEmpty())Text(hit.entry.tags.joinToString(" · "),maxLines=2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                if(mode!=KnowledgeView.SEARCH && hit.entry.ref.kind !in setOf(ContentKind.CARD,ContentKind.QUESTION,ContentKind.QA_PROMPT))contentDestination(hit.entry)?.let {destination->
                    TextButton({navigate(destination)}){Text("Open ${hit.entry.title}")}
                }
                TextButton({navigate(contentRoute(hit.entry.ref))}){Text("View ${hit.entry.title}")}
            }
        }}}
        if(result!=null && mode in listOf(KnowledgeView.SEARCH,KnowledgeView.FAVOURITES))item {FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            OutlinedButton({offset=(offset-50).coerceAtLeast(0)},enabled=offset>0){Text("Previous results")}
            OutlinedButton({offset+=50},enabled=offset+rows.size<result!!.total){Text("Next results")}
        }}
    }
    cleanup?.let {expected->ConfirmDialog("Remove unavailable shortcuts?","Remove these saved favourites, pins and recent pointers only. Tags, relationships and backups stay available. Content restored before confirmation keeps its shortcuts.",{cleanup=null}){
        vm.removeUnavailableShortcuts(expected);cleanup=null
    }}
    if(help)AlertDialog(onDismissRequest={help=false},title={Text("Search help")},text={Text("Search study titles, answers, hints, notes, PDF annotations, listening notes and syllabus items offline. All terms must match; use quotes for an exact phrase. PDF page text, image text and audio speech are not transcribed into this index. Use subject/chapter/type/tag filters to narrow results.")},confirmButton={TextButton({help=false}){Text("Close search help")}})
    picker?.let {which->
        val choices=when(which){"subject"->pack.subjects.map {it.id to it.name};"unit"->pack.chapters.filter {subject==null || it.subjectId==subject}.map {it.id to (it.name+" · "+(pack.subjects.find {s->s.id==it.subjectId}?.name.orEmpty()))};"kind"->ContentKind.entries.map {it.name to it.label};else->index?.tags.orEmpty().map {it to it}}
        ContentChoiceDialog("Choose ${when(which){"kind"->"type";"unit"->"chapter";else->which}}",choices,{picker=null}) {value->when(which){"subject"->{subject=value;unit=null};"unit"->unit=value;"kind"->kindName=value;else->tag=value};picker=null}
    }
}
@Composable internal fun ContentChoiceDialog(title:String,items:List<Pair<String,String>>,dismiss:()->Unit,choose:(String?)->Unit) {
    var query by rememberSaveable {mutableStateOf("")}
    val visible=remember(items,query){items.filter {it.second.contains(query,true)}.take(100)}
    AlertDialog(onDismissRequest=dismiss,title={Text(title)},text={Column {
        BoundedTextField(query,{query=it},label={Text("Filter choices")},singleLine=true,maxCharacters=200)
        LazyColumn(Modifier.heightIn(max=360.dp)){item{TextButton({choose(null)}){Text("All")}};items(visible,key={it.first}){choice->TextButton({choose(choice.first)},Modifier.fillMaxWidth()){Text(choice.second)}};if(visible.size==100)item{Text("Refine the title filter to see other choices.")}}
    }},confirmButton={TextButton(dismiss){Text("Close choices")}})
}
