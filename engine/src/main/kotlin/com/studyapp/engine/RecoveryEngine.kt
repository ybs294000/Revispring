package com.studyapp.engine

import kotlinx.serialization.Serializable

@Serializable enum class RecoveryAction { RESTORE, PURGE, DELETE }
@Serializable data class RecoveryEvent(val id:String,val snapshotId:String,val root:ContentRef,val action:RecoveryAction,val at:Long,val reattached:Int=0,val skipped:Int=0,val recreated:Int=0) {
    fun validate(){require(validId(id) && validId(snapshotId) && validTime(at) && reattached in 0..50000 && skipped in 0..50000 && recreated in 0..50000);root.validate()}
}
data class RecoveryResult(val pack:StudyPack,val event:RecoveryEvent?,val reused:Boolean=false)
object RecoveryState {
    const val LIMIT=100
    fun validate(pack:StudyPack){
        val records=pack.workspace.trash;require(records.size<=LIMIT && records.map {it.id}.distinct().size==records.size){"Trash holds at most 100 snapshots. Empty selected items before deleting more."}
        records.forEach {it.validate(pack.ankiArchives,pack.workspace.attachments)}
        val events=pack.workspace.recoveryEvents;require(events.size<=1000 && events.map {it.id}.distinct().size==events.size);events.forEach {it.validate()}
    }
    fun merge(left:List<RecoverySnapshot>,right:List<RecoverySnapshot>):List<RecoverySnapshot>{
        val result=left.associateBy {it.id}.toMutableMap();right.forEach {require(result[it.id]==null || result[it.id]==it){"Conflicting trash snapshot"};result[it.id]=it}
        return result.values.toList().also {require(it.size<=LIMIT){"Combined trash exceeds 100 snapshots"}}
    }
    fun mergeEvents(left:List<RecoveryEvent>,right:List<RecoveryEvent>):List<RecoveryEvent>{
        val result=left.associateBy {it.id}.toMutableMap();right.forEach {it.validate();require(result[it.id]==null || result[it.id]==it){"Conflicting recovery operation"};result[it.id]=it};return result.values.toList().takeLast(1000)
    }
}
object RecoveryEngine {
    fun delete(pack:StudyPack,root:ContentRef,expectedVersion:String,now:Long,operationId:String=newId()):RecoveryResult {
        Portability.validate(pack);require(validMediaId(expectedVersion) && validTime(now) && validId(operationId))
        pack.workspace.trash.find {it.id==operationId}?.let {require(it.root==root && it.definitionVersion()==expectedVersion){"This delete request changed"};return RecoveryResult(pack,null,true)}
        require(pack.workspace.trash.size<RecoveryState.LIMIT){"Trash is full. Permanently remove selected snapshots before deleting more."}
        val snapshot=RecoverySnapshots.capture(pack,root,now,operationId);require(snapshot.definitionVersion()==expectedVersion){"This content changed. Review the delete request again."}
        var next=remove(pack,snapshot)
        next=next.copy(workspace=next.workspace.copy(trash=next.workspace.trash+snapshot))
        Portability.encode(next) // Never make a previously portable library exceed its backup budget.
        return RecoveryResult(next,null)
    }
    /** Explicit bypass of retained Trash, bound to the reviewed definition and a durable operation. */
    fun deletePermanently(pack:StudyPack,root:ContentRef,expectedVersion:String,now:Long,operationId:String):RecoveryResult {
        Portability.validate(pack);root.validate();require(validMediaId(expectedVersion) && validTime(now) && validId(operationId))
        replay(pack,operationId,expectedVersion,RecoveryAction.DELETE)?.let {require(it.event!!.root==root){"This permanent-delete request changed"};return it}
        val selected=RecoverySnapshots.forPermanent(pack,root,now,expectedVersion)
        require(selected.definitionVersion()==expectedVersion){"This content changed. Review the delete request again."}
        var next=remove(pack,selected)
        // snapshotId names the transient, definition-hashed snapshot; no retained Trash is created.
        val event=RecoveryEvent(operationId,expectedVersion,root,RecoveryAction.DELETE,now)
        next=next.copy(workspace=next.workspace.copy(recoveryEvents=RecoveryState.mergeEvents(next.workspace.recoveryEvents,listOf(event))))
        Portability.validate(next)
        return RecoveryResult(next,event)
    }
    fun deletionOptions(pack:StudyPack,root:ContentRef,now:Long):RecoveryDeletePreview {
        val selected=RecoverySnapshots.forPermanent(pack,root,now,"preview")
        val version=selected.definitionVersion()
        val available=if(pack.workspace.trash.size>=RecoveryState.LIMIT)false else try{delete(pack,root,version,now);true}catch(_:IllegalArgumentException){false}
        val reason=if(available)null else if(pack.workspace.trash.size>=RecoveryState.LIMIT)"Trash is full." else "This selection does not fit in portable Trash."
        val export=when(root.kind){
            ContentKind.SUBJECT->BundleSelection(subjectIds=setOf(root.id))
            ContentKind.UNIT->BundleSelection(chapterIds=setOf(root.id))
            ContentKind.QUESTION,ContentKind.CARD,ContentKind.QA_PROMPT->BundleSelection(collectionIds=setOf(requireNotNull(selected.parent).id))
            else->BundleSelection(collectionIds=setOf(root.id))
        }
        return RecoveryDeletePreview(selected.title,selected.removed.size,version,available,reason,export,root.kind in setOf(ContentKind.QUESTION,ContentKind.CARD,ContentKind.QA_PROMPT))
    }
    private fun remove(p:StudyPack,s:RecoverySnapshot):StudyPack {
        val root=s.root;var next=when(root.kind){
            ContentKind.SUBJECT->p.copy(subjects=p.subjects.filterNot {it.id==root.id},chapters=p.chapters.filterNot {it.subjectId==root.id},quizzes=p.quizzes.filterNot {it.subjectId==root.id},decks=p.decks.filterNot {it.subjectId==root.id},notes=p.notes.filterNot {it.subjectId==root.id},qaBanks=p.qaBanks.filterNot {it.subjectId==root.id},workspace=p.workspace.withoutSubject(root.id))
            ContentKind.UNIT->RecoveryDefinitions.detachUnit(p,root.id)
            ContentKind.QUIZ->p.copy(quizzes=p.quizzes.filterNot {it.id==root.id})
            ContentKind.QUESTION->p.copy(quizzes=p.quizzes.map {it.copy(questions=it.questions.filterNot {q->q.id==root.id})})
            ContentKind.DECK->p.copy(decks=p.decks.filterNot {it.id==root.id})
            ContentKind.CARD->p.copy(decks=p.decks.map {it.copy(cards=it.cards.filterNot {c->c.id==root.id})})
            ContentKind.NOTE->p.copy(notes=p.notes.filterNot {it.id==root.id})
            ContentKind.QA_BANK->p.copy(qaBanks=p.qaBanks.filterNot {it.id==root.id})
            ContentKind.QA_PROMPT->p.copy(qaBanks=p.qaBanks.map {it.copy(questions=it.questions.filterNot {q->q.id==root.id})})
            ContentKind.DOCUMENT->p.copy(workspace=p.workspace.copy(documents=p.workspace.documents.filterNot {it.id==root.id}))
            ContentKind.EXAM->p.copy(workspace=p.workspace.copy(examinations=p.workspace.examinations.filterNot {it.id==root.id}))
            ContentKind.PLAYLIST->p.copy(workspace=p.workspace.copy(audioPlaylists=p.workspace.audioPlaylists.filterNot {it.id==root.id}))
            ContentKind.AUDIO->p.copy(workspace=p.workspace.copy(audioNotes=p.workspace.audioNotes.filterNot {it.id==root.id},audioPlaylists=p.workspace.audioPlaylists.map {it.copy(trackIds=it.trackIds-root.id)}))
        }
        val questions=s.removed.filter {it.kind==ContentKind.QUESTION}.map {it.id}.toSet()
        val items=s.removed.filter {it.kind in setOf(ContentKind.CARD,ContentKind.NOTE,ContentKind.QA_PROMPT)}.map {it.id}.toSet()
        next=next.copy(reviews=next.reviews.filterNot {it.questionId in questions},learningStates=next.learningStates.filterNot {it.itemId in items})
        return next.copy(recallPolicies=RecallPolicies.reachable(next))
    }
    fun restore(pack:StudyPack,snapshotId:String,now:Long,operationId:String=newId(),recreateParents:Boolean=false):RecoveryResult {
        Portability.validate(pack);require(validId(operationId) && validTime(now))
        replay(pack,operationId,snapshotId,RecoveryAction.RESTORE)?.let {return it}
        val s=requireNotNull(pack.workspace.trash.find {it.id==snapshotId}){"This trash snapshot is unavailable"}
        val live=ContentCatalog.refs(pack)
        require(s.removed.none {it in live}){"Saved identities are already in use. Newer content was not replaced."}
        var next=pack.copy(workspace=pack.workspace.copy(trash=pack.workspace.trash.filterNot {it.id==snapshotId}))
        var recreated=0;var reattached=0;var skipped=0
        fun dependency(ref:ContentRef):Nothing {
            val entry=next.workspace.trash.find {ref in it.removed}
            throw IllegalArgumentException(entry?.let {"Restore ${it.title} from Trash first."} ?: "A required ${ref.kind.label.lowercase()} is missing. Explicitly allow recreating missing parents.")
        }
        fun subject(){if(next.subjects.none {it.id==s.content.subject.id}){
            if(s.root.kind!=ContentKind.SUBJECT && (!recreateParents || next.workspace.trash.any {ContentRef(ContentKind.SUBJECT,s.content.subject.id) in it.removed}))dependency(ContentRef(ContentKind.SUBJECT,s.content.subject.id))
            next=next.copy(subjects=next.subjects+s.content.subject);if(s.root.kind!=ContentKind.SUBJECT)recreated++
        }}
        fun unit(value:Chapter,primary:Boolean=false){
            val current=next.chapters.find {it.id==value.id}
            if(current!=null){require(current.subjectId==value.subjectId){"The original chapter belongs to another subject. No folders were replaced."};return}
            if(!primary && (!recreateParents || next.workspace.trash.any {ContentRef(ContentKind.UNIT,value.id) in it.removed}))dependency(ContentRef(ContentKind.UNIT,value.id))
            next=next.copy(chapters=next.chapters+value);if(!primary)recreated++
        }
        val child=s.root.kind in setOf(ContentKind.QUESTION,ContentKind.CARD,ContentKind.QA_PROMPT)
        val parentPresent=s.parent?.let {it in live}==true
        if(!child || !parentPresent){
            if(child){val parent=requireNotNull(s.parent);if(!recreateParents || next.workspace.trash.any {parent in it.removed})dependency(parent)}
            subject();s.content.units.forEach {unit(it,s.root.kind==ContentKind.SUBJECT || s.root.kind==ContentKind.UNIT)}
            if(child){when(s.root.kind){
                ContentKind.QUESTION->next=next.copy(quizzes=next.quizzes+s.content.quizzes.single().copy(questions=emptyList()))
                ContentKind.CARD->next=next.copy(decks=next.decks+s.content.decks.single().copy(cards=emptyList()))
                ContentKind.QA_PROMPT->next=next.copy(qaBanks=next.qaBanks+s.content.qaBanks.single().copy(questions=emptyList()))
                else->error("Unexpected child")
            };recreated++}
        }
        fun <T> insert(values:List<T>,value:T):List<T> = values.toMutableList().also {it.add(s.position.coerceAtMost(it.size),value)}
        when(s.root.kind){
            ContentKind.SUBJECT->{next=next.copy(quizzes=next.quizzes+s.content.quizzes,decks=next.decks+s.content.decks,notes=next.notes+s.content.notes,qaBanks=next.qaBanks+s.content.qaBanks,workspace=next.workspace.copy(examinations=next.workspace.examinations+s.content.examinations,audioNotes=next.workspace.audioNotes+s.content.audioNotes,audioPlaylists=next.workspace.audioPlaylists+s.content.playlists,documents=next.workspace.documents+s.content.documents))}
            ContentKind.UNIT->{for(item in s.detached){
                if(RecoveryDefinitions.version(next,item.ref)!=item.afterVersion){skipped++;continue}
                next=attach(next,item,s.root.id);reattached++
            }}
            ContentKind.QUIZ->next=next.copy(quizzes=next.quizzes+s.content.quizzes)
            ContentKind.DECK->next=next.copy(decks=next.decks+s.content.decks)
            ContentKind.NOTE->next=next.copy(notes=next.notes+s.content.notes)
            ContentKind.QA_BANK->next=next.copy(qaBanks=next.qaBanks+s.content.qaBanks)
            ContentKind.DOCUMENT->next=next.copy(workspace=next.workspace.copy(documents=next.workspace.documents+s.content.documents))
            ContentKind.EXAM->next=next.copy(workspace=next.workspace.copy(examinations=next.workspace.examinations+s.content.examinations))
            ContentKind.AUDIO->{next=next.copy(workspace=next.workspace.copy(audioNotes=next.workspace.audioNotes+s.content.audioNotes))
                for(patch in s.playlistPatches){val ref=ContentRef(ContentKind.PLAYLIST,patch.before.id)
                    if(RecoveryDefinitions.version(next,ref)==patch.afterVersion && patch.before.trackIds.all {id->next.workspace.audioNotes.any {it.id==id}}){next=next.copy(workspace=next.workspace.copy(audioPlaylists=next.workspace.audioPlaylists.map {if(it.id==ref.id)it.copy(trackIds=patch.before.trackIds) else it}));reattached++}else skipped++
                }
            }
            ContentKind.PLAYLIST->{
                for(track in s.content.audioNotes)if(next.workspace.audioNotes.none {it.id==track.id}){
                    if(!recreateParents || next.workspace.trash.any {ContentRef(ContentKind.AUDIO,track.id) in it.removed})dependency(ContentRef(ContentKind.AUDIO,track.id))
                    next=next.copy(workspace=next.workspace.copy(audioNotes=next.workspace.audioNotes+track));recreated++
                }
                next=next.copy(workspace=next.workspace.copy(audioPlaylists=next.workspace.audioPlaylists+s.content.playlists))
            }
            ContentKind.QUESTION->{val original=s.content.quizzes.single();val current=next.quizzes.single {it.id==s.parent!!.id};next=next.copy(quizzes=next.quizzes.map {if(it.id==current.id)it.copy(questions=insert(it.questions,original.questions.single())) else it})}
            ContentKind.CARD->{val original=s.content.decks.single();val card=original.cards.single();val current=next.decks.single {it.id==s.parent!!.id}
                card.native?.let {source->val group=current.cards.mapNotNull {it.native}.filter {it.groupId==source.groupId};require(group.all {it.copy(variant=1)==source.copy(variant=1)}){"The native group changed. Its newer authoring source was not overwritten."}}
                require(card.ankiOrigin==null || current.ankiArchiveId==original.ankiArchiveId){"The parent Anki source changed. Original provenance was not reassigned."}
                next=next.copy(decks=next.decks.map {if(it.id==current.id)it.copy(cards=insert(it.cards,card)) else it})
            }
            ContentKind.QA_PROMPT->{val original=s.content.qaBanks.single();val current=next.qaBanks.single {it.id==s.parent!!.id};next=next.copy(qaBanks=next.qaBanks.map {if(it.id==current.id)it.copy(questions=insert(it.questions,original.questions.single())) else it})}
        }
        next=next.copy(reviews=next.reviews+s.reviews,learningStates=next.learningStates+s.states,recallPolicies=next.recallPolicies+s.policies)
        val event=RecoveryEvent(operationId,s.id,s.root,RecoveryAction.RESTORE,now,reattached,skipped,recreated)
        next=next.copy(workspace=next.workspace.copy(recoveryEvents=RecoveryState.mergeEvents(next.workspace.recoveryEvents,listOf(event))))
        Portability.validate(next)
        return RecoveryResult(next,event)
    }
    fun purge(pack:StudyPack,snapshotId:String,now:Long,operationId:String=newId()):RecoveryResult {
        Portability.validate(pack);require(validTime(now) && validId(operationId));replay(pack,operationId,snapshotId,RecoveryAction.PURGE)?.let {return it}
        val snapshot=requireNotNull(pack.workspace.trash.find {it.id==snapshotId}){"This trash snapshot is unavailable"}
        val event=RecoveryEvent(operationId,snapshotId,snapshot.root,RecoveryAction.PURGE,now)
        val next=pack.copy(workspace=pack.workspace.copy(trash=pack.workspace.trash.filterNot {it.id==snapshotId},recoveryEvents=RecoveryState.mergeEvents(pack.workspace.recoveryEvents,listOf(event))))
        Portability.validate(next);return RecoveryResult(next,event)
    }
    private fun replay(pack:StudyPack,id:String,snapshot:String,action:RecoveryAction):RecoveryResult?=pack.workspace.recoveryEvents.find {it.id==id}?.let {require(it.snapshotId==snapshot && it.action==action){"This recovery request changed"};RecoveryResult(pack,it,true)}
    private fun attach(p:StudyPack,item:RecoveryDetached,unit:String):StudyPack=when(item.ref.kind){
        ContentKind.QUIZ->p.copy(quizzes=p.quizzes.map {if(it.id==item.ref.id)it.copy(chapterId=unit) else it})
        ContentKind.DECK->p.copy(decks=p.decks.map {if(it.id==item.ref.id)it.copy(chapterId=unit) else it})
        ContentKind.NOTE->p.copy(notes=p.notes.map {if(it.id==item.ref.id)it.copy(chapterId=unit) else it})
        ContentKind.QA_BANK->p.copy(qaBanks=p.qaBanks.map {if(it.id==item.ref.id)it.copy(chapterId=unit) else it})
        ContentKind.DOCUMENT->p.copy(workspace=p.workspace.copy(documents=p.workspace.documents.map {if(it.id==item.ref.id)it.copy(unitId=unit) else it}))
        ContentKind.AUDIO->p.copy(workspace=p.workspace.copy(audioNotes=p.workspace.audioNotes.map {if(it.id==item.ref.id)it.copy(unitId=unit) else it}))
        ContentKind.PLAYLIST->p.copy(workspace=p.workspace.copy(audioPlaylists=p.workspace.audioPlaylists.map {if(it.id==item.ref.id)it.copy(unitId=unit) else it}))
        ContentKind.EXAM->p.copy(workspace=p.workspace.copy(examinations=p.workspace.examinations.map {if(it.id==item.ref.id)it.copy(topics=it.topics.map {topic->if(topic.id in item.topicIds)topic.copy(unitId=unit) else topic}) else it}))
        else->error("Invalid detached content")
    }
}

data class RecoveryDeletePreview(val title:String,val count:Int,val version:String,val trashAvailable:Boolean,val reason:String?,val export:BundleSelection,val exportIncludesParent:Boolean)
