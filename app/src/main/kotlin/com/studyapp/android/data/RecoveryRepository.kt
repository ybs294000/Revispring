package com.studyapp.android.data

import androidx.room.withTransaction
import com.studyapp.engine.*
import javax.inject.Inject
import javax.inject.Singleton

/** All definitions, schedules and recovery receipts commit in the same Room transaction. */
@Singleton class RecoveryRepository @Inject constructor(private val db:StudyDatabase,private val repository:StudyRepository) {
    suspend fun preview(ref:ContentRef)=db.withTransaction {RecoverySnapshots.capture(repository.snapshot(),ref,System.currentTimeMillis())}
    suspend fun options(ref:ContentRef)=db.withTransaction {RecoveryEngine.deletionOptions(repository.snapshot(),ref,System.currentTimeMillis())}
    suspend fun deletePermanently(ref:ContentRef,expectedVersion:String,operationId:String,now:Long=System.currentTimeMillis())=db.withTransaction {
        val before=repository.snapshot();val result=RecoveryEngine.deletePermanently(before,ref,expectedVersion,now,operationId)
        if(!result.reused)RecoveryStorage.apply(db,before,result.pack)
        result
    }
    suspend fun delete(ref:ContentRef,expectedVersion:String,operationId:String,now:Long=System.currentTimeMillis())=db.withTransaction {
        val before=repository.snapshot();val result=RecoveryEngine.delete(before,ref,expectedVersion,now,operationId)
        if(!result.reused)RecoveryStorage.apply(db,before,result.pack)
        result
    }
    suspend fun restore(snapshot:String,operationId:String,recreateParents:Boolean=false,now:Long=System.currentTimeMillis())=db.withTransaction {
        val before=repository.snapshot();val result=RecoveryEngine.restore(before,snapshot,now,operationId,recreateParents)
        if(!result.reused)RecoveryStorage.apply(db,before,result.pack)
        result
    }
    suspend fun purge(snapshot:String,operationId:String,now:Long=System.currentTimeMillis())=db.withTransaction {
        val before=repository.snapshot();val result=RecoveryEngine.purge(before,snapshot,now,operationId)
        if(!result.reused)RecoveryStorage.apply(db,before,result.pack)
        result
    }
}
internal object RecoveryStorage {
    suspend fun deleteCurrent(db:StudyDatabase,repository:StudyRepository,ref:ContentRef){
        val before=repository.snapshot();if(ref !in ContentCatalog.refs(before))return
        val at=System.currentTimeMillis();val id=newId();val snapshot=RecoverySnapshots.capture(before,ref,at,id)
        apply(db,before,RecoveryEngine.delete(before,ref,snapshot.definitionVersion(),at,id).pack)
    }
    /** Caller holds withTransaction. History, media, presets and reminder claims stay untouched. */
    suspend fun apply(db:StudyDatabase,before:StudyPack,after:StudyPack){
        Portability.validate(after)
        val d=db.dao();val c=db.contentDao();val f=db.featureSettingsDao()
        suspend fun <T> diff(old:List<T>,next:List<T>,id:(T)->String,remove:suspend (String)->Unit,put:suspend (T)->Unit){
            val previous=old.associateBy(id);val current=next.associateBy(id)
            previous.keys.filterNot(current::containsKey).forEach {remove(it)}
            next.filter {previous[id(it)]!=it}.forEach {put(it)}
        }
        // Upsert subjects first; deleting absent subjects happens after their children.
        after.subjects.filter {value->before.subjects.find {it.id==value.id}!=value}.forEach {d.put(SubjectRow(it.id,it.name,it.archived))}
        diff(before.chapters,after.chapters,{it.id},d::deleteChapter){d.put(ChapterRow(it.id,it.subjectId,it.name))}
        diff(before.quizzes,after.quizzes,{it.id},d::deleteQuiz){d.put(QuizRow(it.id,it.subjectId,PayloadStorage.encode(db,it)))}
        diff(before.decks,after.decks,{it.id},c::deleteDeck){c.put(DeckRow(it.id,it.subjectId,PayloadStorage.encode(db,it)))}
        diff(before.notes,after.notes,{it.id},c::deleteNote){c.put(NoteRow(it.id,it.subjectId,PayloadStorage.encode(db,it)))}
        diff(before.qaBanks,after.qaBanks,{it.id},c::deleteQaBank){c.put(QaBankRow(it.id,it.subjectId,PayloadStorage.encode(db,it)))}
        before.subjects.filter {old->after.subjects.none {it.id==old.id}}.forEach {d.deleteSubject(it.id)}
        diff(before.reviews,after.reviews,{it.questionId},d::deleteReview){d.put(ReviewRow(it.questionId,PayloadStorage.encode(db,it)))}
        diff(before.learningStates,after.learningStates,{it.itemId},c::deleteLearningState){c.put(LearningStateRow(it.itemId,it.sourceId,PayloadStorage.encode(db,it)))}
        diff(before.recallPolicies,after.recallPolicies,{"${it.scope.kind}:${it.scope.id}"},f::deletePolicy){f.put(RecallPolicyRow("${it.scope.kind}:${it.scope.id}",PayloadStorage.encode(db,it)))}
        if(before.workspace!=after.workspace)WorkspaceStorage.write(db,after.workspace)
    }
}
