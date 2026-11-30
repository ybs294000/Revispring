package com.studyapp.android.data

import androidx.room.withTransaction
import com.studyapp.engine.*
import kotlinx.serialization.encodeToString
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

@Singleton class ContentRepository @Inject constructor(private val db: StudyDatabase, private val repository: StudyRepository) {
    private val dao get() = db.contentDao()
    private val json get() = Portability.json
    private fun <T> replace(items: List<T>, value: T, id: (T) -> String): List<T> = items.filter { id(it) != id(value) } + value
    private suspend fun prepare(old: StudyPack, next: StudyPack, sourceId: String, now: Long, validateGraph:Boolean=true): List<LearningState> {
        val previous = LearningCatalog.items(old.decks, old.notes, old.qaBanks).filter { it.sourceId == sourceId }.associateBy { it.itemId }
        val nextItems = LearningCatalog.items(next.decks, next.notes, next.qaBanks).filter { it.sourceId == sourceId }
        val oldStates = old.learningStates.associateBy { it.itemId }
        val readingKinds=setOf(LearningKind.NOTE,LearningKind.SHEET)
        val states = nextItems.map { item ->
            val state = oldStates[item.itemId]
            val before = previous[item.itemId]
            val sameKind=before!=null && (before.kind==item.kind || before.kind in readingKinds && item.kind in readingKinds)
            val unchanged = before != null && sameKind && before.answer == item.answer && before.hint == item.hint && before.keywords == item.keywords && before.typed == item.typed && before.frontAudio == item.frontAudio && before.backAudio == item.backAudio && (item.kind in listOf(LearningKind.NOTE, LearningKind.SHEET) || before.prompt == item.prompt)
            if (state != null && unchanged) state.copy(kind=item.kind) else LearningState(item.itemId, sourceId, item.kind, now)
        }
        if(validateGraph)Portability.validate(next.copy(learningStates = old.learningStates.filter { it.sourceId != sourceId } + states, recallPolicies = RecallPolicies.reachable(next)))
        return states
    }
    private suspend fun writeStates(source: String, states: List<LearningState>) { dao.deleteSchedules(source); dao.putLearningStates(states.map { LearningStateRow(it.itemId, it.sourceId, PayloadStorage.encode(db, it)) }) }
    suspend fun save(deck: Deck, now: Long = System.currentTimeMillis()) = db.withTransaction {
        deck.validate(); val old = repository.snapshot(); val next = old.copy(decks = replace(old.decks, deck) { it.id })
        val states = prepare(old, next, deck.id, now)
        dao.put(DeckRow(deck.id, deck.subjectId, PayloadStorage.encode(db, deck))); writeStates(deck.id, states); FeatureSettingsStorage.prune(db, next)
    }
    suspend fun saveCards(deckId: String, source: NativeCardSource, expected: List<Flashcard>, now: Long = System.currentTimeMillis()) = db.withTransaction {
        val old = repository.snapshot()
        val deck = old.decks.find { it.id == deckId } ?: error("Deck no longer exists")
        save(NativeCards.replace(deck, source, expected), now)
    }
    suspend fun saveCardsVersion(deckId: String, source: NativeCardSource, expectedVersion: String, preserveLegacy: Boolean, now: Long = System.currentTimeMillis()) = db.withTransaction {
        val old = repository.snapshot()
        val deck = old.decks.find { it.id == deckId } ?: error("Deck no longer exists")
        save(NativeCards.replace(deck, source, expectedVersion, preserveLegacy), now)
    }
    suspend fun saveCard(deckId: String, card: Flashcard, expected: Flashcard?, now: Long = System.currentTimeMillis()) = db.withTransaction {
        val old = repository.snapshot()
        val deck = old.decks.find { it.id == deckId } ?: error("Deck no longer exists")
        require(deck.cards.find { it.id == card.id } == expected) { "This card changed. Reopen the editor." }
        save(deck.copy(cards = replace(deck.cards, card) { it.id }), now)
    }
    suspend fun save(note: Note, now: Long = System.currentTimeMillis()) = db.withTransaction {
        val updated = note.copy(updatedAt = now); updated.validate(); val old = repository.snapshot()
        val states = prepare(old, old.copy(notes = replace(old.notes, updated) { it.id }), note.id, now)
        dao.put(NoteRow(updated.id, updated.subjectId, PayloadStorage.encode(db, updated))); writeStates(note.id, states); FeatureSettingsStorage.prune(db, old.copy(notes = replace(old.notes, updated) { it.id }))
    }
    suspend fun save(bank: QaBank, now: Long = System.currentTimeMillis()) = db.withTransaction {
        bank.validate(); val old = repository.snapshot()
        val states = prepare(old, old.copy(qaBanks = replace(old.qaBanks, bank) { it.id }), bank.id, now)
        dao.put(QaBankRow(bank.id, bank.subjectId, PayloadStorage.encode(db, bank))); writeStates(bank.id, states); FeatureSettingsStorage.prune(db, old.copy(qaBanks = replace(old.qaBanks, bank) { it.id }))
    }
    suspend fun renameCollection(kind:LearningKind,id:String,title:String,expectedTitle:String,now:Long=System.currentTimeMillis())=db.withTransaction {
        val pack=repository.snapshot()
        when(kind){
            LearningKind.FLASHCARD->{val current=pack.decks.find {it.id==id} ?: error("Deck no longer exists");require(current.title==expectedTitle){"The collection name changed. Reopen its rename dialog."};save(current.copy(title=title),now)}
            LearningKind.QA->{val current=pack.qaBanks.find {it.id==id} ?: error("Q&A bank no longer exists");require(current.title==expectedTitle){"The collection name changed. Reopen its rename dialog."};save(current.copy(title=title),now)}
            else->error("Choose a deck or Q&A bank")
        }
    }
    suspend fun changeCollectionChapter(kind:LearningKind,id:String,chapter:String?,expectedChapter:String?,now:Long=System.currentTimeMillis())=db.withTransaction {
        val pack=repository.snapshot()
        fun check(current:String?,subject:String){require(current==expectedChapter){"The collection chapter changed. Reopen its chapter dialog."};require(chapter==null || pack.chapters.any {it.id==chapter && it.subjectId==subject}){"Choose a chapter in this subject"}}
        when(kind){
            LearningKind.FLASHCARD->{val current=pack.decks.find {it.id==id} ?: error("Deck no longer exists");check(current.chapterId,current.subjectId);save(current.copy(chapterId=chapter),now)}
            LearningKind.QA->{val current=pack.qaBanks.find {it.id==id} ?: error("Q&A bank no longer exists");check(current.chapterId,current.subjectId);save(current.copy(chapterId=chapter),now)}
            else->error("Choose a deck or Q&A bank")
        }
    }
    suspend fun saveDraftNote(draft:EditorDraft,operationId:String,now:Long=System.currentTimeMillis()):EditorSaveReceipt=db.withTransaction {
        require(validId(operationId));draft.validate();val before=repository.snapshot()
        before.workspace.editorSaves.find {it.id==operationId}?.let {saved->require(saved.matches(draft) && saved.created==draft.target && saved.copyTitle==null && saved.copyParent==null){"This editor save request changed"};return@withTransaction saved}
        val note=NoteDrafts.prepare(before,draft,now);save(note,now)
        val current=repository.snapshot();val receipt=EditorSaveReceipt(operationId,draft.id,draft.kind,draft.target,draft.parent,draft.text.revision,draft.text.digest,draft.sourceVersion,NoteDrafts.version(note),now)
        val workspace=current.workspace.copy(editorSaves=EditorSaves.merge(current.workspace.editorSaves,listOf(receipt)))
        Portability.validate(current.copy(workspace=workspace));WorkspaceStorage.write(db,workspace);receipt
    }
    suspend fun saveDraftNoteCopy(draft:EditorDraft,title:String,subject:String,operationId:String,now:Long=System.currentTimeMillis()):EditorSaveReceipt=db.withTransaction {
        require(validId(operationId));draft.validate();val before=repository.snapshot();val name=title.trim();TextEdits.checkText(name)
        before.workspace.editorSaves.find {it.id==operationId}?.let {saved->require(saved.matches(draft) && saved.copyTitle==name && saved.copySubject==subject){"This copy save request changed"};return@withTransaction saved}
        val authored=NoteDrafts.decode(draft);require(before.subjects.any {it.id==subject}){"Choose an available subject"}
        val note=authored.copy(id=newId(),subjectId=subject,chapterId=authored.chapterId?.takeIf {id->before.chapters.any {it.id==id && it.subjectId==subject}},title=name,updatedAt=now)
        note.validate();save(note,now)
        val current=repository.snapshot();val receipt=EditorSaveReceipt(operationId,draft.id,draft.kind,draft.target,draft.parent,draft.text.revision,draft.text.digest,draft.sourceVersion,NoteDrafts.version(note),now,ContentRef(ContentKind.NOTE,note.id),name,subject)
        val workspace=current.workspace.copy(editorSaves=EditorSaves.merge(current.workspace.editorSaves,listOf(receipt)));Portability.validate(current.copy(workspace=workspace));WorkspaceStorage.write(db,workspace);receipt
    }
    suspend fun saveDraft(draft:EditorDraft,operationId:String,copy:EditorCopy?=null,now:Long=System.currentTimeMillis()):EditorSaveReceipt {
        copy?.validate(draft.kind)
        return when(draft.kind){
            EditorKind.NOTE->if(copy==null)saveDraftNote(draft,operationId,now) else saveDraftNoteCopy(draft,requireNotNull(copy.title),copy.parent.id,operationId,now)
            EditorKind.QA->saveDraftQa(draft,operationId,copy?.parent,now)
            EditorKind.QUESTION->saveDraftQuestion(draft,operationId,copy?.parent,now)
            EditorKind.CARD->saveDraftCard(draft,operationId,copy?.parent,now=now)
        }
    }
    suspend fun saveDraftQa(draft:EditorDraft,operationId:String,copyParent:ContentRef?=null,now:Long=System.currentTimeMillis()):EditorSaveReceipt=db.withTransaction {
        require(validId(operationId) && validTime(now));draft.validate();require(draft.kind==EditorKind.QA)
        copyParent?.let {it.validate();require(it.kind==ContentKind.QA_BANK)}
        val before=repository.snapshot()
        before.workspace.editorSaves.find {it.id==operationId}?.let {saved->
            require(saved.matches(draft) && saved.copyParent==copyParent && saved.copyTitle==null && saved.copySubject==null && (saved.created==draft.target)==(copyParent==null)){"This editor save request changed"}
            return@withTransaction saved
        }
        val target=if(copyParent==null)draft.target else ContentRef(ContentKind.QA_PROMPT,newId())
        val bank=if(copyParent==null)QaDrafts.prepare(before,draft) else QaDrafts.copy(before,draft,copyParent,target.id)
        save(bank,now)
        val current=repository.snapshot();val saved=bank.questions.single {it.id==target.id}
        val receipt=EditorSaveReceipt(operationId,draft.id,draft.kind,draft.target,draft.parent,draft.text.revision,draft.text.digest,draft.sourceVersion,QaDrafts.version(saved),now,target,copyParent=copyParent)
        val workspace=current.workspace.copy(editorSaves=EditorSaves.merge(current.workspace.editorSaves,listOf(receipt)))
        Portability.validate(current.copy(workspace=workspace));WorkspaceStorage.write(db,workspace);receipt
    }
    suspend fun saveDraftQuestion(draft:EditorDraft,operationId:String,copyParent:ContentRef?=null,now:Long=System.currentTimeMillis()):EditorSaveReceipt=db.withTransaction {
        require(validId(operationId) && validTime(now));draft.validate();require(draft.kind==EditorKind.QUESTION)
        copyParent?.let {it.validate();require(it.kind==ContentKind.QUIZ)}
        val before=repository.snapshot()
        before.workspace.editorSaves.find {it.id==operationId}?.let {saved->
            require(saved.matches(draft) && saved.copyParent==copyParent && saved.copyTitle==null && saved.copySubject==null && (saved.created==draft.target)==(copyParent==null)){"This editor save request changed"}
            return@withTransaction saved
        }
        val target=if(copyParent==null)draft.target else ContentRef(ContentKind.QUESTION,newId())
        val quiz=if(copyParent==null)QuestionEditorDrafts.prepare(before,draft) else QuestionEditorDrafts.copy(before,draft,copyParent,target.id)
        repository.save(quiz,now)
        val current=repository.snapshot();val saved=quiz.questions.single {it.id==target.id}
        val receipt=EditorSaveReceipt(operationId,draft.id,draft.kind,draft.target,draft.parent,draft.text.revision,draft.text.digest,draft.sourceVersion,QuestionEditorDrafts.version(saved),now,target,copyParent=copyParent)
        val workspace=current.workspace.copy(editorSaves=EditorSaves.merge(current.workspace.editorSaves,listOf(receipt)))
        Portability.validate(current.copy(workspace=workspace));WorkspaceStorage.write(db,workspace);receipt
    }
    suspend fun saveDraftCard(draft:EditorDraft,operationId:String,copyParent:ContentRef?=null,materialized:NativeCardSource?=null,now:Long=System.currentTimeMillis()):EditorSaveReceipt=db.withTransaction {
        require(validId(operationId) && validTime(now));draft.validate();require(draft.kind==EditorKind.CARD)
        copyParent?.let {it.validate();require(it.kind==ContentKind.DECK)}
        val before=repository.snapshot()
        before.workspace.editorSaves.find {it.id==operationId}?.let {saved->
            require(saved.matches(draft) && saved.copyParent==copyParent && saved.copyTitle==null && saved.copySubject==null){"This editor save request changed"}
            return@withTransaction saved
        }
        val plan=if(copyParent==null)CardEditorDrafts.prepare(before,draft,materialized) else CardEditorDrafts.copy(before,draft,copyParent,newId(),materialized)
        // Plan, schedules and receipt share this transaction. Reuse its coherent snapshot;
        // do not decode a large generated deck twice more through the generic save path.
        val next=before.copy(decks=replace(before.decks,plan.deck){it.id})
        val states=prepare(before,next,plan.deck.id,now,validateGraph=false)
        val receipt=EditorSaveReceipt(operationId,draft.id,draft.kind,draft.target,draft.parent,draft.text.revision,draft.text.digest,draft.sourceVersion,plan.savedVersion,now,plan.created,copyParent=copyParent)
        val workspace=next.workspace.copy(editorSaves=EditorSaves.merge(next.workspace.editorSaves,listOf(receipt)))
        val complete=next.copy(learningStates=before.learningStates.filter {it.sourceId!=plan.deck.id}+states,recallPolicies=RecallPolicies.reachable(next),workspace=workspace)
        Portability.validate(complete) // Validate the complete graph before the first write.
        dao.put(DeckRow(plan.deck.id,plan.deck.subjectId,PayloadStorage.encode(db,plan.deck)))
        writeStates(plan.deck.id,states);FeatureSettingsStorage.prune(db,complete)
        WorkspaceStorage.write(db,workspace);receipt
    }
    suspend fun duplicationPreview(ref:ContentRef):DuplicationPreview=db.withTransaction {
        val pack=repository.snapshot();val version=ContentDuplication.version(pack,ref)
        val title=when(ref.kind){ContentKind.QUIZ->pack.quizzes.single {it.id==ref.id}.title;ContentKind.DECK->pack.decks.single {it.id==ref.id}.title;ContentKind.NOTE->pack.notes.single {it.id==ref.id}.title;ContentKind.QA_BANK->pack.qaBanks.single {it.id==ref.id}.title;else->error("Choose a study collection")}
        DuplicationPreview(title,version,ref.kind==ContentKind.DECK && pack.decks.single {it.id==ref.id}.let {it.ankiArchiveId!=null || it.cards.any {card->card.ankiOrigin!=null}})
    }
    suspend fun duplicate(ref:ContentRef,title:String,expectedVersion:String,now:Long=System.currentTimeMillis(),operationId:String=newId()):DuplicationOutcome=db.withTransaction {
        val before=repository.snapshot();require(validId(operationId))
        before.workspace.copies.find {it.id==operationId}?.let {receipt->
            require(receipt.matches(ref,title,expectedVersion)){"This copy request changed. Start a new copy."}
            require(ContentDuplication.contains(before,receipt.created)){"This copy was already created and later removed. Start a new copy."}
            return@withTransaction DuplicationOutcome(receipt.created,true)
        }
        var first=true
        val plan=ContentDuplication.prepare(before,ref,title,expectedVersion,now){if(first){first=false;operationId}else newId()}
        plan.content.quizzes.forEach {repository.save(it,now)}
        plan.content.decks.forEach {save(it,now)};plan.content.notes.forEach {save(it,now)};plan.content.qaBanks.forEach {save(it,now)}
        val current=repository.snapshot()
        val receipt=DuplicationReceipt(operationId,ref,expectedVersion,title.trim(),plan.created,now)
        val next=current.workspace.copy(knowledge=current.workspace.knowledge.merge(plan.content.workspace.knowledge),copies=DuplicationReceipts.record(current.workspace.copies,receipt))
        Portability.validate(current.copy(workspace=next));WorkspaceStorage.write(db,next)
        DuplicationOutcome(plan.created,false)
    }
    suspend fun delete(kind: LearningKind, id: String) = db.withTransaction {
        val type=when(kind){LearningKind.FLASHCARD->ContentKind.DECK;LearningKind.QA->ContentKind.QA_BANK;LearningKind.NOTE,LearningKind.SHEET->ContentKind.NOTE}
        RecoveryStorage.deleteCurrent(db,repository,ContentRef(type,id))
    }
    suspend fun scheduleSource(sourceId: String, now: Long = System.currentTimeMillis()) = db.withTransaction {
        val pack = repository.snapshot()
        val items = LearningCatalog.items(pack.decks, pack.notes, pack.qaBanks).filter { it.sourceId == sourceId }
        require(items.isNotEmpty()) { "Add some content first" }
        items.forEach { item -> if (dao.getLearningState(item.itemId) == null) dao.put(LearningStateRow(item.itemId, item.sourceId, PayloadStorage.encode(db, LearningState(item.itemId, item.sourceId, item.kind, now)))) }
    }
    suspend fun rate(itemId: String, rating: Rating, response: String, scheduled: Boolean, expectedDue: Long?, actionId: String, preferences: Preferences, now: Long, zone: ZoneId = ZoneId.systemDefault(), expectedItem: LearningSnapshot? = null): LearningEvent = db.withTransaction {
        require(validId(actionId))
        dao.getLearningEvent(actionId)?.let { row -> return@withTransaction PayloadStorage.decode<LearningEvent>(db, row.payload).also { require(it.snapshot.itemId == itemId) } }
        val pack = repository.snapshot()
        val item = LearningCatalog.items(pack.decks, pack.notes, pack.qaBanks).find { it.itemId == itemId } ?: error("This study item no longer exists")
        require(expectedItem == null || ReviewContent.same(item, expectedItem)) { "This content changed. Reveal the current item again." }
        val subject = pack.subjects.find { it.id == item.subjectId } ?: error("Subject no longer exists")
        var next: LearningState? = null
        if (scheduled) {
            require(!subject.archived && LearningPlanner.enabled(item.kind, preferences)) { "Revision is paused for this content" }
            val state = dao.getLearningState(itemId)?.let { PayloadStorage.decode<LearningState>(db, it.payload) } ?: error("Add this content to revision first")
            val context = RecallContext.from(pack); val target = context.target(item, subject.archived)
            require(context.resolve(target, preferences).included) { "Revision is paused or excluded for this content" }
            val due = context.due(target, state.dueAt, state.lastReviewedAt, preferences, zone, state.intervalDays == 0 && state.lastReviewedAt != null)
            require(expectedDue == state.dueAt && due <= now) { "This review was already saved or is not due yet" }
            val count = LearningPlanner.reviewedToday(pack.learningEvents, now, zone) + RevisionPlanner.reviewedToday(pack.reviewLogs, now, zone)
            require(count < preferences.dailyReviewLimit) { "Daily revision limit reached" }
            next = LearningScheduler.rate(state, rating, now)
        }
        val nextDue = next?.let { state -> RecallContext.from(pack).let { context -> context.due(context.target(item), state.dueAt, state.lastReviewedAt, preferences, zone, rating == Rating.AGAIN) } }
        val event = LearningEvent(actionId, item, response, rating, now, nextDue, scheduled)
        event.validate()
        next?.let { dao.put(LearningStateRow(it.itemId, it.sourceId, PayloadStorage.encode(db, it))) }
        dao.put(LearningEventRow(event.id, PayloadStorage.encode(db, event))); event
    }
    suspend fun startSession(subjectId: String?, goal: String, minutes: Int, kind: SessionKind, now: Long): StudySession = db.withTransaction {
        dao.allStudySession().map { PayloadStorage.decode<StudySession>(db, it.payload) }.forEach { old ->
            val next = SessionEngine.tick(old, now); if (next != old) dao.put(StudySessionRow(next.id, PayloadStorage.encode(db, next)))
        }
        require(dao.allStudySession().none { PayloadStorage.decode<StudySession>(db, it.payload).finishedAt == null }) { "Finish or resume your existing timer first" }
        val subject = subjectId?.let { id -> db.dao().allSubjects().find { it.id == id && !it.archived } ?: error("Choose an active subject") }
        val session = StudySession(subjectId = subject?.id, subjectName = subject?.name ?: "General study", goal = goal.trim(), kind = kind, targetMinutes = minutes, startedAt = now)
        session.validate(); dao.put(StudySessionRow(session.id, PayloadStorage.encode(db, session))); session
    }
    suspend fun changeSession(id: String, now: Long, action: (StudySession) -> StudySession): StudySession = db.withTransaction {
        val old = dao.getStudySession(id)?.let { PayloadStorage.decode<StudySession>(db, it.payload) } ?: error("Session no longer exists")
        val next = action(SessionEngine.tick(old, now)); require(next.id == old.id); next.validate()
        if (next != old) dao.put(StudySessionRow(id, PayloadStorage.encode(db, next))); next
    }
    suspend fun sessions(): List<StudySession> = db.withTransaction { dao.allStudySession().map { PayloadStorage.decode<StudySession>(db, it.payload) } }
    suspend fun session(id: String): StudySession? = db.withTransaction { dao.getStudySession(id)?.let { PayloadStorage.decode<StudySession>(db, it.payload) } }

