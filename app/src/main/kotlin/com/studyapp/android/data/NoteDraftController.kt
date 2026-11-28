package com.studyapp.android.data

import android.content.Context
import androidx.room.withTransaction
import com.studyapp.android.BuildConfig
import com.studyapp.engine.*
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import javax.inject.Inject
import javax.inject.Singleton

/** Large authored forms live in retained sessions/private journals, never Android saved-state Bundles. */
data class NoteDraftStatus(val record:EditorDraft,val persistedRevision:Long,val working:Boolean=false,val error:String?=null,val diskError:String?=null,val completed:Boolean=false,val savedTarget:String?=null)
sealed interface NoteDraftOpen {data class Ready(val session:NoteDraftSession):NoteDraftOpen;data class Finished(val target:String?):NoteDraftOpen}

@Singleton class NoteDraftController @Inject constructor(
    private val db:StudyDatabase,private val repository:StudyRepository,private val content:ContentRepository,
    val store:DraftStore,private val images:ImageStorage,@ApplicationContext private val context:Context,
) {
    val changes=MutableStateFlow(0L)
    private val opening=Mutex()
    private val sessions=linkedMapOf<String,NoteDraftSession>()
    suspend fun open(subject:String,id:String,create:Boolean,sheet:Boolean,chapter:String?,wanted:String?=null,seed:Note?=null):NoteDraftOpen=withContext(Dispatchers.Main.immediate){opening.withLock {
        sessions[id]?.takeIf {!it.closed}?.let {existing->require(wanted==null || wanted==existing.state.value.record.id){"Another draft for this note is already open"};return@withLock NoteDraftOpen.Ready(existing)}
        val prepared=withContext(Dispatchers.IO){db.withTransaction {
            val pack=repository.snapshot()
            val saved=if(wanted!=null)store.read(wanted) else store.list().let {listing->
                val matching=listing.drafts.filter {it.draft.kind==EditorKind.NOTE && it.draft.target.id==id};require(matching.size<=1){"Choose a saved draft from Settings"};matching.singleOrNull()
            }
            if(saved!=null){
                require(saved.draft.kind==EditorKind.NOTE && saved.draft.target.id==id){"Draft belongs to another editor"}
                val receipt=pack.workspace.editorSaves.lastOrNull {it.draftId==saved.draft.id && it.target==saved.draft.target && it.parent==saved.draft.parent && it.sourceVersion==saved.draft.sourceVersion && it.revision>=saved.draft.text.revision}
                if(receipt!=null){runCatching {store.remove(saved.draft.id,saved.token);images.releaseLease(saved.draft.id)};return@withTransaction receipt.created.id to null}
                noteDraftMedia(saved.draft).let {images.pinForDraft(saved.draft.id,it)}
                return@withTransaction null to saved
            }
            if(wanted!=null){val receipt=pack.workspace.editorSaves.lastOrNull {it.draftId==wanted && it.target==ContentRef(ContentKind.NOTE,id)};return@withTransaction receipt?.created?.id to null}
            val original=pack.notes.find {it.id==id};require(create || original!=null){"Note is unavailable. Open a retained draft from Settings."}
            val note=original ?: seed ?: Note(id=id,subjectId=subject,chapterId=chapter,title="",sheet=sheet)
            require(note.id==id && pack.subjects.any {it.id==note.subjectId}){"Choose an available subject"}
            val record=EditorDraft(newId(),EditorKind.NOTE,ContentRef(ContentKind.NOTE,id),ContentRef(ContentKind.SUBJECT,note.subjectId),original?.let(NoteDrafts::version),draftLabel(note.title),System.currentTimeMillis(),TextEdits.fresh(NoteDrafts.encode(NoteEditorForm(note)),System.currentTimeMillis()))
            images.pinForDraft(record.id,noteDraftMedia(record))
            val created=try {store.write(record,null)}catch(error:Throwable){images.releaseLease(record.id);throw error}
            null to created
        }}
        val saved=prepared.second ?: return@withLock NoteDraftOpen.Finished(prepared.first)
        val session=NoteDraftSession(saved,store,images,content,{changes.value++}){sessions.remove(id);changes.value++};sessions[id]=session;changes.value++;NoteDraftOpen.Ready(session)
    }}
    suspend fun prepareGenerated(note:Note):String {open(note.subjectId,note.id,true,note.sheet,note.chapterId,seed=note);return note.id}
    fun flushAll(){sessions.values.toList().forEach {it.flush()}}
    suspend fun list()=withContext(Dispatchers.IO){store.list()}
    suspend fun discard(saved:StoredDraft)=withContext(Dispatchers.Main.immediate){
        val session=sessions[saved.draft.target.id]
        if(session?.state?.value?.record?.id==saved.draft.id){require(!session.state.value.working && session.matches(saved)){"This draft changed or is busy. Refresh before discarding."};session.discard();val result=session.state.first {!it.working};require(result.completed){result.error ?: "Could not discard the draft"};return@withContext}
        withContext(Dispatchers.IO){store.remove(saved.draft.id,saved.token);images.releaseLease(saved.draft.id)};changes.value++
    }
    suspend fun discardUnreadable(id:String)=withContext(Dispatchers.Main.immediate){require(sessions.values.none {!it.closed && it.state.value.record.id==id}){"Close this draft editor first"};withContext(Dispatchers.IO){store.removeUnreadable(id);images.releaseLease(id)};changes.value++}
    internal suspend fun resetForTests()=withContext(Dispatchers.Main.immediate){
        require(BuildConfig.DEBUG && context.packageName.endsWith(".debug"))
        opening.withLock {sessions.values.toList().forEach {it.stopForTests()};sessions.clear();withContext(Dispatchers.IO){val listing=store.list();listing.drafts.forEach {store.remove(it.draft.id,it.token);images.releaseLease(it.draft.id)};listing.problems.forEach {store.removeUnreadable(it.id);images.releaseLease(it.id)}}}
    }
}

