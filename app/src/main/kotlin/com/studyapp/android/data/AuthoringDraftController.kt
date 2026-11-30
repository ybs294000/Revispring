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

/** Large forms stay in retained sessions/private journals, never Android saved-state Bundles. */
data class DraftStatus(
    val record:EditorDraft,val persistedRevision:Long,val working:Boolean=false,
    val error:String?=null,val diskError:String?=null,val completed:Boolean=false,
    val savedTarget:String?=null,val savedParent:ContentRef?=null,
)
sealed interface DraftOpen {
    data class Ready(val session:AuthoringDraftSession):DraftOpen
    data class Finished(val target:String?,val parent:ContentRef?=null):DraftOpen
}

@Singleton class AuthoringDraftController @Inject constructor(
    private val db:StudyDatabase,private val repository:StudyRepository,private val content:ContentRepository,
    val store:DraftStore,private val images:ImageStorage,@ApplicationContext private val context:Context,
    private val occlusion:OcclusionRenderer=OcclusionRenderer(images,context),
) {
    val changes=MutableStateFlow(0L)
    private val opening=Mutex()
    private val sessions=linkedMapOf<ContentRef,AuthoringDraftSession>()
    private data class Prepared(val saved:StoredDraft?=null,val receipt:EditorSaveReceipt?=null)

    /** Notes retain their existing entry point; every editor uses the same ordered session machinery. */
    suspend fun open(subject:String,id:String,create:Boolean,sheet:Boolean,chapter:String?,wanted:String?=null,seed:Note?=null):DraftOpen=
        openRecord(EditorKind.NOTE,id,wanted){pack,now->
            val original=pack.notes.find {it.id==id}
            require(create || original!=null){"Note is unavailable. Open a retained draft from Settings."}
            val note=original ?: seed ?: Note(id=id,subjectId=subject,chapterId=chapter,title="",sheet=sheet)
            require(note.id==id && pack.subjects.any {it.id==note.subjectId}){"Choose an available subject"}
            record(EditorKind.NOTE,id,note.subjectId,original?.let(NoteDrafts::version),NoteDrafts.encode(NoteEditorForm(note)),now)
        }
    suspend fun openQa(bankId:String,id:String,create:Boolean,wanted:String?=null):DraftOpen=
        openRecord(EditorKind.QA,id,wanted){pack,now->
            val bank=pack.qaBanks.find {it.id==bankId} ?: error("Q&A bank is unavailable. Open a retained draft from Settings.")
            val original=bank.questions.find {it.id==id}
            require(create || original!=null){"Prompt is unavailable. Open a retained draft from Settings."}
            val form=QaEditorForm(bankId,original ?: RecallQuestion(id,"",""))
            record(EditorKind.QA,id,bankId,original?.let(QaDrafts::version),QaDrafts.encode(form),now)
        }
    suspend fun openQuestion(quizId:String,id:String,create:Boolean,wanted:String?=null):DraftOpen=
        openRecord(EditorKind.QUESTION,id,wanted){pack,now->
            val quiz=pack.quizzes.find {it.id==quizId} ?: error("Quiz is unavailable. Open a retained draft from Settings.")
            val original=quiz.questions.find {it.id==id};require(create || original!=null){"Question is unavailable. Open a retained draft from Settings."}
            val question=original ?: Question(id=id,prompt="",options=listOf(Option(text=""),Option(text="")))
            record(EditorKind.QUESTION,id,quizId,original?.let(QuestionEditorDrafts::version),QuestionEditorDrafts.encode(QuestionEditorDrafts.initial(quiz,question)),now)
        }
    suspend fun openCard(deckId:String,id:String,create:Boolean,wanted:String?=null):DraftOpen=
        openRecord(EditorKind.CARD,id,wanted){pack,now->
            val deck=pack.decks.find {it.id==deckId} ?: error("Deck is unavailable. Open a retained draft from Settings.")
            val original=deck.cards.find {it.id==id};require(create || original!=null){"Card is unavailable. Open a retained draft from Settings."}
            val form=CardEditorDrafts.initial(deck,original,id)
            val group=deck.cards.filter {(it.native?.groupId ?: it.id)==form.source.groupId}
            record(EditorKind.CARD,id,deckId,if(original==null)null else NativeCards.version(group),CardEditorDrafts.encode(form),now)
        }
    private fun record(kind:EditorKind,id:String,parent:String,version:String?,text:String,now:Long)=
        EditorDraft(newId(),kind,ContentRef(kind.target,id),ContentRef(kind.parent,parent),version,DraftForms.label(kind,text),now,TextEdits.fresh(text,now))

    private suspend fun openRecord(kind:EditorKind,id:String,wanted:String?,initial:(StudyPack,Long)->EditorDraft):DraftOpen=
        withContext(Dispatchers.Main.immediate){opening.withLock {
            val target=ContentRef(kind.target,id);target.validate()
            sessions[target]?.takeIf {!it.closed}?.let {existing->
                require(wanted==null || wanted==existing.state.value.record.id){"Another draft for this item is already open"}
                return@withLock DraftOpen.Ready(existing)
            }
            val prepared=withContext(Dispatchers.IO){db.withTransaction {
                val pack=repository.snapshot()
                val saved=if(wanted!=null)store.read(wanted) else store.list().drafts.filter {it.draft.kind==kind && it.draft.target==target}.let {
                    require(it.size<=1){"Choose a saved draft from Settings"};it.singleOrNull()
                }
                if(saved!=null){
                    require(saved.draft.kind==kind && saved.draft.target==target){"Draft belongs to another editor"}
                    val receipt=pack.workspace.editorSaves.lastOrNull {
                        it.draftId==saved.draft.id && it.target==target && it.parent==saved.draft.parent &&
                            it.sourceVersion==saved.draft.sourceVersion && it.revision>=saved.draft.text.revision
                    }
                    if(receipt!=null){
                        runCatching {store.remove(saved.draft.id,saved.token);images.releaseLease(saved.draft.id)}
                        return@withTransaction Prepared(receipt=receipt)
                    }
                    images.pinForDraft(saved.draft.id,DraftForms.media(saved.draft))
                    return@withTransaction Prepared(saved)
                }
                if(wanted!=null)return@withTransaction Prepared(receipt=pack.workspace.editorSaves.lastOrNull {it.draftId==wanted && it.target==target})
                val record=initial(pack,System.currentTimeMillis())
                images.pinForDraft(record.id,DraftForms.media(record))
                val created=try {store.write(record,null)}catch(error:Throwable){images.releaseLease(record.id);throw error}
                Prepared(created)
            }}
            val saved=prepared.saved ?: return@withLock prepared.receipt.let {DraftOpen.Finished(it?.created?.id,it?.destination())}
            val session=AuthoringDraftSession(saved,store,images,content,occlusion,{changes.value++}){sessions.remove(target);changes.value++}
            sessions[target]=session;changes.value++;DraftOpen.Ready(session)
        }}
    /** Capture source definitions and publish their pinned private sheet under one coherent Room lock. */
    suspend fun generateSheet(id:String,subjectId:String,chapterId:String?,title:String,notes:Boolean,cards:Boolean,qa:Boolean,quizzes:Boolean):String {
        openRecord(EditorKind.NOTE,id,null){pack,now->
            require(pack.subjects.any {it.id==subjectId}){"Subject is unavailable. Choose an existing subject."}
            require(chapterId==null || pack.chapters.any {it.id==chapterId && it.subjectId==subjectId}){"Chapter is unavailable. Choose an existing chapter."}
            val sources=mutableListOf<SheetSource>()
            if(notes)pack.notes.filter {it.subjectId==subjectId && !it.sheet && (chapterId==null || it.chapterId==chapterId)}.forEach {sources+=SheetSource(it.id,it.title,it.markdown)}
            if(cards)pack.decks.filter {it.subjectId==subjectId && (chapterId==null || it.chapterId==chapterId)}.forEach {deck->deck.cards.forEach {sources+=SheetSource(it.id,it.front,it.back)}}
            if(qa)pack.qaBanks.filter {it.subjectId==subjectId && (chapterId==null || it.chapterId==chapterId)}.forEach {bank->bank.questions.forEach {sources+=SheetSource(it.id,it.prompt,it.answer)}}
            if(quizzes)pack.quizzes.filter {it.subjectId==subjectId && (chapterId==null || it.chapterId==chapterId)}.forEach {quiz->quiz.questions.forEach {q->sources+=SheetSource(q.id,q.prompt,listOfNotNull(q.context?.let {"${it.title}\n\n${it.text}"},QuestionText.correct(q),q.explanation).filter {it.isNotBlank()}.joinToString("\n\n"))}}
            require(sources.any {it.body.isNotBlank()}){"No text found in the selected content"}
            val sheet=RevisionSheets.build(title,sources)
            val note=Note(id=id,subjectId=subjectId,chapterId=chapterId,title=title,markdown=sheet.markdown,sheet=true,sourceIds=sheet.sourceIds).also {it.validate()}
            record(EditorKind.NOTE,id,subjectId,null,NoteDrafts.encode(NoteEditorForm(note)),now)
        }
        return id
    }
    suspend fun prepareGenerated(note:Note):String {open(note.subjectId,note.id,true,note.sheet,note.chapterId,seed=note);return note.id}
    fun flushAll(){sessions.values.toList().forEach {it.flush()}}
    suspend fun list()=withContext(Dispatchers.IO){store.list()}
    suspend fun discard(saved:StoredDraft)=withContext(Dispatchers.Main.immediate){
        val session=sessions[saved.draft.target]
        if(session?.state?.value?.record?.id==saved.draft.id){
            require(!session.state.value.working && session.matches(saved)){"This draft changed or is busy. Refresh before discarding."}
            session.discard();val result=session.state.first {!it.working};require(result.completed){result.error ?: "Could not discard the draft"};return@withContext
        }
        withContext(Dispatchers.IO){store.remove(saved.draft.id,saved.token);images.releaseLease(saved.draft.id)};changes.value++
    }
    suspend fun discardUnreadable(id:String)=withContext(Dispatchers.Main.immediate){
        require(sessions.values.none {!it.closed && it.state.value.record.id==id}){"Close this draft editor first"}
        withContext(Dispatchers.IO){store.removeUnreadable(id);images.releaseLease(id)};changes.value++
    }
    internal suspend fun resetForTests()=withContext(Dispatchers.Main.immediate){
        require(BuildConfig.DEBUG && context.packageName.endsWith(".debug"))
        opening.withLock {
            sessions.values.toList().forEach {it.stopForTests()};sessions.clear()
            withContext(Dispatchers.IO){val listing=store.list();listing.drafts.forEach {store.remove(it.draft.id,it.token);images.releaseLease(it.draft.id)};listing.problems.forEach {store.removeUnreadable(it.id);images.releaseLease(it.id)}}
        }
    }
}
internal fun draftLabel(value:String,limit:Int=300)=DraftForms.label(value,limit)
private fun EditorSaveReceipt.destination()=copyParent ?: copySubject?.let {ContentRef(ContentKind.SUBJECT,it)} ?: parent