    /** Claims once before Android posting. Denied/quiet/disabled alerts are consumed, not replayed. */
    suspend fun consumeTimerCompletion(id: String, deadline: Long, preferences: Preferences, permission: Boolean, now: Long, zone: ZoneId = ZoneId.systemDefault()): StudySession? = db.withTransaction {
        val old = dao.getStudySession(id)?.let { PayloadStorage.decode<StudySession>(db, it.payload) } ?: return@withTransaction null
        val current = SessionEngine.tick(old, now)
        if (current.timerCompletedAt != deadline || current.completionHandled) return@withTransaction null
        val notify = TimerAlerts.shouldNotify(current, preferences, permission, now, zone)
        val saved = current.copy(completionHandled = true); saved.validate()
        dao.put(StudySessionRow(id, PayloadStorage.encode(db, saved)))
        if (notify) saved else null
    }
    suspend fun reflect(id: String, reflection: Reflection, now: Long) = changeSession(id, now) {
        require(it.finishedAt != null) { "Finish the timer first" }; reflection.validate(); it.copy(reflection = reflection)
    }
    suspend fun reflectAndPlan(id: String, reflection: Reflection, date: String, minutes: Int, now: Long) = db.withTransaction {
        require(reflection.nextStep.isNotBlank() && reflection.nextStep.length <= 500) { "Use a next step of 1–500 characters for a plan task" }
        val session = reflect(id, reflection, now)
        val taskId = java.util.UUID.nameUUIDFromBytes(("next-step:" + session.id).toByteArray(Charsets.UTF_8)).toString()
        updatePlan(date) { plan ->
            val old = plan.tasks.find { it.id == taskId }
            val task = PlanTask(taskId, reflection.nextStep.trim(), session.subjectId, session.subjectName, minutes, old?.done ?: false)
            plan.copy(tasks = plan.tasks.filter { it.id != taskId } + task)
        }
    }
    suspend fun save(plan: DailyPlan) = db.withTransaction { plan.validate(); dao.put(DailyPlanRow(plan.date, PayloadStorage.encode(db, plan))) }
    suspend fun updatePlan(date: String, transform: (DailyPlan) -> DailyPlan) = db.withTransaction {
        val old = dao.getDailyPlan(date)?.let { PayloadStorage.decode<DailyPlan>(db, it.payload) } ?: DailyPlan(date)
        val next = transform(old); require(next.date == date); next.validate(); dao.put(DailyPlanRow(date, PayloadStorage.encode(db, next)))
    }
}

data class DuplicationPreview(val title:String,val version:String,val flattenAnki:Boolean)

data class DuplicationOutcome(val created:ContentRef,val reused:Boolean)
