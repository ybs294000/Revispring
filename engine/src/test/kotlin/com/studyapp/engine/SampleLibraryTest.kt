package com.studyapp.engine

import org.junit.Test
import org.junit.Assert.*

class SampleLibraryTest {
    @Test fun examplesRoundTripWithEveryAssessmentTypeAndNoInventedProgress(){
        val pack=SampleLibrary.create(1000)
        assertEquals(pack,Portability.decode(Portability.encode(pack)))
        assertEquals(QuestionType.entries.toSet(),pack.quizzes.single().questions.map {it.type}.toSet())
        assertEquals(setOf(NativeCardMode.BASIC,NativeCardMode.REVERSED,NativeCardMode.CLOZE,NativeCardMode.TEMPLATE),pack.decks.single().cards.map {it.native!!.mode}.toSet())
        assertTrue(pack.attempts.isEmpty() && pack.learningEvents.isEmpty() && pack.reviewLogs.isEmpty() && pack.sessions.isEmpty())
        assertNull(pack.preferences);assertEquals(1,pack.notes.count {it.sheet});assertTrue(pack.notes.all {it.chapterId==pack.chapters.single().id})
        assertTrue(pack.decks.single().cards.any {it.typed!=null})
        val noteIds=pack.notes.map {it.id}.toSet()
        pack.notes.forEach {note->Regex("note:([A-Za-z0-9-]+)").findAll(note.markdown).forEach {assertTrue(it.groupValues[1] in noteIds)}}
    }
    @Test fun repeatSampleAddsNeverReuseUserOrHistoricalIdentities(){
        fun ids(p:StudyPack)=p.subjects.map {it.id}+p.chapters.map {it.id}+p.quizzes.map {it.id}+p.quizzes.flatMap {it.questions.map {q->q.id}}+p.decks.map {it.id}+p.decks.flatMap {it.cards.map {c->c.id}}+p.notes.map {it.id}+p.qaBanks.map {it.id}+p.qaBanks.flatMap {it.questions.map {q->q.id}}
        val one=ids(SampleLibrary.create(1000));val two=ids(SampleLibrary.create(1000))
        assertEquals(one.size,one.distinct().size);assertTrue(one.toSet().intersect(two.toSet()).isEmpty())
        assertThrows(IllegalArgumentException::class.java){SampleLibrary.create(-1)}
    }
}
