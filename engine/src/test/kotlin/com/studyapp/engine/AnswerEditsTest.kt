package com.studyapp.engine
import org.junit.Test
import org.junit.Assert.*
class AnswerEditsTest {
    @Test fun olderAcknowledgementCannotRemoveNewerInput() {
        val edits=AnswerEdits();edits.put("a","q",Answer(text="one"),1000);val old=edits.snapshot().single()
        edits.put("a","q",Answer(text="two"),1000);edits.acknowledge(old);assertEquals("two",edits.snapshot().single().answer.text)
        edits.acknowledge(edits.snapshot().single());assertEquals(0,edits.size)
    }
    @Test fun attemptScopesAndInputTimesAreRetained() {
        val edits=AnswerEdits();edits.put("a","q",Answer(text="one"),1000);edits.put("b","q",Answer(text="two"),2000)
        assertEquals(1000L,edits.snapshot("a").single().at);assertEquals(2,edits.size)
        assertThrows(IllegalArgumentException::class.java){edits.put("../bad","q",Answer(),1000)}
    }
}
