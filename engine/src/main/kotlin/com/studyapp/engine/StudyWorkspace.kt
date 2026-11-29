package com.studyapp.engine

import kotlinx.serialization.Serializable

/** Versioned extension graph; binary content lives in verified portable attachments. */
@Serializable data class StudyWorkspace(
    val examinations: List<Examination> = emptyList(),
    val attachments: List<StudyAttachment> = emptyList(),
    val audioNotes: List<AudioNote> = emptyList(),
    val audioPlaylists: List<AudioPlaylist> = emptyList(),
    val assessments: List<AssessmentRevision> = emptyList(),
    val documents: List<StudyDocument> = emptyList(),
    val knowledge: KnowledgeState = KnowledgeState(),
    val copies:List<DuplicationReceipt> = emptyList(),
    val trash:List<RecoverySnapshot> = emptyList(),
    val recoveryEvents:List<RecoveryEvent> = emptyList(),
    val editorSaves:List<EditorSaveReceipt> = emptyList(),
    val aiSaves:List<AiSaveReceipt> = emptyList(),
) {
    fun validate(subjects: List<Subject>, units: List<Chapter>) {
        knowledge.validate()
        require(aiSaves.size<=200 && aiSaves.map {it.id}.distinct().size==aiSaves.size);aiSaves.forEach {it.validate()}
        require(editorSaves.size<=1000 && editorSaves.map {it.id}.distinct().size==editorSaves.size);editorSaves.forEach {it.validate()}
        require(copies.size<=1000 && copies.map {it.id}.distinct().size==copies.size);copies.forEach {it.validate()}
        fun <T> ids(values: List<T>, id: (T)->String, limit: Int) { require(values.size<=limit && values.map(id).distinct().size==values.size && values.map(id).all(::validId)) { "Duplicate or invalid workspace identifiers" } }
        ids(examinations,{it.id},1000);ids(audioNotes,{it.id},10000);ids(audioPlaylists,{it.id},2000);ids(documents,{it.id},10000)
        val collectionIds=examinations.map { it.id }+audioNotes.map { it.id }+audioPlaylists.map { it.id }+documents.map {it.id}
        require(collectionIds.distinct().size==collectionIds.size) { "Duplicate workspace collection identifiers" }
        require(attachments.size<=10000 && attachments.map { it.id }.distinct().size==attachments.size)
        require(assessments.size<=50000 && assessments.map {it.id}.distinct().size==assessments.size);assessments.forEach {it.validate()}
        attachments.forEach { it.validate() };val assets=attachments.associateBy { it.id };val tracks=audioNotes.associateBy { it.id }
        val subjectsById=subjects.associateBy { it.id };val unitsById=units.associateBy { it.id }
        fun location(subject: String, unit: String?) { require(subject in subjectsById && (unit==null || unitsById[unit]?.subjectId==subject)) { "Workspace content has a missing subject/unit" } }
        examinations.forEach { exam -> exam.validate();location(exam.subjectId,null);exam.topics.forEach { location(exam.subjectId,it.unitId) } }
        audioNotes.forEach { it.validate(assets);location(it.subjectId,it.unitId) }
        audioPlaylists.forEach { it.validate(tracks);location(it.subjectId,it.unitId) }
        documents.forEach {it.validate(assets);location(it.subjectId,it.unitId)}
    }
    /** Conflicts reject rather than rewriting a restored record behind an active editor. */
    fun merge(other: StudyWorkspace): StudyWorkspace {
        fun <T> combine(left: List<T>, right: List<T>, id: (T)->String): List<T> {
            val result=left.associateBy(id).toMutableMap()
            right.forEach { value -> require(result[id(value)]==null || result[id(value)]==value) { "Workspace identifier conflict. Existing content was not replaced." };result[id(value)]=value }
            return result.values.toList()
        }
        val known=attachments.associateBy {it.id}
        val incoming=other.attachments.map {asset->known[asset.id]?.also {require(it.hasSameContent(asset)) {"Attachment content descriptor conflict"}} ?: asset}
        return StudyWorkspace(combine(examinations,other.examinations){it.id},combine(attachments,incoming){it.id},combine(audioNotes,other.audioNotes){it.id},combine(audioPlaylists,other.audioPlaylists){it.id},combine(assessments,other.assessments){it.id},combine(documents,other.documents){it.id},knowledge.merge(other.knowledge),DuplicationReceipts.merge(copies,other.copies),RecoveryState.merge(trash,other.trash),RecoveryState.mergeEvents(recoveryEvents,other.recoveryEvents),EditorSaves.merge(editorSaves,other.editorSaves),AiSaveReceipts.merge(aiSaves,other.aiSaves))
    }
    fun withoutSubject(subject: String): StudyWorkspace {
        val tracks=audioNotes.filter { it.subjectId!=subject }
        return copy(documents=documents.filter {it.subjectId!=subject},examinations=examinations.filter { it.subjectId!=subject },audioNotes=tracks,audioPlaylists=audioPlaylists.filter { it.subjectId!=subject }.map { it.copy(trackIds=it.trackIds.filter { id -> tracks.any { t -> t.id==id } }) })
    }
    fun detachUnit(unit: String) = copy(documents=documents.map {if(it.unitId==unit)it.copy(unitId=null) else it},examinations=examinations.map { it.copy(topics=it.topics.map { t -> if(t.unitId==unit) t.copy(unitId=null) else t }) },audioNotes=audioNotes.map { if(it.unitId==unit) it.copy(unitId=null) else it },audioPlaylists=audioPlaylists.map { if(it.unitId==unit) it.copy(unitId=null) else it })
}
