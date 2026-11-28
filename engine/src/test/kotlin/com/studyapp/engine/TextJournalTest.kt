package com.studyapp.engine

import java.util.Random
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class TextJournalTest {
    @Test fun exactEditsUndoRedoAndBranchingPreserveTheOriginalText(){
        val original="First\nSecond 🚀";var journal=TextEdits.fresh(original)
        journal=TextEdits.change(journal,"First\nReplacement 🚀",100,"body")
        journal=TextEdits.change(journal,"Title: First\nReplacement 🚀",1000,"title")
        assertEquals(2,journal.undo.size);journal.validate()
        journal=TextEdits.undo(journal,1100);assertEquals("First\nReplacement 🚀",journal.current)
        journal=TextEdits.undo(journal,1200);assertEquals(original,journal.current);assertEquals(2,journal.redo.size)
        journal=TextEdits.redo(journal,1300);journal=TextEdits.redo(journal,1400);assertEquals("Title: First\nReplacement 🚀",journal.current)
        journal=TextEdits.undo(journal,1500);journal=TextEdits.change(journal,"Another branch",1600,"body");assertTrue(journal.redo.isEmpty());journal.validate()
    }
    @Test fun typingCoalescesOnlyWithinTheSameFieldAndForwardTimeWindow(){
        var journal=TextEdits.fresh("");journal=TextEdits.change(journal,"a",100,"body");journal=TextEdits.change(journal,"ab",200,"body");assertEquals(1,journal.undo.size)
        journal=TextEdits.change(journal,"abc",201,"title");assertEquals(2,journal.undo.size)
        journal=TextEdits.change(journal,"abcd",1000,"title");assertEquals(3,journal.undo.size)
        journal=TextEdits.change(journal,"abcde",900,"title");assertEquals(4,journal.undo.size)
        assertEquals(journal,TextEdits.change(journal,journal.current,901,"other"));journal.validate()
    }
    @Test fun cancellingACoalescedEditDoesNotMergeIntoAnEarlierUnrelatedStep(){
        var j=TextEdits.change(TextEdits.fresh("base"),"first",1,"one")
        j=TextEdits.change(j,"second",2,"two");j=TextEdits.change(j,"first",3,"two")
        assertEquals(1,j.undo.size);assertNull(j.group)
        j=TextEdits.change(j,"third",4,"two");assertEquals(2,j.undo.size);assertEquals("first",TextEdits.undo(j,5).current)
    }
    @Test fun unicodePatchBoundariesAndSerializationNeverSplitSurrogatePairs(){
        val cases=listOf("😀" to "😁","𝄞" to "𝅗𝅥","a😀z" to "a😁z","a\uD800\uDC00z" to "a\uD801\uDC00z","नमस्ते" to "नमस्कार","é" to "é","" to "🚀")
        for((before,after) in cases){val p=TextEdits.patch(before,after)!!;p.validate();val encoded=Portability.json.encodeToString(p);val copied=Portability.json.decodeFromString<TextPatch>(encoded.toByteArray(Charsets.UTF_8).toString(Charsets.UTF_8));assertEquals(after,copied.forward(before));assertEquals(before,copied.backward(after))}
        listOf("\uD800","\uDC00","a\uD800z").forEach {text->assertThrows(IllegalArgumentException::class.java){TextEdits.fresh(text)}}
    }
    @Test fun damagedDigestsSpansChainsAndUnsupportedVersionsReject(){
        val j=TextEdits.change(TextEdits.fresh("original"),"changed",1)
        val invalid=listOf(j.copy(current="tampered"),j.copy(version=2),j.copy(undo=listOf(j.undo.single().copy(offset=999))),j.copy(undo=listOf(j.undo.single().copy(removed="wrong"))),j.copy(undo=listOf(j.undo.single().copy(before="a".repeat(64)))))
        invalid.forEach {bad->assertThrows(IllegalArgumentException::class.java){bad.validate()}}
        assertThrows(IllegalArgumentException::class.java){TextEdits.undo(j.copy(current="newer"),2)}
        assertThrows(IllegalArgumentException::class.java){TextEdits.change(j.copy(revision=Long.MAX_VALUE),"another",2)}
    }
    @Test fun stepAndByteBudgetsDropOnlyOldHistoryAndKeepCurrentWork(){
        var j=TextEdits.fresh("");repeat(150){j=TextEdits.change(j,"Value $it",it.toLong(),null)}
        assertEquals(100,j.undo.size);assertEquals(50L,j.dropped);val current=j.current
        repeat(100){j=TextEdits.undo(j,200+it.toLong())};assertTrue(j.undo.isEmpty());assertEquals(100,j.redo.size)
        repeat(100){j=TextEdits.redo(j,400+it.toLong())};assertEquals(current,j.current);j.validate()
        val large="x".repeat(1_100_000);var big=TextEdits.change(TextEdits.fresh(large),"y".repeat(1_100_000),1)
        assertTrue(big.undo.isEmpty());assertEquals(1L,big.dropped);assertEquals("y".repeat(1_100_000),big.current);big.validate()
        assertThrows(IllegalArgumentException::class.java){TextEdits.change(big,"a".repeat(TextEdits.MAX_DOCUMENT_BYTES+1),2)}
    }
    @Test fun serializedHistoryRetainsUndoRedoAcrossReopening(){
        var j=TextEdits.fresh("{\"title\":\"\",\"body\":\"\"}")
        j=TextEdits.change(j,"{\"title\":\"Draft\",\"body\":\"Line one\\nLine two 🚀\"}",1)
        j=TextEdits.change(j,"{\"title\":\"Draft\",\"body\":\"Edited\"}",2)
        j=TextEdits.undo(j,3)
        val restored=Portability.json.decodeFromString<TextJournal>(Portability.json.encodeToString(j));restored.validate();assertEquals(j,restored)
        assertEquals("{\"title\":\"Draft\",\"body\":\"Edited\"}",TextEdits.redo(restored,4).current)
    }
    @Test fun seededUnicodeEditSequencesRoundTripEveryIntermediateValue(){
        val random=Random(1234);val alphabet=listOf("a","b","\n","😀","😁","𝄞","𝅗𝅥","न","́","\\","\"")
        repeat(30){
            val values=mutableListOf("");var j=TextEdits.fresh("")
            repeat(40){step->val next=buildString {repeat(random.nextInt(25)){append(alphabet[random.nextInt(alphabet.size)])}};if(next!=j.current){values+=next;j=TextEdits.change(j,next,step.toLong(),null)}}
            j.validate();val restored=Portability.json.decodeFromString<TextJournal>(Portability.json.encodeToString(j));j=restored
            for(expected in values.dropLast(1).asReversed()){j=TextEdits.undo(j,100);assertEquals(expected,j.current)}
            for(expected in values.drop(1)){j=TextEdits.redo(j,200);assertEquals(expected,j.current)}
            j.validate()
        }
    }
    @Test fun directlyApplyingAMalformedPatchCannotSplitAValidUnicodePair(){
        val before="😀";val after="😁"
        val patch=TextPatch(1,"\uDE00","\uDE01",TextEdits.digest(before),TextEdits.digest(after))
        assertThrows(IllegalArgumentException::class.java){patch.forward(before)}
        assertThrows(IllegalArgumentException::class.java){patch.backward(after)}
    }

    @Test fun typingGroupMetadataPreservesUnicodeAndRejectsIncompleteCodeUnits(){
        val j=TextEdits.change(TextEdits.fresh("Before"),"After",1,"नोट्स-शीर्षक")
        val copied=Portability.json.decodeFromString<TextJournal>(Portability.json.encodeToString(j).toByteArray(Charsets.UTF_8).toString(Charsets.UTF_8));copied.validate();assertEquals(j,copied)
        assertThrows(IllegalArgumentException::class.java){TextEdits.change(j,"Another",2,"\uD800")}
        assertThrows(IllegalArgumentException::class.java){j.copy(group="\uD800").validate()}
    }

}
