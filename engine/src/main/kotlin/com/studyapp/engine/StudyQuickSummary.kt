package com.studyapp.engine

import java.time.Instant
import java.time.ZoneId

data class StudyQuickSummary(val due:Int,val available:Int,val remainingToday:Int,val planned:Int,val revisionPaused:Boolean,val at:Long)
/** One shared projection for home-screen widgets and quick study entry points. */
object StudyQuickSummaries {
    fun create(pack:StudyPack,preferences:Preferences,now:Long,zone:ZoneId):StudyQuickSummary {
        preferences.validate();require(validTime(now))
        val context=RecallContext.from(pack)
        val quizzes=RevisionPlanner.plan(pack.subjects,pack.quizzes,pack.reviews,pack.reviewLogs,preferences,now,zone,context)
        val learning=LearningPlanner.queue(pack.subjects,LearningCatalog.items(pack.decks,pack.notes,pack.qaBanks),pack.learningStates,pack.learningEvents,pack.reviewLogs,preferences,now,zone,context)
        val due=quizzes.due.size+learning.due.size
        val today=Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toString()
        val active=pack.subjects.filter {!it.archived}.map {it.id}.toSet()
        val planned=pack.plans.find {it.date==today}?.tasks?.count {!it.done && (it.subjectId==null || it.subjectId in active)} ?: 0
        return StudyQuickSummary(due,minOf(due,learning.remaining),learning.remaining,planned,!preferences.revisionEnabled,now)
    }
}
