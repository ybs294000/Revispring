package com.studyapp.android.features.ai

import android.content.Context
import androidx.room.withTransaction
import com.studyapp.android.BuildConfig
import com.studyapp.android.data.*
import com.studyapp.engine.*
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

@Module @InstallIn(SingletonComponent::class) object AiModule {
    @Provides @Singleton fun transport(value:GroqTransport):AiTransport=value
}
data class AiState(val settings:AiSettings=AiSettings(),val record:AiRecord?=null,val preview:AiOutput?=null,val loaded:Boolean=false,val working:Boolean=false,val error:String?=null,val diskError:String?=null,val vaultError:Boolean=false)

/** Optional online work starts only from an explicit, reviewed request. No worker or startup sends. */
@Singleton class AiRepository @Inject constructor(
    private val db:StudyDatabase,private val repository:StudyRepository,private val content:ContentRepository,
    private val vault:AiKeyVault,private val store:AiJobStore,private val transport:AiTransport,@ApplicationContext private val context:Context,
){
    private val job=SupervisorJob()
    private val scope=CoroutineScope(job+Dispatchers.Main.immediate)
    private val io=Mutex();private val opening=Mutex();private var writer:Job?=null;private var network:Job?=null;private var acknowledged:AiRecord?=null
    private val mutable=MutableStateFlow(AiState());val state:StateFlow<AiState> = mutable
    suspend fun initialize()=withContext(Dispatchers.Main.immediate){opening.withLock {
        if(state.value.loaded)return@withLock
        try {
            val settings=try {withContext(Dispatchers.IO){vault.read().summary()}}catch(_:Exception){mutable.value=state.value.copy(vaultError=true,error="Saved AI settings could not be unlocked. They were kept; use Forget key to reset them explicitly.");AiSettings()}
            val saved=withContext(Dispatchers.IO){store.read()};acknowledged=saved
            var record=saved ?: AiRecord()
            if(record.phase==AiPhase.SAVING){
                val receipt=withContext(Dispatchers.IO){repository.snapshot().workspace.aiSaves.find {it.id==record.pendingSave && it.requestDigest==record.pendingDigest}}
                record=if(receipt!=null)record.copy(phase=AiPhase.SAVED,saved=receipt.created,error=null) else record.copy(phase=AiPhase.RESULT,error="The previous save was interrupted. Review the result and save explicitly.")
            }else if(record.phase==AiPhase.REQUESTING)record=record.copy(phase=AiPhase.INTERRUPTED,error="The previous request was interrupted. Nothing will be sent again automatically.")
            val preview=record.request?.let {request->record.outputText.takeIf {it.isNotBlank()}?.let {runCatching {AiAuthoring.decode(it,request)}.getOrNull()}}
            mutable.value=state.value.copy(settings=settings,record=record,preview=preview,loaded=true)
            if(record!=saved)persist()
        }catch(_:Exception){mutable.value=state.value.copy(loaded=true,error="The private AI workspace could not be read and has been kept. Discard it explicitly to start a new request.")}
    }}
    fun configure(enabled:Boolean,adult:Boolean,terms:Boolean,model:String,newKey:String?=null){
        if(state.value.working && state.value.record?.phase!=AiPhase.REQUESTING)return
        if(!enabled || !adult || !terms)stop()
        scope.launch {io.withLock {try{
            val next=withContext(Dispatchers.IO){val old=vault.read();old.copy(enabled=enabled,adult=adult,terms=terms,model=model,apiKey=newKey?.trim() ?: old.apiKey).also {it.validate();vault.write(it)}}
            mutable.value=state.value.copy(settings=next.summary(),vaultError=false,error=null)
        }catch(_:Exception){mutable.value=state.value.copy(error="Could not save AI settings. Check the model, key and eligibility confirmations. Existing settings were kept.")}}}
    }
    fun forgetKey(){stop();scope.launch {io.withLock {try{withContext(Dispatchers.IO){vault.forget()};mutable.value=state.value.copy(settings=AiSettings(),vaultError=false,error=null)}catch(_:Exception){mutable.value=state.value.copy(error="Could not forget the AI key. Existing files were kept.")}}}}
    fun edit(change:(AiRecord)->AiRecord){
        val old=state.value.record ?: return
        if(state.value.working || old.phase !in listOf(AiPhase.DRAFT,AiPhase.INTERRUPTED))return
        try{val next=change(old).copy(phase=AiPhase.DRAFT,request=null,outputText="",pendingSave=null,pendingDigest=null,error=null);next.validate();require(next.id==old.id);mutable.value=state.value.copy(record=next,error=null,preview=null);schedule()}catch(error:Exception){mutable.value=state.value.copy(error=error.message ?: "Could not apply this edit")}
    }
    fun editOutput(value:String){
        val old=state.value.record ?: return;if(state.value.working || old.phase!=AiPhase.RESULT)return
        try{val next=old.copy(outputText=value,error=null);next.validate();mutable.value=state.value.copy(record=next,preview=null,error=null);schedule()}catch(_:Exception){mutable.value=state.value.copy(error="AI output exceeds its text limit. The previous result was kept.")}
    }
    fun destination(subject:String,chapter:String?){
        val old=state.value.record ?: return;if(state.value.working || old.phase==AiPhase.SAVED)return
        val next=old.copy(subject=subject,chapter=chapter);next.validate();mutable.value=state.value.copy(record=next);schedule()
    }
    fun newWorkspace(){
        if(state.value.working)return
        scope.launch {io.withLock {try{withContext(Dispatchers.IO){store.discard()};mutable.value=state.value.copy(record=AiRecord(),preview=null,error=null,diskError=null)}catch(_:Exception){mutable.value=state.value.copy(error="Could not discard the private AI workspace. Saved library content was not changed.")}}}
    }
    fun prepare(quizDefaults:QuizConfig?=null,profile:AiStudyProfile=AiStudyProfile()){
        val draft=state.value.record ?: return;if(state.value.working || draft.phase !in listOf(AiPhase.DRAFT,AiPhase.INTERRUPTED))return
        mutable.value=state.value.copy(working=true,error=null)
        scope.launch {try{
            val request=withContext(Dispatchers.IO){db.withTransaction {
                val settings=vault.read();require(settings.enabled && settings.adult && settings.terms && settings.apiKey.isNotEmpty()){"Enable AI and save an eligible provider key first"}
                val pack=repository.snapshot();val subject=requireNotNull(draft.subject){"Choose a destination subject"};require(pack.subjects.any {it.id==subject}){"Choose an available subject"}
                val refs=if(draft.task==AiTask.REVISE_NOTE){val target=requireNotNull(draft.targetNote){"Choose the note to revise"};(draft.selected+ContentRef(ContentKind.NOTE,target)).distinct()}else draft.selected
                val sources=refs.map {AiAuthoring.source(pack,it)}
                AiRequest(draft.id,draft.task,draft.instruction,sources,subject,draft.chapter,
                    if(draft.task==AiTask.REVISE_NOTE)draft.targetNote else null,
                    if(draft.task==AiTask.REVISE_NOTE)sources.single {it.ref==ContentRef(ContentKind.NOTE,draft.targetNote!!)}.version else null,
                    if(draft.task in listOf(AiTask.QUIZ,AiTask.CARDS,AiTask.QA))draft.countText.toIntOrNull() ?: error("Choose a whole number from 1 to 10") else 1,settings.model,System.currentTimeMillis(),if(draft.task==AiTask.QUIZ)quizDefaults else null,if(draft.includeProfile)profile.text() else "").also {it.validate();store.retain(draft.copy(phase=AiPhase.REVIEW,request=it))}
            }}
            mutable.value=state.value.copy(record=draft.copy(phase=AiPhase.REVIEW,request=request,error=null));persist();mutable.value=state.value.copy(working=false)
        }catch(cancelled:CancellationException){throw cancelled}catch(error:Exception){mutable.value=state.value.copy(working=false,error=error.message ?: "Could not prepare this request")}}
    }
    fun returnToEditor(){val old=state.value.record ?: return;if(state.value.working)return;mutable.value=state.value.copy(record=old.copy(phase=AiPhase.DRAFT,request=null,outputText="",error=null),preview=null,error=null);schedule()}
    fun send(){
        val record=state.value.record ?: return;val request=record.request ?: return
        if(state.value.working || record.phase!=AiPhase.REVIEW)return
        mutable.value=state.value.copy(working=true,error=null,record=record.copy(phase=AiPhase.REQUESTING,error=null))
        network=scope.launch {try{
            persist()
            val secrets=withContext(Dispatchers.IO){vault.read()};require(secrets.enabled && secrets.adult && secrets.terms && secrets.apiKey.isNotEmpty()){"AI is disabled or its key is unavailable"}
            require(secrets.model==request.model){"The model changed. Review a new request before sending."}
            require(!AiAuthoring.outgoing(request).contains(secrets.apiKey)){"The reviewed text contains the provider key. Remove it before sending."}
            val body=transport.complete(request,secrets.apiKey);ensureActive();require(!body.contains(secrets.apiKey)){"The provider response contained credentials and was rejected"}
            val response=withContext(Dispatchers.Default){AiAuthoring.response(body,request)}
            if(state.value.record?.id==record.id && state.value.record?.phase==AiPhase.REQUESTING){
                mutable.value=state.value.copy(record=record.copy(phase=AiPhase.RESULT,outputText=response.first,error=null),preview=response.second,error=null);persist();mutable.value=state.value.copy(working=false)
            }
        }catch(cancelled:CancellationException){if(state.value.record?.id==record.id && state.value.record?.phase==AiPhase.REQUESTING){mutable.value=state.value.copy(record=record.copy(phase=AiPhase.INTERRUPTED,error="Request stopped. It will not be retried automatically."),working=false);schedule()};throw cancelled}
        catch(error:Exception){if(state.value.record?.id==record.id){val message=if(error is AiServiceException)error.message else "The AI response could not be accepted. Try a smaller request or review the provider settings.";mutable.value=state.value.copy(record=record.copy(phase=AiPhase.INTERRUPTED,error=message),error=message);persist();mutable.value=state.value.copy(working=false)}}}
    }
    fun stop(){val old=state.value.record ?: return;if(old.phase==AiPhase.REQUESTING){network?.cancel();mutable.value=state.value.copy(record=old.copy(phase=AiPhase.INTERRUPTED,error="Request stopped. No automatic retry will occur."),working=false);schedule()}}
    fun validateOutput(){val record=state.value.record ?: return;val request=record.request ?: return;if(state.value.working)return;mutable.value=state.value.copy(working=true,error=null);scope.launch {try{val output=withContext(Dispatchers.Default){AiAuthoring.decode(record.outputText,request)};mutable.value=state.value.copy(preview=output,working=false,error=null)}catch(error:Exception){mutable.value=state.value.copy(preview=null,working=false,error="This output is not a valid result for the selected task. Check its JSON fields and content limits.")}}}
    fun save(copy:Boolean=false){
        val record=state.value.record ?: return;val request=record.request ?: return
        if(state.value.working || record.phase!=AiPhase.RESULT || state.value.preview==null)return
        mutable.value=state.value.copy(working=true,error=null)
        scope.launch {io.withLock {try{
            val output=withContext(Dispatchers.Default){AiAuthoring.decode(record.outputText,request)}
            val subject=requireNotNull(record.subject){"Choose a destination subject"};val identity=AiAuthoring.approval(request,output,copy,subject,record.chapter)
            val pending=record.copy(phase=AiPhase.SAVING,pendingSave=identity.first,pendingDigest=identity.second,error=null)
            mutable.value=state.value.copy(record=pending)
            // A private file failure must not trap accepted work before its canonical transaction.
            runCatching {withContext(Dispatchers.IO){store.write(pending)}}
            val receipt=withContext(Dispatchers.IO){commit(request,output,copy,subject,record.chapter)}
            val completed=pending.copy(phase=AiPhase.SAVED,saved=receipt.created,error=null)
            mutable.value=state.value.copy(record=completed,error=null)
            try{withContext(Dispatchers.IO){store.write(completed)};mutable.value=state.value.copy(diskError=null)}catch(cancelled:CancellationException){throw cancelled}catch(_:Exception){mutable.value=state.value.copy(diskError="Saved to the library. The private AI workspace could not be updated; library content is safe.")}
            mutable.value=state.value.copy(working=false)
        }catch(cancelled:CancellationException){throw cancelled}catch(error:Exception){mutable.value=state.value.copy(record=record,working=false,error=error.message ?: "Could not save generated content. The result is kept.")}}}
    }
    private suspend fun commit(request:AiRequest,output:AiOutput,copy:Boolean,subject:String,chapter:String?):AiSaveReceipt=db.withTransaction {
        val before=repository.snapshot();val identity=AiAuthoring.approval(request,output,copy,subject,chapter)
        before.workspace.aiSaves.find {it.id==identity.first}?.let {require(it.requestDigest==identity.second){"This save request changed"};return@withTransaction it}
        val plan=AiAuthoring.plan(before,request,output,copy,subject,chapter,System.currentTimeMillis())
        val occupied=before.quizzes.map {it.id}+before.quizzes.flatMap {it.questions.map {q->q.id}}+before.decks.map {it.id}+before.decks.flatMap {it.cards.map {c->c.id}}+before.qaBanks.map {it.id}+before.qaBanks.flatMap {it.questions.map {q->q.id}}+before.notes.map {it.id}
        val incoming=plan.content.quizzes.map {it.id}+plan.content.quizzes.flatMap {it.questions.map {q->q.id}}+plan.content.decks.map {it.id}+plan.content.decks.flatMap {it.cards.map {c->c.id}}+plan.content.qaBanks.map {it.id}+plan.content.qaBanks.flatMap {it.questions.map {q->q.id}}+plan.content.notes.map {it.id}
        require(incoming.none {it in occupied && it!=plan.replacingNote}){"Generated identities already exist. Existing content was not overwritten."}
        require(plan.created.none {ref->ref.id!=plan.replacingNote && before.workspace.trash.any {ref in it.removed}}){"Generated content is retained in Trash. Start a new request."}
        plan.content.quizzes.forEach {repository.save(it)};plan.content.decks.forEach {content.save(it)};plan.content.qaBanks.forEach {content.save(it)};plan.content.notes.forEach {content.save(it)}
        val current=repository.snapshot();val receipt=AiSaveReceipt(plan.operation,plan.digest,plan.created,System.currentTimeMillis())
        val workspace=current.workspace.copy(aiSaves=AiSaveReceipts.merge(current.workspace.aiSaves,listOf(receipt)))
        Portability.validate(current.copy(workspace=workspace));WorkspaceStorage.write(db,workspace);receipt
    }
    private fun schedule(){if(writer?.isActive==true)return;writer=scope.launch {while(state.value.record!=acknowledged){delay(250);if(!persist())break}}}
    private suspend fun persist():Boolean=io.withLock {val record=state.value.record ?: return@withLock true;try{withContext(Dispatchers.IO){store.write(record)};acknowledged=record;mutable.value=state.value.copy(diskError=null);true}catch(cancelled:CancellationException){throw cancelled}catch(_:Exception){mutable.value=state.value.copy(diskError="Private AI work has not been saved on this device. Keep this screen open or save validated output to the library.");false}}
    fun flush(){scope.launch {persist()}}
    internal suspend fun resetForTests()=withContext(Dispatchers.Main.immediate){
        require(BuildConfig.DEBUG && context.packageName.endsWith(".debug"))
        job.children.toList().forEach {it.cancelAndJoin()};writer=null;network=null;acknowledged=null
        withContext(Dispatchers.IO){vault.forget();store.discard()};mutable.value=AiState()
    }
    internal suspend fun stopForTests(){require(BuildConfig.DEBUG && context.packageName.endsWith(".debug"));job.cancelAndJoin()}
}
