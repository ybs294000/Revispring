package com.studyapp.android.features.app

import android.content.Context
import android.net.Uri
import androidx.work.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studyapp.android.data.*
import com.studyapp.engine.*
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

 data class AppState(val library: Library = Library(), val preferences: Preferences = Preferences(), val loaded: Boolean = false, val error: String? = null)
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel class AppViewModel @Inject constructor(
    val billing: PlayBilling,
    val workspace: WorkspaceRepository,
    val documents: DocumentRepository,
    val knowledge: KnowledgeRepository,
    val recovery: RecoveryRepository,
    val editors: AuthoringDraftController,
    val ai:com.studyapp.android.features.ai.AiRepository,
    private val documentRenderer: DocumentRenderer,
    val audio: com.studyapp.android.features.audio.AudioPlayback,
    val recorder: com.studyapp.android.features.audio.AudioRecorder,
    private val attachments: AttachmentStorage,
    val repository: StudyRepository, val learning: ContentRepository, private val settings: SettingsRepository,
    private val bundles: BundleFiles,
    private val anki: AnkiFiles,
    private val ankiExporter: AnkiExporter,
    private val features: FeatureSettingsRepository,
    private val reminders: com.studyapp.android.core.ReminderScheduler,
    private val backupControl: BackupControl,
    private val backupScheduler: com.studyapp.android.core.AutomaticBackupScheduler,
    private val images: ImageStorage,
    private val occlusionRenderer: OcclusionRenderer,
    private val maintenance: StorageMaintenance,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    private val documentPositions=linkedMapOf<String,Int>()
    private var documentPositionWriter: Job?=null
    private val attemptOperations=Mutex()
    private val answerEdits=AnswerEdits()
    private var answerSaveJob: Job?=null
    val savingAnswers=MutableStateFlow(false)
    val answerSaveError=MutableStateFlow<String?>(null)
    private val reload = MutableStateFlow(0)
    val state = reload.flatMapLatest {
        combine(repository.library, settings.preferences) { l, p -> AppState(l, p, true) }
            .catch { emit(AppState(loaded = true, error = "Couldn't open your study data. Please retry; saved records have not been cleared.")) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AppState())
    val backupState = backupControl.state.catch { emit(BackupControlState(lastError = "Could not read automatic-backup settings. Manual backup remains available.")) }.stateIn(viewModelScope, SharingStarted.Eagerly, BackupControlState())
    val backupRunning = combine(WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow("automatic-study-backup"), WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow("manual-study-backup")) { a, b -> (a + b).any { it.state == WorkInfo.State.RUNNING } }.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    fun chooseBackupFolder(uri: Uri) = task("Backup folder selected") { backupControl.choose(uri) }
    fun enableBackups(value: Boolean) = task { if (value) billing.requireTools(); backupControl.enable(value) }
    fun backupFrequency(hours: Long) = task { backupControl.update { it.copy(intervalHours = hours) } }
    fun backupRetention(keep: Int) = task { backupControl.update { it.copy(keep = keep) } }
    fun runBackup() = task { billing.requireTools(); backupScheduler.now() }
    fun savePreset(next: ExamPreset, expected: ExamPreset?, done: () -> Unit) = task("Exam preset saved") { billing.requireTools(); features.savePreset(next, expected); withContext(Dispatchers.Main) { done() } }
    fun deletePreset(expected: ExamPreset, done: () -> Unit) = task("Exam preset deleted") { features.deletePreset(expected); withContext(Dispatchers.Main) { done() } }
    fun bulk(expected: List<CollectionVersion>, destination: CollectionDestination?, delete: Boolean) = result({ billing.requireTools(); features.bulk(expected, destination, delete) },"bulk"){message.value="Collections updated"}
    val message = MutableStateFlow<String?>(null)
    fun contentOpened(ref:ContentRef){viewModelScope.launch(Dispatchers.IO){try{knowledge.opened(ref,System.currentTimeMillis())}catch(cancelled:CancellationException){throw cancelled}catch(_:Exception){/* Opening content must not fail because optional recency cannot be written. */}}}
    fun removeUnavailableShortcuts(expected:Set<ContentRef>)=task("Unavailable shortcuts removed"){knowledge.removeUnavailableShortcuts(expected)}
    fun favourite(ref:ContentRef,expected:Boolean)=task {knowledge.favourite(ref,expected,!expected)}
    fun pin(ref:ContentRef,expected:Boolean)=task {knowledge.pin(ref,expected,!expected)}
    fun contentTags(ref:ContentRef,expected:List<String>,tags:List<String>,done:()->Unit)=task("Tags saved"){knowledge.tags(ref,expected,tags,System.currentTimeMillis());withContext(Dispatchers.Main){done()}}
    fun contentRelation(expected:ContentRelation?,value:ContentRelation?,done:()->Unit)=task("Relationship updated"){knowledge.relation(expected,value);withContext(Dispatchers.Main){done()}}
    suspend fun preparePrint(request: StudyPrintRequest): StudyPrintContent = withContext(Dispatchers.IO) { StudyPrinting.prepare(repository.snapshot(),request) }
    val busy = MutableStateFlow(false)
    private var operations = 0
    private fun begin() { operations++; busy.value = true }
    private fun end() { operations--; busy.value = operations > 0 }
    val exportWarnings = MutableStateFlow<List<String>>(emptyList())
    val pendingImport = MutableStateFlow<StudyPack?>(null)
    val pendingMediaCount = MutableStateFlow(0)
    val pendingAttachmentCount = MutableStateFlow(0)
    val importProgress = MutableStateFlow<String?>(null)
    private val pendingBundle = java.util.concurrent.atomic.AtomicReference<StudyImportCandidate?>()
    val importWarnings = MutableStateFlow<List<String>>(emptyList())
    val importLocations = MutableStateFlow<List<MarkdownLocation>>(emptyList())
    val now = MutableStateFlow(System.currentTimeMillis())
    init {
        viewModelScope.launch {
            while (isActive) {
                now.value = System.currentTimeMillis()
                state.value.library.attempts.filter { it.finishedAt == null && (it.config.totalSeconds > 0 || it.config.questionSeconds > 0) }.forEach { a ->
                    runCatching {attemptOperations.withLock {flushAnswersLocked(a.id);if(answerEdits.snapshot(a.id).isEmpty())repository.changeAttempt(a.id,(state.value.preferences.revisionEnabled && state.value.preferences.quizRevision),now.value){it}}}
                        .onFailure { if (it is CancellationException) throw it; message.value = it.message ?: "Could not save timer state" }
                }
                state.value.library.study.sessions.filter { it.finishedAt == null && SessionEngine.tick(it, now.value) != it }.forEach { session ->
                    runCatching { learning.changeSession(session.id, now.value) { it } }.onFailure { if (it is CancellationException) throw it; message.value = it.message ?: "Could not save timer completion" }
                }
                delay(1000)
            }
        }
    }
    fun task(success: String? = null, block: suspend () -> Unit) {
        viewModelScope.launch {
            begin()
            try { withContext(Dispatchers.IO) { block() }; if (success != null) message.value = success }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { message.value = e.message ?: "Something went wrong. Try again." }
            finally { end() }
        }
    }
    fun preferences(transform: (Preferences) -> Preferences) = task { settings.update(transform) }
    fun saveAiProfile(profile:AiStudyProfile)=task("Study profile saved on this device"){settings.update {it.copy(aiStudyProfile=profile)}}
    suspend fun importImage(uri: Uri, owner: String): MediaAsset = withContext(Dispatchers.Main.immediate) {
        begin()
        try { withContext(Dispatchers.IO) {
            val job = currentCoroutineContext()
            val name = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }?.take(255)?.takeIf { it.isNotBlank() } ?: "Image"
            context.contentResolver.openInputStream(uri)?.use { images.importLeased(it, name, owner) { job.ensureActive() } } ?: error("Unable to open image")
        } } finally { end() }
    }
    fun closeImageDraft(owner: String, done: () -> Unit) = task {
        images.releaseLease(owner)
        withContext(Dispatchers.Main) { done() }
    }

    fun importAudio(uri: Uri, subjectId: String, unitId: String?) = task("Audio note imported") {
        val job=currentCoroutineContext()
        val name=context.contentResolver.query(uri,arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),null,null,null)?.use { if(it.moveToFirst())it.getString(0) else null }?.take(255)?.filter { it.code>=32 }?.takeIf { it.isNotBlank() } ?: "Audio recording"
        val asset=context.contentResolver.openInputStream(uri)?.use { attachments.import(it,name,AttachmentKind.AUDIO){job.ensureActive()} } ?: error("Cannot open the selected audio file")
        workspace.addAudio(asset,AudioNote(subjectId=subjectId,unitId=unitId,title=name.take(300),assetId=asset.id))
    }
    fun playCardAudio(cue: CardAudio) = task {audio.playCue(cue.mediaId)}
    fun resumeLibraryAudio() = task {audio.resumeLibrary()}
    fun importPdf(uri: Uri, subjectId: String, unitId: String?, actionId: String) = task("PDF imported") {
        val job=currentCoroutineContext()
        val name=context.contentResolver.query(uri,arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),null,null,null)?.use {if(it.moveToFirst())it.getString(0) else null}?.take(255)?.filter {it.code>=32}?.takeIf {it.isNotBlank()} ?: "Document.pdf"
        val asset=context.contentResolver.openInputStream(uri)?.use {attachments.import(it,name,AttachmentKind.PDF){job.ensureActive()}} ?: error("Cannot open the selected PDF")
        documents.add(asset,StudyDocument(actionId,subjectId,unitId,name.substringBeforeLast('.').takeIf {it.isNotBlank()} ?: name,asset.id))
    }
    private suspend fun documentAsset(document: StudyDocument): StudyAttachment {
        val pack=repository.snapshot()
        require(pack.workspace.documents.any {it.id==document.id && it.assetId==document.assetId}) {"Document is unavailable or changed"}
        return requireNotNull(pack.workspace.attachments.find {it.id==document.assetId}) {"PDF file is missing"}
    }
    suspend fun renderDocument(document: StudyDocument,page: Int): DocumentPage = withContext(Dispatchers.IO) {
        val job=currentCoroutineContext();documentRenderer.render(documentAsset(document),page){job.ensureActive()}
    }
    suspend fun selectedDocumentText(document: StudyDocument,page: Int,region: PdfRegion): String = withContext(Dispatchers.IO) {
        val job=currentCoroutineContext();documentRenderer.selectedText(documentAsset(document),page,region){job.ensureActive()}
    }
    @androidx.annotation.MainThread fun documentPage(id: String,page: Int) {
        documentPositions[id]=page
        if(documentPositionWriter?.isActive==true)return
        documentPositionWriter=viewModelScope.launch {
            while(documentPositions.isNotEmpty()) {
                val (target,position)=documentPositions.entries.first().let {it.key to it.value}
                try {withContext(Dispatchers.IO){documents.page(target,position)}}
                catch(cancelled: CancellationException){throw cancelled}
                catch(error: Exception){message.value=error.message ?: "Could not save the PDF reading position"}
                if(documentPositions[target]==position)documentPositions.remove(target)
            }
        }
    }
    fun documentMetadata(expected: StudyDocument,title: String,unit: String?,done: ()->Unit) = result({documents.metadata(expected,title,unit)},"document:${expected.id}"){done()}
    fun documentAnnotation(id: String,next: PdfAnnotation?,expected: PdfAnnotation?,done: ()->Unit) = result({documents.annotation(id,next,expected)},"annotation:${next?.id ?: expected?.id}"){done()}
    fun documentBookmark(id: String,page: Int,label: String="") = task {documents.bookmark(id,page,label)}
    fun documentExcerpt(document: StudyDocument,page: Int,quote: String,region: PdfRegion?,actionId: String,title: String,deckId: String?,owner: String,done: ()->Unit) = result({
        val job=currentCoroutineContext()
        val image=region?.let {documentRenderer.crop(documentAsset(document),page,it,owner){job.ensureActive()}.id}
        documents.excerpt(document,page,quote,image,actionId,title,deckId,System.currentTimeMillis())
    },"excerpt:$actionId"){closeImageDraft(owner,done)}
    fun exportPdf(uri: Uri,document: StudyDocument) = task("Original PDF exported without Revispring annotations") {
        val job=currentCoroutineContext();val asset=documentAsset(document)
        context.contentResolver.openOutputStream(uri,"wt")?.use {documentRenderer.exportOriginal(asset,it){job.ensureActive()}} ?: error("Cannot write this PDF destination")
    }
    fun toggleAudio() = task {audio.toggle()}
    fun playAudio(ids: List<String>,index: Int=0,playlist: String?=null) = task { audio.play(ids,index,playlist) }
    fun saveAudio(next: AudioNote,expected: AudioNote,done: ()->Unit) = task("Audio note saved") {
        workspace.saveAudio(next,expected);withContext(Dispatchers.Main){done()}
    }
    fun savePlaylist(next: AudioPlaylist,expected: AudioPlaylist?,done: ()->Unit) = task("Playlist saved") {
        workspace.savePlaylist(next,expected);withContext(Dispatchers.Main){done()}
    }
    fun saveExam(next: Examination, expected: Examination?, done: () -> Unit) = task("Exam saved") { workspace.saveExam(next,expected);withContext(Dispatchers.Main) { done() } }
    fun applyExamPlan(exam: Examination, proposal: ExamPlanProposal, expected: List<DailyPlan>, done: () -> Unit) = task("Study plan added") { workspace.applyPlan(exam,proposal,expected);withContext(Dispatchers.Main) { done() } }
    fun cleanStorage() = task {
        val result = maintenance.clean()
        message.value = "Removed ${result.chunks} obsolete payload versions and ${result.media.removed} unused images (${result.media.bytes / 1024} KiB). ${result.media.protected} draft/legacy images protected."
    }
    fun start(quiz: Quiz, config: QuizConfig, onStarted: (String) -> Unit) = result({ repository.start(quiz, config, System.currentTimeMillis()) }, "start-quiz:${quiz.id}") { onStarted(it.id) }
    fun saveQuiz(quiz: Quiz, expected:Quiz?=null, onSaved: () -> Unit) = result({ repository.saveQuizMetadata(quiz,expected) }, "save-quiz:${quiz.id}") { onSaved() }
    fun saveQuestion(quizId: String,next: Question,expected: Question?,done: ()->Unit) = result({repository.saveQuestion(quizId,next,expected)},"save-question:$quizId:${next.id}"){done()}
    fun assess(attempt: Attempt,questionId: String,score: Int,sequence: Int,comment: String,done: ()->Unit) = task("Assessment saved") {workspace.assess(attempt,questionId,score,sequence,comment,state.value.preferences,System.currentTimeMillis());withContext(Dispatchers.Main){done()}}
    fun retry(id: String, onStarted: (String) -> Unit) = result({ repository.retry(id, System.currentTimeMillis()) }, "retry:$id") { onStarted(it.id) }
    fun answer(id: String,questionId: String,response: Answer): Boolean {
        val time=System.currentTimeMillis();val attempt=state.value.library.attempts.find {it.id==id} ?: return false
        if(attempt.finishedAt!=null || questionId in attempt.locked || QuizEngine.totalDeadline(attempt)?.let {time>=it}==true || QuizEngine.questionDeadline(attempt,questionId)?.let {time>=it}==true){flushAnswers();return false}
        answerEdits.put(id,questionId,response,time);savingAnswers.value=true;answerSaveError.value=null
        answerSaveJob?.cancel();answerSaveJob=viewModelScope.launch {delay(300);answerSaveJob=null;attemptOperations.withLock {flushAnswersLocked()}}
        return true
    }
    private suspend fun flushAnswersLocked(id: String?=null) {
        for(edit in answerEdits.snapshot(id)) {
            try {repository.changeAttempt(edit.attemptId,state.value.preferences.revisionEnabled && state.value.preferences.quizRevision,edit.at){QuizEngine.answerQuestion(it,edit.questionId,edit.answer,edit.at)};answerEdits.acknowledge(edit)}
            catch(cancelled: CancellationException){throw cancelled}
            catch(error: Exception){answerSaveError.value=error.message ?: "Could not save your answer";message.value=answerSaveError.value}
        }
        savingAnswers.value=answerEdits.size>0;if(answerEdits.size==0)answerSaveError.value=null
    }
    fun pendingAnswer(id: String,question: String): Answer?=answerEdits.snapshot(id).find {it.questionId==question}?.answer
    fun flushAnswers(){viewModelScope.launch {attemptOperations.withLock {flushAnswersLocked()}}}
    fun change(id: String,action: (Attempt,Long)->Attempt) {
        val time=System.currentTimeMillis()
        viewModelScope.launch {
            try {attemptOperations.withLock {flushAnswersLocked(id);check(answerEdits.snapshot(id).isEmpty()) {"Your answer has not saved. Retry saving before continuing."};repository.changeAttempt(id,state.value.preferences.revisionEnabled && state.value.preferences.quizRevision,time){action(it,time)}}}
            catch(cancelled: CancellationException){throw cancelled}
            catch(error: Exception){message.value=error.message ?: "Could not save your answer"}
        }
    }
    private val importRequest = java.util.concurrent.atomic.AtomicLong()
    fun cancelImport() {
        importRequest.incrementAndGet()
        pendingImport.value = null
        pendingMediaCount.value = 0
        pendingAttachmentCount.value = 0
        importProgress.value = null
        importWarnings.value = emptyList()
        importLocations.value = emptyList()
        pendingBundle.getAndSet(null)?.let(bundles::discard)
    }
    override fun onCleared() {
        editors.flushAll()
        audio.disconnect()
        pendingBundle.getAndSet(null)?.let(bundles::discard)
    }
    fun previewImport(uri: Uri) = previewData(uri, false)
    fun previewBundle(uri: Uri) = previewData(uri, true)
    fun previewMarkdownBundle(uri: Uri, subjectId: String, unitId: String?) = previewData(uri, true, subjectId, unitId)
    fun previewAnki(uri: Uri, subjectId: String, unitId: String?, keepSchedule: Boolean) = previewData(uri, true, subjectId, unitId, true, keepSchedule)
    private fun previewData(uri: Uri, bundle: Boolean, notesSubject: String? = null, notesUnit: String? = null, ankiPackage: Boolean = false, keepSchedule: Boolean = false) {
        cancelImport()
        val request = importRequest.get()
        importProgress.value = if (ankiPackage) "Reading Anki package…" else if (bundle) "Reading bundle…" else "Reading study data…"
        viewModelScope.launch {
            begin()
            var candidate: StudyImportCandidate? = null
            var referenceWarnings: List<String> = emptyList()
            try {
                val job = currentCoroutineContext()
                fun checkCurrent() {
                    job.ensureActive()
                    if (importRequest.get() != request) throw CancellationException("Import preview superseded")
                }
                val pack = withContext(Dispatchers.IO) {
                    if (bundle) {
                        val parsed = context.contentResolver.openInputStream(uri)?.use { input ->
                            if (notesSubject != null) {
                                val current = repository.snapshot()
                                val subject = current.subjects.find { it.id == notesSubject } ?: error("Subject is unavailable")
                                if (ankiPackage) {
                                    val name = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                                        ?.take(255)?.takeIf { it.isNotBlank() && it.none { c -> c.code < 32 } } ?: "Anki package.apkg"
                                    anki.preview(input, subject, current, notesUnit, keepSchedule, name, checkActive = ::checkCurrent)
                                } else bundles.previewMarkdown(input, subject, current.chapters, notesUnit, ::checkCurrent)
                            } else bundles.preview(input, ::checkCurrent)
                        } ?: error("Unable to open bundle")
                        candidate = parsed
                        parsed.pack
                    } else Portability.decode(read(uri)).also {referenceWarnings=bundles.referenceWarnings(it)}
                }
                checkCurrent()
                importProgress.value = "Checking identifiers…"
                withContext(Dispatchers.IO) { repository.checkImport(pack) }
                if (importRequest.get() == request) {
                    pendingBundle.set(candidate)
                    pendingMediaCount.value = candidate?.media?.size ?: 0
                    pendingAttachmentCount.value = candidate?.attachments?.size ?: 0
                    importWarnings.value = candidate?.warnings.orEmpty()+referenceWarnings
                    importLocations.value = candidate?.locations.orEmpty()
                    pendingImport.value = pack
                    candidate = null // ownership moves to the pending preview
                }
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) { if (importRequest.get() == request) message.value = error.message ?: "Could not read study data" }
            finally { candidate?.let(bundles::discard); if (importRequest.get() == request) importProgress.value = null; end() }
        }
    }
    fun confirmImport(restorePreferences: Boolean) {
        val pack = pendingImport.value ?: run { message.value = "Choose a file first"; return }
        val candidate = pendingBundle.getAndSet(null)
        pendingImport.value = null
        pendingMediaCount.value = 0
        pendingAttachmentCount.value = 0
        task("Import complete") {
            val mediaOwner = newId()
            try {
                repository.checkImport(pack)
                val job = currentCoroutineContext()
                candidate?.let { bundles.publishImages(it, mediaOwner) { job.ensureActive() } }
                repository.import(pack) // repeats conflict checking inside the write transaction
                pack.preferences?.let { prefs -> if (restorePreferences) settings.update { prefs } }
            } finally { try { images.releaseLease(mediaOwner) } finally { candidate?.close() } }
        }
    }
    fun exportAnki(uri: Uri, sourceId: String, modern: Boolean, progress: Boolean) = task("Anki package exported") {
        val job = currentCoroutineContext()
        val snapshot = repository.snapshot()
        val result = ankiExporter.export(snapshot, setOf(sourceId), modern, progress) { job.ensureActive() }
        try {
            context.contentResolver.openOutputStream(uri, "wt")?.use { output -> result.file.inputStream().use { input ->
                val buffer = ByteArray(32 * 1024)
                while (true) { job.ensureActive(); val n = input.read(buffer); if (n == -1) break; output.write(buffer, 0, n) }
            } } ?: error("Unable to write Anki package")
            exportWarnings.value = result.warnings
        } finally { result.file.delete() }
    }
    private suspend fun flushDocumentPositions() = withContext(Dispatchers.Main.immediate){documentPositionWriter?.join();Unit}
    fun exportBundle(uri: Uri) = writeBundle(uri, null, false)
    fun exportSelection(uri: Uri, selection: BundleSelection, includeHistory: Boolean) = writeBundle(uri, selection, includeHistory)
    private fun writeBundle(uri: Uri, selection: BundleSelection?, includeHistory: Boolean) = task("Bundle exported") {
        val job = currentCoroutineContext()
        audio.flushForExport();flushDocumentPositions()
        val snapshot = repository.snapshot(if (selection == null) state.value.preferences else null)
        val pack = if (selection == null) snapshot else SelectedBundle.select(snapshot, selection, includeHistory)
        val file = bundles.export(pack) { job.ensureActive() }
        try {
            context.contentResolver.openOutputStream(uri, "wt")?.use { output -> file.inputStream().use { input ->
                val buffer = ByteArray(32 * 1024)
                while (true) { job.ensureActive(); val n = input.read(buffer); if (n == -1) break; output.write(buffer, 0, n) }
            } } ?: error("Unable to write bundle")
        } finally { file.delete() }
    }
    val noteDrafts = mutableMapOf<String, Note>()
    fun retryLoad() { reload.value += 1 }
    internal fun read(uri: Uri): String {
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                require(out.size() + count <= Portability.MAX_BYTES) { "File exceeds 20 MB" }
                out.write(buffer, 0, count)
            }
            out.toByteArray() } ?: error("Unable to open file")
        require(bytes.size <= Portability.MAX_BYTES) { "File exceeds 20 MB" }
        return Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
    }
    fun importCsv(uri: Uri, quizId: String) = task("Questions imported") {
        val questions = QuizCsv.decode(read(uri))
        val quiz = repository.snapshot().quizzes.find { it.id == quizId } ?: error("Quiz no longer exists")
        repository.save(quiz.copy(questions = quiz.questions + questions))
    }
    fun export(uri: Uri, quizId: String? = null, csv: Boolean = false) = task("Export saved") {
        if(quizId==null){audio.flushForExport();flushDocumentPositions()}
        val pack = repository.snapshot(state.value.preferences)
        val quiz = quizId?.let { id -> pack.quizzes.find { it.id == id } ?: error("Quiz no longer exists") }
        exportWarnings.value=if(csv && quiz!=null)KnowledgeTransfer.warnings(pack,ContentCatalog.refs(SelectedBundle.select(pack,BundleSelection(collectionIds=setOf(quiz.id))))) else emptyList()
        val text = when {
            csv && quiz != null -> QuizCsv.encode(quiz.questions)
            quiz != null -> Portability.encode(SelectedBundle.select(pack,BundleSelection(collectionIds=setOf(quiz.id))))
            else -> Portability.encode(pack)
        }
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } ?: error("Unable to write file")
    }

    private val pendingActions = mutableSetOf<String>()
    private fun <T> result(block: suspend () -> T, key: String? = null, success: (T) -> Unit) {
        if (key != null && !pendingActions.add(key)) return
        viewModelScope.launch {
            begin()
            try { val value = withContext(Dispatchers.IO) { block() }; success(value) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { message.value = e.message ?: "Could not save your changes" }
            finally { key?.let { pendingActions.remove(it) }; end() }
        }
    }
    suspend fun recoveryPreview(ref:ContentRef)=withContext(Dispatchers.IO){recovery.preview(ref)}
    fun trashContent(ref:ContentRef,version:String,operation:String)=result({recovery.delete(ref,version,operation)},"trash:$operation"){message.value="Moved to Trash. Restore it from Settings > Trash & recovery."}
    fun restoreContent(snapshot:String,operation:String,parents:Boolean)=result({recovery.restore(snapshot,operation,parents)},"restore:$operation"){value->message.value=value.event?.let {"Restored. ${it.reattached} memberships restored; ${it.skipped} changed memberships kept; ${it.recreated} missing parents recreated."} ?: "Restored"}
    fun purgeContent(snapshot:String,operation:String)=result({recovery.purge(snapshot,operation)},"purge:$operation"){message.value="Permanently removed from Trash. Existing study history remains."}
    suspend fun duplicationPreview(ref:ContentRef)=withContext(Dispatchers.IO){learning.duplicationPreview(ref)}
    fun duplicateContent(ref:ContentRef,title:String,version:String,operationId:String)=result({learning.duplicate(ref,title,version,operationId=operationId)},"duplicate:$operationId"){/* The durable receipt drives navigation in the current UI owner. */}
    suspend fun diagramBitmap(id: String) = withContext(Dispatchers.IO) {occlusionRenderer.bitmap(id)}
    private suspend fun prepareCardSource(source: NativeCardSource, owner: String): NativeCardSource {
        val job=currentCoroutineContext()
        return source.occlusion?.let {source.copy(occlusion=occlusionRenderer.prepare(it,owner){job.ensureActive()})} ?: source
    }
    suspend fun prepareCardPreview(source: NativeCardSource,owner: String): List<Flashcard> = withContext(Dispatchers.IO) {
        if(source.mode==NativeCardMode.BASIC)listOf(Flashcard(source.groupId,source.front,source.back,source.hint))
        else NativeCards.generate(prepareCardSource(source,owner))
    }
    fun saveCardsVersion(deckId: String, source: NativeCardSource, expectedVersion: String, preserveLegacy: Boolean, owner: String, done: () -> Unit) = result({ learning.saveCardsVersion(deckId, prepareCardSource(source,owner), expectedVersion, preserveLegacy) }, "save:$deckId") { done() }
    fun saveCards(deckId: String, source: NativeCardSource, expected: List<Flashcard>, done: () -> Unit) = result({ learning.saveCards(deckId, source, expected) }, "save:$deckId") { done() }
    fun saveCard(deckId: String, card: Flashcard, expected: Flashcard?, done: () -> Unit) = result({ learning.saveCard(deckId, card, expected) }, "save:$deckId") { done() }
    fun save(deck: Deck, done: () -> Unit) = result({ learning.save(deck) }, "save:${deck.id}") { done() }
    fun save(note: Note, done: () -> Unit) = result({ learning.save(note) }, "save:${note.id}") { done() }
    fun renameCollection(kind:LearningKind,id:String,title:String,expectedTitle:String)=result({learning.renameCollection(kind,id,title,expectedTitle)},"rename:$kind:$id"){}
    fun changeCollectionChapter(kind:LearningKind,id:String,chapter:String?,expectedChapter:String?)=result({learning.changeCollectionChapter(kind,id,chapter,expectedChapter)},"chapter:$kind:$id"){}
    fun save(bank: QaBank, done: () -> Unit) = result({ learning.save(bank) }, "save:${bank.id}") { done() }
    fun refreshReminders() { viewModelScope.launch(Dispatchers.IO) {
        try { reminders.reconcile(settings.preferences.first(), features) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { message.value = "Could not refresh study reminders. Try again in Settings." }
    } }
    fun openScopeReview(scope: RecallScope, done: () -> Unit) = task {
        features.activateScope(scope, state.value.preferences)
        withContext(Dispatchers.Main) { done() }
    }
    fun saveRecallPolicy(next: RecallPolicy, expected: RecallPolicy?, done: () -> Unit) = task("Recall settings saved") {
        features.savePolicy(next, expected, state.value.preferences)
        withContext(Dispatchers.Main) { done() }
    }
    fun resetRecallPolicy(expected: RecallPolicy, done: () -> Unit) = task("Inherited settings restored") {
        features.resetPolicy(expected)
        withContext(Dispatchers.Main) { done() }
    }
    fun openReview(sourceId: String, done: () -> Unit) = result({ learning.scheduleSource(sourceId) }) { done() }
    fun review(item: LearningSnapshot, rating: Rating, response: String, scheduled: Boolean, expectedDue: Long?, actionId: String, done: () -> Unit) = result({
        learning.rate(item.itemId, rating, response, scheduled, expectedDue, actionId, state.value.preferences, System.currentTimeMillis(), expectedItem = item)
    }) { done() }
    fun startStudy(subjectId: String?, goal: String, minutes: Int, kind: SessionKind, started: (String) -> Unit) = result({
        learning.startSession(subjectId, goal, minutes, kind, System.currentTimeMillis())
    }) { started(it.id) }
    fun reflectAndPlan(id: String, reflection: Reflection, date: String, done: () -> Unit) = result({ learning.reflectAndPlan(id, reflection, date, state.value.preferences.focusMinutes, System.currentTimeMillis()) }) { done() }
    fun session(id: String, action: (StudySession, Long) -> StudySession) = task {
        val time = System.currentTimeMillis(); learning.changeSession(id, time) { action(it, time) }
    }
    fun exportStudy(uri: Uri, sourceId: String, kind: LearningKind, format: String = "json") = task("Export saved") {
        val pack = repository.snapshot()
        val selected=SelectedBundle.select(pack,BundleSelection(collectionIds=setOf(sourceId)))
        exportWarnings.value=if(format in setOf("csv","md"))KnowledgeTransfer.warnings(pack,ContentCatalog.refs(selected)) else emptyList()
        val text = when {
            kind == LearningKind.FLASHCARD -> {
                val deck = pack.decks.find { it.id == sourceId } ?: error("Deck no longer exists")
                if (format == "csv") FlashcardCsv.encode(deck.cards) else {
                    val selection = BundleSelection(collectionIds = setOf(deck.id))
                    Portability.encode(SelectedBundle.select(pack, selection))
                }
            }
            kind == LearningKind.QA -> {
                val bank = pack.qaBanks.find { it.id == sourceId } ?: error("Q&A bank no longer exists")
                Portability.encode(selected)
            }
            else -> {
                val note = pack.notes.find { it.id == sourceId } ?: error("Note no longer exists")
                if (format == "md") note.markdown else Portability.encode(selected)
            }
        }
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } ?: error("Unable to write file")
    }
    fun generateSheet(subjectId: String, chapterId: String?, title: String, notes: Boolean, cards: Boolean, qa: Boolean, quizzes: Boolean, done: (String) -> Unit) = result({
        val pack = repository.snapshot()
        val sources = mutableListOf<SheetSource>()
        if (notes) pack.notes.filter { it.subjectId == subjectId && !it.sheet && (chapterId == null || it.chapterId == chapterId) }.forEach { sources += SheetSource(it.id, it.title, it.markdown) }
        if (cards) pack.decks.filter { it.subjectId == subjectId && (chapterId == null || it.chapterId == chapterId) }.forEach { deck -> deck.cards.forEach { sources += SheetSource(it.id, it.front, it.back) } }
        if (qa) pack.qaBanks.filter { it.subjectId == subjectId && (chapterId == null || it.chapterId == chapterId) }.forEach { bank -> bank.questions.forEach { sources += SheetSource(it.id, it.prompt, it.answer) } }
        if (quizzes) pack.quizzes.filter { it.subjectId == subjectId && (chapterId == null || it.chapterId == chapterId) }.forEach { quiz -> quiz.questions.forEach { q -> sources += SheetSource(q.id, q.prompt, QuestionText.correct(q) + "\n\n" + q.explanation) } }
        require(sources.any { it.body.isNotBlank() }) { "No text found in the selected content" }
        val sheet = RevisionSheets.build(title, sources)
        Note(subjectId = subjectId, chapterId = chapterId, title = title, markdown = sheet.markdown, sheet = true, sourceIds = sheet.sourceIds).also { it.validate();editors.prepareGenerated(it) }
    }) { note -> noteDrafts[note.id] = note; done(note.id) }
    fun importCards(uri: Uri, deckId: String) = task("Cards imported") {
        val cards = FlashcardCsv.decode(read(uri)); val deck = repository.snapshot().decks.find { it.id == deckId } ?: error("Deck no longer exists")
        learning.save(deck.copy(cards = deck.cards + cards))
    }
    fun importNote(uri: Uri, subjectId: String, chapterId: String?, sheet: Boolean) = task("Markdown imported") {
        val body = read(uri)
        val name = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        learning.save(Note(subjectId = subjectId, chapterId = chapterId, title = name?.substringBeforeLast('.')?.take(300)?.takeIf { it.isNotBlank() } ?: "Imported note", markdown = body, sheet = sheet))
    }

    fun demo() = task("Sample quiz added") {
        val s = Subject(name = "A little curiosity")
        val q = Quiz(subjectId = s.id, title = "Everyday science", description = "A short sample to explore the quiz experience.", questions = listOf(
            Question(prompt = "Which planet is known as the Red Planet?", options = listOf(Option("mars", "Mars"), Option("venus", "Venus"), Option("earth", "Earth"), Option("neptune", "Neptune")), correctIds = setOf("mars"), hint = "Its name belongs to a Roman god of war.", explanation = "Iron oxide on the surface gives Mars its reddish appearance."),
            Question(prompt = "Which of these are renewable energy sources?", type = QuestionType.MULTIPLE, options = listOf(Option("solar", "Solar"), Option("wind", "Wind"), Option("coal", "Coal"), Option("gas", "Natural gas")), correctIds = setOf("solar", "wind"), explanation = "Solar and wind are naturally replenished. Coal and natural gas are fossil fuels."),
            Question(prompt = "Sound can travel through a vacuum.", type = QuestionType.TRUE_FALSE, options = listOf(Option("true", "True"), Option("false", "False")), correctIds = setOf("false"), explanation = "Sound needs a medium such as air, water or a solid to propagate."),
        ))
        repository.import(StudyPack(subjects = listOf(s), quizzes = listOf(q)))
    }
}