class AuthoringDraftSession internal constructor(initial:StoredDraft,private val store:DraftStore,private val images:ImageStorage,private val content:ContentRepository,private val occlusion:OcclusionRenderer,private val onChanged:()->Unit,private val onClosed:()->Unit){
    private val job=SupervisorJob();private val scope=CoroutineScope(job+Dispatchers.Main.immediate)
    private val io=Mutex();private var persisted=initial;private var writer:Job?=null
    private val mutable=MutableStateFlow(DraftStatus(initial.draft,initial.draft.text.revision))
    val state:StateFlow<DraftStatus> = mutable
    var closed=false;private set
    internal fun matches(saved:StoredDraft)=persisted.token==saved.token && state.value.record==saved.draft
    fun form():NoteEditorForm=NoteDrafts.form(state.value.record.text.current)
    fun note():Note=form().note
    fun editTags(value:String){changeForm("tags"){it.copy(tagsText=value,tagsEdited=true)}}
    fun edit(group:String,change:(Note)->Note){changeForm(group){form->val next=change(form.note);form.copy(note=next,tagsText=if(next.tags!=form.note.tags)next.tags.joinToString(", ") else form.tagsText,tagsEdited=if(next.tags!=form.note.tags)false else form.tagsEdited)}}
    fun cardForm():CardEditorForm=CardEditorDrafts.form(state.value.record.text.current)
    fun editCard(group:String,change:(CardEditorForm)->CardEditorForm){changeText(group){CardEditorDrafts.encode(change(CardEditorDrafts.form(it)))}}
    fun questionForm():QuestionEditorForm=QuestionEditorDrafts.form(state.value.record.text.current)
    fun editQuestion(group:String,change:(QuestionEditorForm)->QuestionEditorForm){changeText(group){QuestionEditorDrafts.encode(change(QuestionEditorDrafts.form(it)))}}
    fun qaForm():QaEditorForm=QaDrafts.form(state.value.record.text.current)
    fun editQa(group:String,change:(QaEditorForm)->QaEditorForm){changeText(group){QaDrafts.encode(change(QaDrafts.form(it)))}}
    private fun changeForm(group:String,change:(NoteEditorForm)->NoteEditorForm){changeText(group){NoteDrafts.encode(change(NoteDrafts.form(it)))}}
    private fun changeText(group:String,change:(String)->String){
        if(closed || state.value.working)return
        try {val current=state.value.record;val text=change(current.text.current);DraftForms.checkIdentity(current.kind,text,current.target,current.parent)
            val next=current.copy(label=DraftForms.label(current.kind,text),text=TextEdits.change(current.text,text,System.currentTimeMillis(),group))
            mutable.value=state.value.copy(record=next,error=null);schedule()
        }catch(error:Exception){mutable.value=state.value.copy(error=error.message ?: "Could not apply this edit")}
    }
    fun undo(){history(false)};fun redo(){history(true)}
    private fun history(redo:Boolean){if(closed || state.value.working)return;try {val record=state.value.record;val text=if(redo)TextEdits.redo(record.text,System.currentTimeMillis()) else TextEdits.undo(record.text,System.currentTimeMillis());DraftForms.checkIdentity(record.kind,text.current,record.target,record.parent);mutable.value=state.value.copy(record=record.copy(text=text,label=DraftForms.label(record.kind,text.current)),error=null);schedule()}catch(error:Exception){mutable.value=state.value.copy(error=error.message ?: "Could not restore this edit")}}
    private fun schedule(){if(writer?.isActive==true)return;writer=scope.launch {while(!closed && state.value.persistedRevision!=state.value.record.text.revision){delay(250);if(!persist())break}}}
    private suspend fun persist():Boolean=io.withLock {
        if(closed)return@withLock true
        val snapshot=state.value.record
        if(snapshot.text.revision==persisted.draft.text.revision)return@withLock true
        try {val check=currentCoroutineContext();val saved=withContext(Dispatchers.IO){images.pinForDraft(snapshot.id,DraftForms.media(snapshot));store.write(snapshot,persisted.token){check.ensureActive()}}
            persisted=saved;mutable.value=state.value.copy(persistedRevision=saved.draft.text.revision,diskError=null);onChanged();true
        }catch(cancelled:CancellationException){throw cancelled}catch(error:Exception){mutable.value=state.value.copy(diskError=error.message ?: "Could not save the private draft. Your text is still here.");false}
    }
    fun flush(){if(!closed)scope.launch {persist()}}
    fun keep(){if(closed || state.value.working)return;mutable.value=state.value.copy(working=true);scope.launch {if(persist())finish(null,false) else mutable.value=state.value.copy(working=false)}}
    fun discard(){if(closed || state.value.working)return;mutable.value=state.value.copy(working=true);scope.launch {io.withLock {try {withContext(Dispatchers.IO){val id=state.value.record.id;val read=runCatching {store.read(id)};if(read.isFailure)store.removeUnreadable(id) else read.getOrNull()?.let {current->require(current.token==persisted.token){"Draft changed. Reopen it before discarding."};store.remove(id,current.token)};images.releaseLease(state.value.record.id)};finish(null,false)}catch(error:Exception){mutable.value=state.value.copy(working=false,error=error.message ?: "Could not discard this draft")}}}}
    fun save(copyTitle:String?=null,copySubject:String?=null){
        val copy=copyTitle?.let {EditorCopy(ContentRef(ContentKind.SUBJECT,requireNotNull(copySubject)),it.trim())}
        submitSave(copy)
    }
    fun saveCopy(destination:ContentRef){submitSave(EditorCopy(destination))}
    private fun submitSave(copy:EditorCopy?){
        if(closed || state.value.working)return
        val snapshot=state.value.record;mutable.value=state.value.copy(working=true,error=null)
        val operation=RecoveryDefinitions.hash(DraftFormat.json.encodeToString(listOf("editor-save-v2",snapshot.kind.name,snapshot.id,snapshot.text.revision.toString(),snapshot.text.digest,copy?.parent?.kind?.name.orEmpty(),copy?.parent?.id.orEmpty(),copy?.title.orEmpty())))
        scope.launch {io.withLock {try {
            val receipt=withContext(Dispatchers.IO){images.pinForDraft(snapshot.id,DraftForms.media(snapshot))
                if(snapshot.kind==EditorKind.CARD){
                    val source=CardEditorDrafts.decode(snapshot);val check=currentCoroutineContext()
                    val materialized=source.occlusion?.let {source.copy(occlusion=occlusion.prepare(it,snapshot.id){check.ensureActive()})} ?: source
                    content.saveDraftCard(snapshot,operation,copy?.parent,materialized=materialized)
                }else content.saveDraft(snapshot,operation,copy)}
            var cleanupError:String?=null
            withContext(Dispatchers.IO){try {val current=store.read(snapshot.id);if(current!=null){require(current.draft.sameIdentity(snapshot) && current.draft.text.revision<=snapshot.text.revision){"A newer private draft has been kept"};store.remove(snapshot.id,current.token)};images.releaseLease(snapshot.id)}catch(_:Exception){cleanupError="Saved to the library. A retained private draft still needs cleanup."}}
            finish(receipt.created.id,true,cleanupError,receipt.destination())
        }catch(cancelled:CancellationException){throw cancelled}catch(error:Exception){mutable.value=state.value.copy(working=false,error=error.message ?: "Could not save. Your draft is kept.")}}}
    }
    private fun finish(target:String?,saved:Boolean,error:String?=null,parent:ContentRef?=null){closed=true;mutable.value=state.value.copy(working=false,completed=true,savedTarget=if(saved)target else null,savedParent=if(saved)parent else null,error=error);onClosed();writer?.cancel()}
    internal suspend fun stopForTests(){job.cancelAndJoin();closed=true}
}