internal fun draftLabel(value:String,limit:Int=300):String {var end=minOf(value.length,limit);if(end>0 && end<value.length && Character.isHighSurrogate(value[end-1]) && Character.isLowSurrogate(value[end]))end--;return value.substring(0,end)}
/** Validate form identities throughout retained history, pinning whole references rather than patch fragments. */
internal fun noteDraftMedia(record:EditorDraft):Set<String> {
    record.validate();require(record.kind==EditorKind.NOTE)
    val refs=linkedSetOf<String>()
    fun inspect(text:String){val note=NoteDrafts.form(text).note;require(note.id==record.target.id && note.subjectId==record.parent.id){"Draft history belongs to another note"};refs+=RichText.mediaIds(note.markdown);require(refs.size<=10000){"Draft references too many images"}}
    inspect(record.text.current);var text=record.text.current;record.text.undo.asReversed().forEach {text=it.backward(text);inspect(text)}
    text=record.text.current;record.text.redo.asReversed().forEach {text=it.forward(text);inspect(text)};return refs
}

class NoteDraftSession internal constructor(initial:StoredDraft,private val store:DraftStore,private val images:ImageStorage,private val content:ContentRepository,private val onChanged:()->Unit,private val onClosed:()->Unit){
    private val job=SupervisorJob();private val scope=CoroutineScope(job+Dispatchers.Main.immediate)
    private val io=Mutex();private var persisted=initial;private var writer:Job?=null
    private val mutable=MutableStateFlow(NoteDraftStatus(initial.draft,initial.draft.text.revision))
    val state:StateFlow<NoteDraftStatus> = mutable
    var closed=false;private set
    internal fun matches(saved:StoredDraft)=persisted.token==saved.token && state.value.record==saved.draft
    fun form():NoteEditorForm=NoteDrafts.form(state.value.record.text.current)
    fun note():Note=form().note
    fun editTags(value:String){changeForm("tags"){it.copy(tagsText=value,tagsEdited=true)}}
    fun edit(group:String,change:(Note)->Note){changeForm(group){form->val next=change(form.note);form.copy(note=next,tagsText=if(next.tags!=form.note.tags)next.tags.joinToString(", ") else form.tagsText,tagsEdited=if(next.tags!=form.note.tags)false else form.tagsEdited)}}
    private fun changeForm(group:String,change:(NoteEditorForm)->NoteEditorForm){
        if(closed || state.value.working)return
        try {val current=state.value.record;val form=change(form());val note=form.note;require(note.id==current.target.id && note.subjectId==current.parent.id)
            val next=current.copy(label=draftLabel(note.title),text=TextEdits.change(current.text,NoteDrafts.encode(form),System.currentTimeMillis(),group))
            mutable.value=state.value.copy(record=next,error=null);schedule()
        }catch(error:Exception){mutable.value=state.value.copy(error=error.message ?: "Could not apply this edit")}
    }
    fun undo(){history(false)};fun redo(){history(true)}
    private fun history(redo:Boolean){if(closed || state.value.working)return;try {val record=state.value.record;val text=if(redo)TextEdits.redo(record.text,System.currentTimeMillis()) else TextEdits.undo(record.text,System.currentTimeMillis());val note=NoteDrafts.form(text.current).note;require(note.id==record.target.id && note.subjectId==record.parent.id);mutable.value=state.value.copy(record=record.copy(text=text,label=draftLabel(note.title)),error=null);schedule()}catch(error:Exception){mutable.value=state.value.copy(error=error.message ?: "Could not restore this edit")}}
    private fun schedule(){if(writer?.isActive==true)return;writer=scope.launch {while(!closed && state.value.persistedRevision!=state.value.record.text.revision){delay(250);if(!persist())break}}}
    private suspend fun persist():Boolean=io.withLock {
        if(closed)return@withLock true
        val snapshot=state.value.record
        if(snapshot.text.revision==persisted.draft.text.revision)return@withLock true
        try {val check=currentCoroutineContext();val saved=withContext(Dispatchers.IO){images.pinForDraft(snapshot.id,noteDraftMedia(snapshot));store.write(snapshot,persisted.token){check.ensureActive()}}
            persisted=saved;mutable.value=state.value.copy(persistedRevision=saved.draft.text.revision,diskError=null);onChanged();true
        }catch(cancelled:CancellationException){throw cancelled}catch(error:Exception){mutable.value=state.value.copy(diskError=error.message ?: "Could not save the private draft. Your text is still here.");false}
    }
    fun flush(){if(!closed)scope.launch {persist()}}
    fun keep(){if(closed || state.value.working)return;mutable.value=state.value.copy(working=true);scope.launch {if(persist())finish(null,false) else mutable.value=state.value.copy(working=false)}}
    fun discard(){if(closed || state.value.working)return;mutable.value=state.value.copy(working=true);scope.launch {io.withLock {try {withContext(Dispatchers.IO){val id=state.value.record.id;val read=runCatching {store.read(id)};if(read.isFailure)store.removeUnreadable(id) else read.getOrNull()?.let {current->require(current.token==persisted.token){"Draft changed. Reopen it before discarding."};store.remove(id,current.token)};images.releaseLease(state.value.record.id)};finish(null,false)}catch(error:Exception){mutable.value=state.value.copy(working=false,error=error.message ?: "Could not discard this draft")}}}}
    fun save(copyTitle:String?=null,copySubject:String?=null){
        if(closed || state.value.working)return
        val snapshot=state.value.record;mutable.value=state.value.copy(working=true,error=null)
        val operation=RecoveryDefinitions.hash(DraftFormat.json.encodeToString(listOf("editor-save-v1",snapshot.id,snapshot.text.revision.toString(),snapshot.text.digest,copyTitle.orEmpty().trim(),copySubject.orEmpty())))
        scope.launch {io.withLock {try {
            val receipt=withContext(Dispatchers.IO){images.pinForDraft(snapshot.id,noteDraftMedia(snapshot));if(copyTitle==null)content.saveDraftNote(snapshot,operation) else content.saveDraftNoteCopy(snapshot,copyTitle,requireNotNull(copySubject),operation)}
            var cleanupError:String?=null
            withContext(Dispatchers.IO){try {val current=store.read(snapshot.id);if(current!=null){require(current.draft.sameIdentity(snapshot) && current.draft.text.revision<=snapshot.text.revision){"A newer private draft has been kept"};store.remove(snapshot.id,current.token)};images.releaseLease(snapshot.id)}catch(_:Exception){cleanupError="Saved to the library. A retained private draft still needs cleanup."}}
            finish(receipt.created.id,true,cleanupError)
        }catch(cancelled:CancellationException){throw cancelled}catch(error:Exception){mutable.value=state.value.copy(working=false,error=error.message ?: "Could not save. Your draft is kept.")}}}
    }
    private fun finish(target:String?,saved:Boolean,error:String?=null){closed=true;mutable.value=state.value.copy(working=false,completed=true,savedTarget=if(saved)target else null,error=error);onClosed();writer?.cancel()}
    internal suspend fun stopForTests(){job.cancelAndJoin();closed=true}
}
