package com.studyapp.engine

import java.security.MessageDigest
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

/** Deliberately non-recursive: no StudyPack/workspace/trash nested inside a tombstone. */
@Serializable data class RecoveryContent(
    val subject:Subject,val units:List<Chapter> = emptyList(),val quizzes:List<Quiz> = emptyList(),
    val decks:List<Deck> = emptyList(),val notes:List<Note> = emptyList(),val qaBanks:List<QaBank> = emptyList(),
    val examinations:List<Examination> = emptyList(),val audioNotes:List<AudioNote> = emptyList(),
    val playlists:List<AudioPlaylist> = emptyList(),val documents:List<StudyDocument> = emptyList(),
) {
    fun asPack(archives:List<AnkiArchive> = emptyList(),attachments:List<StudyAttachment> = emptyList(),reviews:List<ReviewState> = emptyList(),states:List<LearningState> = emptyList(),policies:List<RecallPolicy> = emptyList()):StudyPack {
        val archiveIds=decks.mapNotNull {it.ankiArchiveId}.toSet()
        val needed=audioNotes.map {it.assetId}.toSet()+documents.map {it.assetId}+AudioCards.cues(StudyPack(decks=decks)).values.map {it.assetId}
        return StudyPack(subjects=listOf(subject),chapters=units,quizzes=quizzes,decks=decks,notes=notes,qaBanks=qaBanks,ankiArchives=archives.filter {it.id in archiveIds},reviews=reviews,learningStates=states,recallPolicies=policies,
            workspace=StudyWorkspace(examinations=examinations,attachments=attachments.filter {it.id in needed},audioNotes=audioNotes,audioPlaylists=playlists,documents=documents))
    }
    fun refs():Set<ContentRef> = ContentCatalog.refs(asPack())
    fun withoutProgress()=copy(audioNotes=audioNotes.map {it.copy(resumeMs=0)},documents=documents.map {it.copy(lastPage=0)},examinations=examinations.map {it.copy(topics=it.topics.map {t->t.copy(completedPercent=0)},milestones=it.milestones.map {m->m.copy(completed=false)})})
}
@Serializable data class RecoveryDetached(val ref:ContentRef,val afterVersion:String,val topicIds:Set<String> = emptySet())
@Serializable data class RecoveryPlaylistPatch(val before:AudioPlaylist,val afterVersion:String)
@Serializable data class RecoverySnapshot(
    val id:String,val root:ContentRef,val title:String,val deletedAt:Long,val content:RecoveryContent,
    val removed:Set<ContentRef>,val parent:ContentRef? = null,val position:Int = 0,
    val reviews:List<ReviewState> = emptyList(),val states:List<LearningState> = emptyList(),val policies:List<RecallPolicy> = emptyList(),
    val detached:List<RecoveryDetached> = emptyList(),val playlistPatches:List<RecoveryPlaylistPatch> = emptyList(),val version:Int=1,
) {
    fun definitionVersion():String=RecoveryDefinitions.hash(Portability.json.encodeToString(copy(id="version",deletedAt=0,content=content.withoutProgress(),reviews=emptyList(),states=emptyList(),policies=emptyList())))
    fun validate(archives:List<AnkiArchive>,attachments:List<StudyAttachment>) {
        require(version==1 && validId(id) && title.isNotBlank() && title.length<=500 && validTime(deletedAt));root.validate()
        val p=content.asPack(archives,attachments,reviews,states,policies);Portability.validate(p)
        val refs=content.refs();require(root in refs && root in removed && refs.containsAll(removed)){"Invalid recovery scope"}
        val children=root.kind in setOf(ContentKind.QUESTION,ContentKind.CARD,ContentKind.QA_PROMPT)
        require(if(children)parent!=null && parent in refs && position in 0..(if(root.kind==ContentKind.CARD)9999 else 1999) else parent==null && position==0)
        val q=content.quizzes;val d=content.decks;val n=content.notes;val b=content.qaBanks
        val counts=listOf(q.size,d.size,n.size,b.size,content.examinations.size,content.audioNotes.size,content.playlists.size,content.documents.size)
        fun only(slot:Int){require(counts.withIndex().all {it.index==slot || it.value==0}){"Unexpected recovery definitions"}}
        val expected=when(root.kind){
            ContentKind.SUBJECT->{require(content.subject.id==root.id);refs}
            ContentKind.UNIT->{require(content.units.single().id==root.id && counts.all {it==0});setOf(root)}
            ContentKind.QUIZ->{only(0);require(q.single().id==root.id);setOf(root)+q.single().questions.map {ContentRef(ContentKind.QUESTION,it.id)}}
            ContentKind.QUESTION->{only(0);require(parent==ContentRef(ContentKind.QUIZ,q.single().id) && q.single().questions.single().id==root.id);setOf(root)}
            ContentKind.DECK->{only(1);require(d.single().id==root.id);setOf(root)+d.single().cards.map {ContentRef(ContentKind.CARD,it.id)}}
            ContentKind.CARD->{only(1);require(parent==ContentRef(ContentKind.DECK,d.single().id) && d.single().cards.single().id==root.id);setOf(root)}
            ContentKind.NOTE->{only(2);require(n.single().id==root.id);setOf(root)}
            ContentKind.QA_BANK->{only(3);require(b.single().id==root.id);setOf(root)+b.single().questions.map {ContentRef(ContentKind.QA_PROMPT,it.id)}}
            ContentKind.QA_PROMPT->{only(3);require(parent==ContentRef(ContentKind.QA_BANK,b.single().id) && b.single().questions.single().id==root.id);setOf(root)}
            ContentKind.EXAM->{only(4);require(content.examinations.single().id==root.id);setOf(root)}
            ContentKind.AUDIO->{only(5);require(content.audioNotes.single().id==root.id);setOf(root)}
            ContentKind.PLAYLIST->{require(counts.withIndex().all {it.index in setOf(5,6) || it.value==0});require(content.playlists.single().id==root.id && content.audioNotes.map {it.id}.toSet()==content.playlists.single().trackIds.toSet());setOf(root)}
            ContentKind.DOCUMENT->{only(7);require(content.documents.single().id==root.id);setOf(root)}
        }
        if(root.kind !in setOf(ContentKind.SUBJECT,ContentKind.UNIT)) {
            val used=(q.mapNotNull {it.chapterId}+d.mapNotNull {it.chapterId}+n.mapNotNull {it.chapterId}+b.mapNotNull {it.chapterId}+content.audioNotes.mapNotNull {it.unitId}+content.playlists.mapNotNull {it.unitId}+content.documents.mapNotNull {it.unitId}+content.examinations.flatMap {it.topics}.mapNotNull {it.unitId}).toSet()
            require(content.units.map {it.id}.toSet()==used){"Recovery parents must match the captured definitions"}
        }
        require(removed==expected){"Recovery payload does not match the removed scope"}
        val learning=removed.filter {it.kind in setOf(ContentKind.CARD,ContentKind.NOTE,ContentKind.QA_PROMPT)}.map {it.id}.toSet()
        val questionIds=removed.filter {it.kind==ContentKind.QUESTION}.map {it.id}.toSet()
        require(states.all {it.itemId in learning} && reviews.all {it.questionId in questionIds})
        val scopes=removed.mapNotNull(RecoveryDefinitions::recallScope).toSet();require(policies.all {it.scope in scopes})
        require(detached.size<=50000 && detached.map {it.ref}.distinct().size==detached.size && (root.kind==ContentKind.UNIT || detached.isEmpty()))
        detached.forEach {it.ref.validate();require(validMediaId(it.afterVersion) && it.ref.kind in RecoveryDefinitions.collections && it.topicIds.size<=1000 && it.topicIds.all(::validId) && (it.topicIds.isEmpty() || it.ref.kind==ContentKind.EXAM))}
        require(playlistPatches.size<=2000 && playlistPatches.map {it.before.id}.distinct().size==playlistPatches.size && (root.kind==ContentKind.AUDIO || playlistPatches.isEmpty()))
        playlistPatches.forEach {patch->require(validMediaId(patch.afterVersion) && patch.before.subjectId==content.subject.id && root.id in patch.before.trackIds);validateLocation(patch.before.id,patch.before.subjectId,patch.before.unitId,patch.before.title);require(patch.before.trackIds.size<=10000 && patch.before.trackIds.distinct().size==patch.before.trackIds.size && patch.before.trackIds.all(::validId))}
    }
}
object RecoveryDefinitions {
    val collections=setOf(ContentKind.QUIZ,ContentKind.DECK,ContentKind.NOTE,ContentKind.QA_BANK,ContentKind.DOCUMENT,ContentKind.AUDIO,ContentKind.PLAYLIST,ContentKind.EXAM)
    fun hash(text:String)=MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it)}
    fun recallScope(ref:ContentRef):RecallScope?=when(ref.kind){
        ContentKind.SUBJECT->RecallScope(RecallScopeKind.SUBJECT,ref.id);ContentKind.UNIT->RecallScope(RecallScopeKind.UNIT,ref.id)
        ContentKind.QUIZ->RecallScope(RecallScopeKind.QUIZ,ref.id);ContentKind.QUESTION->RecallScope(RecallScopeKind.QUESTION,ref.id)
        ContentKind.DECK->RecallScope(RecallScopeKind.DECK,ref.id);ContentKind.CARD->RecallScope(RecallScopeKind.CARD,ref.id)
        ContentKind.NOTE->RecallScope(RecallScopeKind.NOTE,ref.id);ContentKind.QA_BANK->RecallScope(RecallScopeKind.QA_BANK,ref.id);ContentKind.QA_PROMPT->RecallScope(RecallScopeKind.QA_ITEM,ref.id)
        else->null
    }
    fun version(pack:StudyPack,ref:ContentRef):String? {
        val encoded=when(ref.kind){
            ContentKind.QUIZ->pack.quizzes.find {it.id==ref.id}?.let {Portability.json.encodeToString(it)}
            ContentKind.DECK->pack.decks.find {it.id==ref.id}?.let {Portability.json.encodeToString(it)}
            ContentKind.NOTE->pack.notes.find {it.id==ref.id}?.let {Portability.json.encodeToString(it)}
            ContentKind.QA_BANK->pack.qaBanks.find {it.id==ref.id}?.let {Portability.json.encodeToString(it)}
            ContentKind.AUDIO->pack.workspace.audioNotes.find {it.id==ref.id}?.let {Portability.json.encodeToString(it.copy(resumeMs=0))}
            ContentKind.DOCUMENT->pack.workspace.documents.find {it.id==ref.id}?.let {Portability.json.encodeToString(it.copy(lastPage=0))}
            ContentKind.PLAYLIST->pack.workspace.audioPlaylists.find {it.id==ref.id}?.let {Portability.json.encodeToString(it)}
            ContentKind.EXAM->pack.workspace.examinations.find {it.id==ref.id}?.let {Portability.json.encodeToString(it.copy(topics=it.topics.map {t->t.copy(completedPercent=0)},milestones=it.milestones.map {m->m.copy(completed=false)}))}
            else->null
        }
        return encoded?.let(::hash)
    }
    fun detachUnit(pack:StudyPack,id:String):StudyPack {
        val next=pack.copy(chapters=pack.chapters.filterNot {it.id==id},quizzes=pack.quizzes.map {if(it.chapterId==id)it.copy(chapterId=null) else it},decks=pack.decks.map {if(it.chapterId==id)it.copy(chapterId=null) else it},notes=pack.notes.map {if(it.chapterId==id)it.copy(chapterId=null) else it},qaBanks=pack.qaBanks.map {if(it.chapterId==id)it.copy(chapterId=null) else it},workspace=pack.workspace.detachUnit(id))
        return next.copy(recallPolicies=RecallPolicies.reachable(next))
    }
}
object RecoverySnapshots {
    fun capture(pack:StudyPack,root:ContentRef,at:Long,id:String=newId()):RecoverySnapshot=captureImpl(pack,root,at,id,true)
    internal fun forPermanent(pack:StudyPack,root:ContentRef,at:Long,id:String):RecoverySnapshot=captureImpl(pack,root,at,id,false)
    private fun captureImpl(pack:StudyPack,root:ContentRef,at:Long,id:String,validateResult:Boolean):RecoverySnapshot {
        Portability.validate(pack);root.validate();require(validId(id) && validTime(at))
        var sid="";var title="";var parent:ContentRef?=null;var position=0
        var q=emptyList<Quiz>();var d=emptyList<Deck>();var n=emptyList<Note>();var b=emptyList<QaBank>();var exams=emptyList<Examination>();var audio=emptyList<AudioNote>();var playlists=emptyList<AudioPlaylist>();var docs=emptyList<StudyDocument>()
        var removed:Set<ContentRef> = setOf(root);var detached=emptyList<RecoveryDetached>();var patches=emptyList<RecoveryPlaylistPatch>()
        fun <T> found(item:T?)=requireNotNull(item){"This content is unavailable"}
        when(root.kind){
            ContentKind.SUBJECT->{val subject=found(pack.subjects.find {it.id==root.id});sid=subject.id;title=subject.name;q=pack.quizzes.filter {it.subjectId==sid};d=pack.decks.filter {it.subjectId==sid};n=pack.notes.filter {it.subjectId==sid};b=pack.qaBanks.filter {it.subjectId==sid};exams=pack.workspace.examinations.filter {it.subjectId==sid};audio=pack.workspace.audioNotes.filter {it.subjectId==sid};playlists=pack.workspace.audioPlaylists.filter {it.subjectId==sid};docs=pack.workspace.documents.filter {it.subjectId==sid}}
            ContentKind.UNIT->{val unit=found(pack.chapters.find {it.id==root.id});sid=unit.subjectId;title=unit.name
                val after=RecoveryDefinitions.detachUnit(pack,root.id)
                val refs=pack.quizzes.filter {it.chapterId==root.id}.map {ContentRef(ContentKind.QUIZ,it.id)}+pack.decks.filter {it.chapterId==root.id}.map {ContentRef(ContentKind.DECK,it.id)}+pack.notes.filter {it.chapterId==root.id}.map {ContentRef(ContentKind.NOTE,it.id)}+pack.qaBanks.filter {it.chapterId==root.id}.map {ContentRef(ContentKind.QA_BANK,it.id)}+pack.workspace.documents.filter {it.unitId==root.id}.map {ContentRef(ContentKind.DOCUMENT,it.id)}+pack.workspace.audioNotes.filter {it.unitId==root.id}.map {ContentRef(ContentKind.AUDIO,it.id)}+pack.workspace.audioPlaylists.filter {it.unitId==root.id}.map {ContentRef(ContentKind.PLAYLIST,it.id)}+pack.workspace.examinations.filter {it.topics.any {t->t.unitId==root.id}}.map {ContentRef(ContentKind.EXAM,it.id)}
                detached=refs.map {ref->RecoveryDetached(ref,found(RecoveryDefinitions.version(after,ref)),if(ref.kind==ContentKind.EXAM)pack.workspace.examinations.single {it.id==ref.id}.topics.filter {it.unitId==root.id}.map {it.id}.toSet() else emptySet())}.sortedBy {it.ref.key}
            }
            ContentKind.QUIZ->{val v=found(pack.quizzes.find {it.id==root.id});q=listOf(v);sid=v.subjectId;title=v.title;removed+=v.questions.map {ContentRef(ContentKind.QUESTION,it.id)}}
            ContentKind.QUESTION->{val v=found(pack.quizzes.find {it.questions.any {c->c.id==root.id}});val child=v.questions.single {it.id==root.id};q=listOf(v.copy(questions=listOf(child)));sid=v.subjectId;position=v.questions.indexOf(child);parent=ContentRef(ContentKind.QUIZ,v.id);title="${v.title} · Question ${position+1}"}
            ContentKind.DECK->{val v=found(pack.decks.find {it.id==root.id});d=listOf(v);sid=v.subjectId;title=v.title;removed+=v.cards.map {ContentRef(ContentKind.CARD,it.id)}}
            ContentKind.CARD->{val v=found(pack.decks.find {it.cards.any {c->c.id==root.id}});val child=v.cards.single {it.id==root.id};d=listOf(v.copy(cards=listOf(child)));sid=v.subjectId;position=v.cards.indexOf(child);parent=ContentRef(ContentKind.DECK,v.id);title="${v.title} · Card ${position+1}"}
            ContentKind.NOTE->{val v=found(pack.notes.find {it.id==root.id});n=listOf(v);sid=v.subjectId;title=v.title}
            ContentKind.QA_BANK->{val v=found(pack.qaBanks.find {it.id==root.id});b=listOf(v);sid=v.subjectId;title=v.title;removed+=v.questions.map {ContentRef(ContentKind.QA_PROMPT,it.id)}}
            ContentKind.QA_PROMPT->{val v=found(pack.qaBanks.find {it.questions.any {c->c.id==root.id}});val child=v.questions.single {it.id==root.id};b=listOf(v.copy(questions=listOf(child)));sid=v.subjectId;position=v.questions.indexOf(child);parent=ContentRef(ContentKind.QA_BANK,v.id);title="${v.title} · Prompt ${position+1}"}
            ContentKind.EXAM->{val v=found(pack.workspace.examinations.find {it.id==root.id});exams=listOf(v);sid=v.subjectId;title=v.title}
            ContentKind.AUDIO->{val v=found(pack.workspace.audioNotes.find {it.id==root.id});audio=listOf(v);sid=v.subjectId;title=v.title
                patches=pack.workspace.audioPlaylists.filter {root.id in it.trackIds}.map {before->RecoveryPlaylistPatch(before,RecoveryDefinitions.hash(Portability.json.encodeToString(before.copy(trackIds=before.trackIds-root.id))))}
            }
            ContentKind.PLAYLIST->{val v=found(pack.workspace.audioPlaylists.find {it.id==root.id});playlists=listOf(v);sid=v.subjectId;title=v.title;audio=pack.workspace.audioNotes.filter {it.id in v.trackIds}.map {it.copy(bookmarks=emptyList(),resumeMs=0,note="")}}
            ContentKind.DOCUMENT->{val v=found(pack.workspace.documents.find {it.id==root.id});docs=listOf(v);sid=v.subjectId;title=v.title}
        }
        val unitIds=(q.mapNotNull {it.chapterId}+d.mapNotNull {it.chapterId}+n.mapNotNull {it.chapterId}+b.mapNotNull {it.chapterId}+audio.mapNotNull {it.unitId}+playlists.mapNotNull {it.unitId}+docs.mapNotNull {it.unitId}+exams.flatMap {it.topics}.mapNotNull {it.unitId}+if(root.kind==ContentKind.UNIT)listOf(root.id) else emptyList()).toSet()
        val units=pack.chapters.filter {it.subjectId==sid && (root.kind==ContentKind.SUBJECT || it.id in unitIds)}.sortedBy {it.id}
        val data=RecoveryContent(found(pack.subjects.find {it.id==sid}),units,q.sortedBy {it.id},d.sortedBy {it.id},n.sortedBy {it.id},b.sortedBy {it.id},exams.sortedBy {it.id},audio.sortedBy {it.id},playlists.sortedBy {it.id},docs.sortedBy {it.id})
        if(root.kind==ContentKind.SUBJECT)removed=data.refs()
        val questions=removed.filter {it.kind==ContentKind.QUESTION}.map {it.id}.toSet();val learning=removed.filter {it.kind in setOf(ContentKind.CARD,ContentKind.NOTE,ContentKind.QA_PROMPT)}.map {it.id}.toSet();val scopes=removed.mapNotNull(RecoveryDefinitions::recallScope).toSet()
        return RecoverySnapshot(id,root,title,at,data,removed,parent,position,pack.reviews.filter {it.questionId in questions},pack.learningStates.filter {it.itemId in learning},pack.recallPolicies.filter {it.scope in scopes},detached,patches).also {if(validateResult)it.validate(pack.ankiArchives,pack.workspace.attachments)}
    }
}
