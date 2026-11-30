package com.studyapp.android.features.knowledge.ui

import android.net.Uri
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
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studyapp.android.core.ui.*
import com.studyapp.android.data.asPack
import com.studyapp.android.features.app.*
import com.studyapp.android.features.knowledge.*
import com.studyapp.engine.*
import kotlinx.serialization.encodeToString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable fun ContentDetailScreen(ref:ContentRef,state:AppState,vm:AppViewModel,open:(String)->Unit) {
    val pack=remember(state.library){state.library.asPack()};val knowledge=pack.workspace.knowledge
    var tagging by rememberSaveable(ref){mutableStateOf(false)};var linking by rememberSaveable(ref){mutableStateOf(false)}
    var removing by rememberSaveable(ref){mutableStateOf<String?>(null)};var graph by rememberSaveable(ref){mutableStateOf(false)}
    var reveal by rememberSaveable(ref){mutableStateOf(false)}
    var duplicating by rememberSaveable(ref){mutableStateOf(false)}
    var deleting by rememberSaveable(ref){mutableStateOf(false)}
    if(deleting)com.studyapp.android.features.recovery.ui.TrashContentDialog(ref,vm,{deleting=false}){deleting=false;open("trash")}
    val loaded=rememberContentIndex(pack);val index=loaded.index;val item=index?.byRef?.get(ref)
    val busy by vm.busy.collectAsStateWithLifecycle()
    if(item==null){Column(Modifier.padding(20.dp)){if(loaded.loading)LinearProgressIndicator(Modifier.fillMaxWidth()) else EmptyState("Content unavailable",loaded.error ?: "It may have been removed. Restore its backup or return to the library.")};return}
    val own=ContentCatalog.ownTags(pack,ref);val manual=knowledge.relations.filter {it.from==ref || it.to==ref}
    val related by produceState<List<IndexedContent>>(emptyList(),index,ref){value=withContext(Dispatchers.Default){index.related(ref,50)}}
    val concept by produceState(ContentGraph(emptyList(),emptyList(),0),index,ref,graph){value=if(graph)withContext(Dispatchers.Default){index.graph(ref)} else ContentGraph(emptyList(),emptyList(),0)}
    val preview=remember(pack,ref){contentPreview(pack,ref)}
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item {PageTitle(item.title,item.flavor+(if(item.archived)" · Archived" else ""))}
        if(loaded.loading)item {LinearProgressIndicator(Modifier.fillMaxWidth())}
        item {FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            OutlinedButton({vm.favourite(ref,ref in knowledge.favourites)},enabled=!busy){Text(if(ref in knowledge.favourites)"Remove favourite" else "Add favourite")}
            OutlinedButton({vm.pin(ref,ref in knowledge.pins)},enabled=!busy){Text(if(ref in knowledge.pins)"Unpin item" else "Pin item")}
            TextButton({tagging=true}){Text("Edit tags")}
        }}
        item {FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            contentDestination(item)?.let {destination->Button({open(destination)}){Text(when(ref.kind){ContentKind.UNIT->"Open chapter";ContentKind.QUESTION->"Open quiz";ContentKind.CARD->"Open deck";ContentKind.QA_PROMPT->"Open Q&A bank";ContentKind.AUDIO,ContentKind.PLAYLIST->"Open audio library";ContentKind.EXAM->"Open examinations";else->"Open content"})}}
            editDestination(item)?.let {destination->OutlinedButton({open(destination)}){Text("Edit source item")}}
        }}
        if(ref.kind in setOf(ContentKind.QUIZ,ContentKind.DECK,ContentKind.NOTE,ContentKind.QA_BANK))item {TextButton({duplicating=true},enabled=!busy){Text("Duplicate collection")}}
        item {TextButton({deleting=true},enabled=!busy){Text("Move to Trash")}}
        if(item.tags.isNotEmpty())item {Text("Tags: "+item.tags.take(20).joinToString(" · "));if(item.tags.size>20)Text("${item.tags.size} tags in total. Use Edit tags to manage direct tags, or search to filter.",style=MaterialTheme.typography.bodySmall);if(item.tags.any {tag->own.none {KnowledgeTags.normalize(it)==KnowledgeTags.normalize(tag)}})Text("Includes inherited subject/chapter/collection tags. Edit tags changes this item's direct tags.",style=MaterialTheme.typography.bodySmall)}
        if(preview.isNotEmpty()) {
            item {Text("Study content",style=MaterialTheme.typography.titleLarge)}
            preview.forEachIndexed {i,pair->
                if(i==0 || reveal)item {Column(verticalArrangement=Arrangement.spacedBy(6.dp)){Text(pair.first,style=MaterialTheme.typography.labelLarge);RichContent(pair.second)}}
            }
            if(preview.size>1)item {OutlinedButton({reveal=!reveal}){Text(if(reveal)"Hide answer preview" else "Reveal answer preview")}}
        }
        item {Text("Connected content",style=MaterialTheme.typography.titleLarge)}
        item {FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Button({linking=true},enabled=!busy){Text("Add relationship")}
            TextButton({graph=!graph}){Text(if(graph)"Hide concept map" else "Show concept map")}
        }}
        if(graph)item {ConceptMap(concept,{target->if(target!=ref)open(contentRoute(target))})}
        if(manual.isNotEmpty())item {Text("Your relationships",style=MaterialTheme.typography.titleMedium)}
        items(manual,key={it.id}) {relation->OutlinedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp)){
            fun title(target:ContentRef)=index.byRef[target]?.title ?: "Unavailable ${target.kind.label.lowercase()}"
            Text("${title(relation.from)} → ${relation.kind.label} → ${title(relation.to)}")
            if(relation.label.isNotBlank())Text(relation.label)
            TextButton({removing=Portability.json.encodeToString(relation)},enabled=!busy){Text("Remove relationship")}
        }}}
        if(related.isEmpty())item {Text("Add tags or a relationship to connect ideas. Note/source links and folder membership appear automatically.")}
        items(related,key={it.ref.key}) {peer->OutlinedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
            Text(peer.title,style=MaterialTheme.typography.titleMedium);Text(peer.flavor,style=MaterialTheme.typography.bodySmall)
            val reasons=index.edges.filter {it.from==ref && it.to==peer.ref || it.to==ref && it.from==peer.ref}.map {it.label}.distinct()
            if(reasons.isNotEmpty())Text(reasons.joinToString(" · "),style=MaterialTheme.typography.bodySmall)
            TextButton({open(contentRoute(peer.ref))}){Text("View ${peer.title}")}
        }}}
        if(related.size==50)item {Text("Showing 50 connected items. Use search to find other matching tags.")}
    }
    if(duplicating)DuplicateContentDialog(ref,vm,{duplicating=false}){created->duplicating=false;open(contentRoute(created))}
    if(tagging){if(ref.kind==ContentKind.CARD)CardTagsDialog(ref,own,vm){tagging=false} else ContentTagsDialog(ref,own,vm){tagging=false}}
    if(linking)ContentRelationDialog(ref,index,vm){linking=false}
    removing?.let {encoded->val expected=Portability.json.decodeFromString<ContentRelation>(encoded);ConfirmDialog("Remove relationship?","The study content and automatic note backlinks stay available.",{removing=null}){vm.contentRelation(expected,null){removing=null}}}
}
private fun editDestination(item:IndexedContent):String? {
    val id=Uri.encode(item.ref.id);val parent=item.parent?.id?.let(Uri::encode)
    return when(item.ref.kind){ContentKind.NOTE->item.subjectId?.let {"note-edit/${Uri.encode(it)}/$id?create=false"};ContentKind.CARD->parent?.let {"card-edit/$it/$id?create=false"};ContentKind.QUESTION->parent?.let {"question/$it/$id"};ContentKind.QA_PROMPT->parent?.let {"recall-edit/$it/$id?create=false"};else->null}
}
private fun contentPreview(pack:StudyPack,ref:ContentRef):List<Pair<String,String>> = when(ref.kind) {
    ContentKind.NOTE->pack.notes.find {it.id==ref.id}?.let {listOf("Contents" to it.markdown)}.orEmpty()
    ContentKind.CARD->pack.decks.asSequence().flatMap {it.cards.asSequence()}.find {it.id==ref.id}?.let {listOf("Front" to it.front,"Back" to it.back)+if(it.hint.isBlank())emptyList() else listOf("Hint" to it.hint)}.orEmpty()
    ContentKind.QUESTION->pack.quizzes.asSequence().flatMap {it.questions.asSequence()}.find {it.id==ref.id}?.let {q->listOf("Question" to (q.context?.let {"${it.title}\n\n${it.text}\n\n"}.orEmpty()+q.prompt+if(q.options.isEmpty())"" else "\n\n"+q.options.joinToString("\n\n"){it.text}),"Answer" to (QuestionText.correct(q)+"\n\n"+q.explanation))}.orEmpty()
    ContentKind.QA_PROMPT->pack.qaBanks.asSequence().flatMap {it.questions.asSequence()}.find {it.id==ref.id}?.let {listOf("Question" to it.prompt,"Model answer" to it.answer)}.orEmpty()
    ContentKind.QUIZ->pack.quizzes.find {it.id==ref.id}?.description?.takeIf {it.isNotBlank()}?.let {listOf("Description" to it)}.orEmpty()
    ContentKind.AUDIO->pack.workspace.audioNotes.find {it.id==ref.id}?.let {listOf("Listening notes" to it.note)}.orEmpty()
    ContentKind.EXAM->pack.workspace.examinations.find {it.id==ref.id}?.let {listOf("Syllabus" to ("Exam date: ${it.date}\n\n"+it.topics.joinToString("\n\n"){topic->"${topic.title} · ${topic.completedPercent}% complete"}))}.orEmpty()
    else->emptyList()
}
@Composable private fun ContentTagsDialog(ref:ContentRef,initial:List<String>,vm:AppViewModel,dismiss:()->Unit) {
    val focus=LocalFocusManager.current;val keyboard=LocalSoftwareKeyboardController.current
    fun finish(){focus.clearFocus();keyboard?.hide();dismiss()}
    val expected=rememberSaveable(ref){Portability.json.encodeToString(initial)}
    var tags by rememberSaveable(ref){mutableStateOf(initial.joinToString("\n"))};var error by remember {mutableStateOf<String?>(null)}
    val busy by vm.busy.collectAsStateWithLifecycle()
    AlertDialog(onDismissRequest={if(!busy)finish()},title={Text("Direct content tags")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text("One tag per line, up to 30. Tags on the subject, chapter or collection also apply to its content.")
        BoundedTextField(tags,{tags=it},label={Text("Content tags")},minLines=3,maxLines=8,modifier=Modifier.fillMaxWidth(),maxCharacters=2000)
        error?.let {Text(it,color=MaterialTheme.colorScheme.error)}
    }},confirmButton={TextButton({val next=KnowledgeTags.clean(tags.lines());runCatching {KnowledgeTags.validate(next)}.onSuccess{vm.contentTags(ref,Portability.json.decodeFromString(expected),next,::finish)}.onFailure{error=it.message}},enabled=!busy){Text("Save content tags")}},dismissButton={TextButton(::finish,enabled=!busy){Text("Cancel")}})
}
@Composable private fun ContentRelationDialog(ref:ContentRef,index:ContentIndex,vm:AppViewModel,dismiss:()->Unit) {
    val focus=LocalFocusManager.current;val keyboard=LocalSoftwareKeyboardController.current
    fun finish(){focus.clearFocus();keyboard?.hide();dismiss()}
    var query by rememberSaveable {mutableStateOf("")};var selectedKind by rememberSaveable {mutableStateOf(RelationKind.RELATED.name)}
    var target by rememberSaveable {mutableStateOf<String?>(null)};var label by rememberSaveable {mutableStateOf("")}
    val candidates by produceState<List<IndexedContent>>(emptyList(),index,query,ref){value=withContext(Dispatchers.Default){index.entries.filter {it.ref!=ref && it.title.contains(query,true)}.sortedBy {it.title}.take(50)}}
    val selected=target?.let {key->index.entries.find {it.ref.key==key}}
    val actionId=rememberSaveable {newId()};val busy by vm.busy.collectAsStateWithLifecycle()
    AlertDialog(onDismissRequest={if(!busy)finish()},title={Text("Connect study content")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
        BoundedTextField(query,{query=it},label={Text("Search target titles")},singleLine=true,maxCharacters=200)
        Text(selected?.let {"Selected: ${it.title}"} ?: "Choose one target.")
        LazyColumn(Modifier.heightIn(max=220.dp)){items(candidates,key={it.ref.key}){entry->TextButton({target=entry.ref.key},Modifier.fillMaxWidth()){Text("${entry.title} · ${entry.flavor}")}}}
        FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)){RelationKind.entries.forEach {kind->FilterChip(selectedKind==kind.name,{selectedKind=kind.name},label={Text(kind.label)})}}
        BoundedTextField(label,{label=it},label={Text("Relationship note (optional)")},singleLine=true,maxCharacters=100)
    }},confirmButton={TextButton({selected?.let {vm.contentRelation(null,ContentRelation(actionId,ref,it.ref,RelationKind.valueOf(selectedKind),label)){finish()}}},enabled=!busy && selected!=null){Text("Save relationship")}},dismissButton={TextButton(::finish,enabled=!busy){Text("Cancel")}})
}

