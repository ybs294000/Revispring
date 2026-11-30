package com.studyapp.engine

import kotlinx.serialization.Serializable

/** Explicit union of scopes. An empty selection never means the whole private library. */
@Serializable data class BundleSelection(
    val subjectIds: Set<String> = emptySet(),
    val chapterIds: Set<String> = emptySet(),
    val collectionIds: Set<String> = emptySet(),
)

object SelectedBundle {
    /** Portable content plus only its required parents. Personal settings/plans/timers never travel.
     * History is opt-in; source-independent snapshots stay intact, including deleted source items.
     */
    fun select(library: StudyPack, selection: BundleSelection, includeHistory: Boolean = false): StudyPack {
        Portability.validate(library)
        val allIds = selection.subjectIds + selection.chapterIds + selection.collectionIds
        require(allIds.isNotEmpty() && allIds.all(::validId)) { "Choose content to export" }
        val locations = library.quizzes.map { Triple(it.id, it.subjectId, it.chapterId) } +
            library.decks.map { Triple(it.id, it.subjectId, it.chapterId) } +
            library.notes.map { Triple(it.id, it.subjectId, it.chapterId) } +
            library.qaBanks.map { Triple(it.id, it.subjectId, it.chapterId) } +
            library.workspace.audioNotes.map { Triple(it.id,it.subjectId,it.unitId) } + library.workspace.audioPlaylists.map { Triple(it.id,it.subjectId,it.unitId) } + library.workspace.examinations.map { Triple(it.id,it.subjectId,null) }+library.workspace.documents.map {Triple(it.id,it.subjectId,it.unitId)}
        require(library.subjects.map { it.id }.toSet().containsAll(selection.subjectIds) &&
            library.chapters.map { it.id }.toSet().containsAll(selection.chapterIds) &&
            locations.map { it.first }.toSet().containsAll(selection.collectionIds)) { "Selected content is unavailable; choose it again" }
        var sourceIds = locations.filter { (id, subject, chapter) ->
            id in selection.collectionIds || subject in selection.subjectIds || chapter in selection.chapterIds
        }.map { it.first }.toSet()
        val playlists=library.workspace.audioPlaylists.filter { it.id in sourceIds }
        sourceIds=sourceIds+playlists.flatMap { it.trackIds }
        val audio=library.workspace.audioNotes.filter { it.id in sourceIds }.map { if(includeHistory)it else it.copy(resumeMs=0) }
        val selectedDecks=library.decks.filter { it.id in sourceIds }
        val selectedEvents=if(includeHistory)library.learningEvents.filter { it.snapshot.sourceId in sourceIds } else emptyList()
        val cardAudio=AudioCards.cues(StudyPack(decks=selectedDecks,learningEvents=selectedEvents)).values.map { it.assetId }
        val documents=library.workspace.documents.filter {it.id in sourceIds}.map {if(includeHistory)it else it.copy(lastPage=0)}
        val requiredAttachments=audio.map { it.assetId }.toSet()+cardAudio+documents.map {it.assetId}
        val exams=library.workspace.examinations.filter { it.id in sourceIds }.map { if(includeHistory)it else it.copy(topics=it.topics.map { t -> t.copy(completedPercent=0) },milestones=it.milestones.map { m -> m.copy(completed=false) }) }
        val workspace=StudyWorkspace(exams,library.workspace.attachments.filter { it.id in requiredAttachments },audio,playlists,documents=documents)
        val requiredChapters = locations.filter { it.first in sourceIds }.mapNotNull { it.third }.toSet()
        val chapters = library.chapters.filter { c ->
            c.id in selection.chapterIds || c.subjectId in selection.subjectIds || c.id in requiredChapters
        }
        val subjects = selection.subjectIds + chapters.map { it.subjectId } + locations.filter { it.first in sourceIds }.map { it.second }
        val quizzes = library.quizzes.filter { it.id in sourceIds }
        val quizIds = quizzes.map { it.id }.toSet()
        val attempts = if (includeHistory) library.attempts.filter { it.quizId in quizIds } else emptyList()
        val attemptIds = attempts.map { it.id }.toSet()
        val questionIds = (quizzes.flatMap { it.questions } + attempts.flatMap { it.questions }).map { it.id }.toSet()
        return StudyPack(
            subjects = library.subjects.filter { it.id in subjects }, chapters = chapters,
            quizzes = quizzes, decks = library.decks.filter { it.id in sourceIds }.map { it.copy(ankiArchiveId = null, cards = it.cards.map { c -> c.copy(ankiOrigin = null) }) },
            notes = library.notes.filter { it.id in sourceIds }, qaBanks = library.qaBanks.filter { it.id in sourceIds },
            attempts = attempts,
            reviews = if (includeHistory) library.reviews.filter { it.quizId in quizIds } else emptyList(),
            reviewLogs = if (includeHistory) library.reviewLogs.filter { it.questionId in questionIds } else emptyList(),
            learningStates = if (includeHistory) library.learningStates.filter { it.sourceId in sourceIds } else emptyList(),
            learningEvents = if (includeHistory) library.learningEvents.filter { it.snapshot.sourceId in sourceIds } else emptyList(),
            workspace=workspace.copy(assessments=if(includeHistory)library.workspace.assessments.filter {it.attemptId in attemptIds} else emptyList()),
        ).let {selected->selected.copy(workspace=selected.workspace.copy(knowledge=library.workspace.knowledge.let {k->val refs=ContentCatalog.refs(selected);val existing=k.tags.map {it.ref}.toSet();val originals=CardTags.index(library);k.copy(tags=k.tags+originals.filter {it.key in refs && it.key !in existing && it.value.isNotEmpty()}.map {ContentTags(it.key,it.value)}).shared(refs)}))}.also(Portability::validate)
    }
}
