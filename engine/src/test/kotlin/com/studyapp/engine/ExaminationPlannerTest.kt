package com.studyapp.engine

import java.time.LocalDate
import org.junit.Test
import org.junit.Assert.*

class ExaminationPlannerTest {
    private val today=LocalDate.of(2026,11,26)
    private val exam=Examination("exam","Final","subject","2026-11-29",topics=listOf(SyllabusTopic("low","Low",estimatedMinutes=120,priority=1),SyllabusTopic("high","High",estimatedMinutes=120,priority=5)))
    @Test fun prioritizesHighNeedAndNeverOverbooksExistingPlans() {
        val old=listOf(DailyPlan(today.toString(),listOf(PlanTask("mine","Keep",minutes=40))))
        val proposal=ExaminationPlanner.propose(exam,"Science",today,60,(1..7).toSet(),old)
        assertFalse(proposal.fits);assertEquals(100,proposal.unscheduledMinutes);assertEquals("high",proposal.entries.first().topicId)
        val plans=ExaminationPlanner.apply(proposal,old,old)
        assertTrue(plans.all { it.tasks.sumOf { t -> t.minutes }<=60 });assertEquals("Keep",plans.first().tasks.first().title)
        assertTrue(proposal.entries.all { LocalDate.parse(it.date)<LocalDate.parse(exam.date) })
    }
    @Test fun applyingTwiceOrUsingAChangedPlanIsRejected() {
        val proposal=ExaminationPlanner.propose(exam,"Science",today,60,(1..7).toSet(),emptyList())
        val applied=ExaminationPlanner.apply(proposal,emptyList(),emptyList())
        try { ExaminationPlanner.apply(proposal,emptyList(),applied);fail() } catch (_: IllegalArgumentException) { }
        val second=ExaminationPlanner.propose(exam,"Science",today,60,(1..7).toSet(),applied)
        assertTrue(second.entries.isEmpty());assertEquals(proposal.unscheduledMinutes,second.unscheduledMinutes)
    }
    @Test fun completedSyllabusAndUnavailableWeekdaysAreExplicit() {
        val done=exam.copy(topics=exam.topics.map { it.copy(completedPercent=100) })
        assertTrue(ExaminationPlanner.propose(done,"Science",today,60,setOf(1),emptyList()).fits)
        val unavailable=ExaminationPlanner.propose(exam,"Science",today,60,setOf(1),emptyList())
        assertEquals(0,unavailable.availableDays);assertEquals(240,unavailable.unscheduledMinutes)
        assertEquals(1,SyllabusTopic(title="Tiny",estimatedMinutes=1,completedPercent=99).remainingMinutes)
    }
    @Test fun pastDatesInvalidRangesAndDatesBeyondPlanningWindowDoNotProduceFakeSuccess() {
        val expired=exam.copy(date=today.toString());val proposal=ExaminationPlanner.propose(expired,"Science",today,60,setOf(4),emptyList())
        assertFalse(proposal.fits);assertEquals(0,proposal.availableDays)
        listOf("2026-02-30","26-11-2026").forEach { bad -> try { exam.copy(date=bad).validate();fail() } catch (_: Exception) { } }
        try { ExaminationPlanner.propose(exam.copy(date="2029-01-01"),"Science",today,60,setOf(4),emptyList());fail() } catch (_: IllegalArgumentException) { }
    }
}
