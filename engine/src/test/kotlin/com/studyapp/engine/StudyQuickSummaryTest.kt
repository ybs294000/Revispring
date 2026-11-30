package com.studyapp.engine

import org.junit.Test
import org.junit.Assert.*
import java.time.*

class StudyQuickSummaryTest {
    private val now=Instant.parse("2026-11-29T12:00:00Z").toEpochMilli()
    private val zone=ZoneId.of("UTC")
    @Test fun widgetProjectionSharesPausesCapsAndUnfinishedPlanSemantics(){
        val subject=Subject("s","Science");val archived=Subject("archived","Archived",true)
        val deck=Deck("deck","s",title="Cards",cards=listOf(Flashcard("one","Q","A"),Flashcard("two","Q","A")))
        val item=LearningCatalog.items(listOf(deck),emptyList(),emptyList()).first()
        val pack=StudyPack(subjects=listOf(subject,archived),decks=listOf(deck),learningStates=deck.cards.map {LearningState(it.id,"deck",LearningKind.FLASHCARD,now-1000)},learningEvents=listOf(LearningEvent("event",item,rating=Rating.GOOD,at=now-100,nextDueAt=now+1000,scheduled=true)),plans=listOf(DailyPlan("2026-11-29",listOf(PlanTask("a","Open",subjectId="s"),PlanTask("b","Done",done=true),PlanTask("c","Hidden",subjectId="archived")))))
        val summary=StudyQuickSummaries.create(pack,Preferences(dailyReviewLimit=1),now,zone)
        assertEquals(2,summary.due);assertEquals(0,summary.available);assertEquals(0,summary.remainingToday);assertEquals(1,summary.planned)
        val paused=StudyQuickSummaries.create(pack.copy(recallPolicies=listOf(RecallPolicy(RecallScope(RecallScopeKind.DECK,"deck"),paused=true))),Preferences(),now,zone)
        assertEquals(0,paused.due)
        val global=StudyQuickSummaries.create(pack,Preferences(revisionEnabled=false),now,zone);assertTrue(global.revisionPaused);assertEquals(0,global.available)
    }
}
