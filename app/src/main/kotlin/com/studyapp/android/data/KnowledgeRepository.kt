package com.studyapp.android.data

import androidx.room.withTransaction
import com.studyapp.engine.*
import javax.inject.Inject
import javax.inject.Singleton

@Singleton class KnowledgeRepository @Inject constructor(private val db:StudyDatabase,private val repository:StudyRepository,private val content:ContentRepository) {
    private suspend fun update(action:(StudyPack)->KnowledgeState)=db.withTransaction {
        val pack=repository.snapshot();val next=action(pack);Portability.validate(pack.copy(workspace=pack.workspace.copy(knowledge=next)))
        if(next!=pack.workspace.knowledge)WorkspaceStorage.write(db,pack.workspace.copy(knowledge=next))
    }
    suspend fun removeUnavailableShortcuts(expected:Set<ContentRef>)=update {KnowledgeEdits.removeUnavailableShortcuts(it,expected)}
    suspend fun opened(ref:ContentRef,at:Long)=update {KnowledgeEdits.opened(it,ref,at)}
    suspend fun favourite(ref:ContentRef,expected:Boolean,value:Boolean)=update {KnowledgeEdits.favourite(it,ref,expected,value)}
    suspend fun pin(ref:ContentRef,expected:Boolean,value:Boolean)=update {KnowledgeEdits.pin(it,ref,expected,value)}
    suspend fun relation(expected:ContentRelation?,value:ContentRelation?)=update {KnowledgeEdits.relation(it,expected,value)}
    suspend fun tags(ref:ContentRef,expected:List<String>,tags:List<String>,at:Long)=db.withTransaction {
        val pack=repository.snapshot();val next=KnowledgeEdits.tags(pack,ref,expected,tags,at);Portability.validate(next)
        if(ref.kind==ContentKind.NOTE)content.save(next.notes.single {it.id==ref.id},at)
        else WorkspaceStorage.write(db,next.workspace)
    }
}