@Composable private fun CardTagsDialog(ref:ContentRef,current:List<String>,vm:AppViewModel,dismiss:()->Unit){
    var query by rememberSaveable(ref){mutableStateOf("")};var added by rememberSaveable(ref){mutableStateOf("")}
    var error by remember {mutableStateOf<String?>(null)}
    val busy by vm.busy.collectAsStateWithLifecycle()
    LaunchedEffect(current){if(added.isNotBlank() && current.any {KnowledgeTags.normalize(it)==KnowledgeTags.normalize(added)})added=""}
    val visible=remember(current,query){current.filter {it.contains(query,true)}}
    fun save(next:List<String>){runCatching {CardTags.validate(next)}.onSuccess {vm.contentTags(ref,current,next){}}.onFailure {error=it.message}}
    AlertDialog(onDismissRequest={if(!busy)dismiss()},title={Text("Card tags")},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text("${current.size} direct tags. Changes save immediately. Imported variants of the same Anki note share these tags; original import data stays unchanged.")
        BoundedTextField(query,{query=it},label={Text("Find card tags")},singleLine=true,maxCharacters=300)
        LazyColumn(Modifier.heightIn(max=240.dp)){items(visible,key={KnowledgeTags.normalize(it)}){tag->Row(Modifier.fillMaxWidth(),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){Text(tag,Modifier.weight(1f));TextButton({save(current-tag)},enabled=!busy){Text("Remove tag")}}}}
        BoundedTextField(added,{added=it},label={Text("New card tag")},singleLine=true,maxCharacters=300)
        TextButton({save(KnowledgeTags.clean(current+added))},enabled=!busy && added.isNotBlank()){Text("Add card tag")}
        error?.let {Text(it,color=MaterialTheme.colorScheme.error)}
    }},confirmButton={TextButton(dismiss,enabled=!busy){Text("Done")}})
}
