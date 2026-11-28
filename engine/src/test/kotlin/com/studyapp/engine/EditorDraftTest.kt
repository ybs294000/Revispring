package com.studyapp.engine

import org.junit.Assert.*
import org.junit.Test

class EditorDraftTest {
    private fun draft(kind:EditorKind=EditorKind.NOTE)=EditorDraft("draft",kind,ContentRef(kind.target,"target"),ContentRef(kind.parent,"parent"),null,"Draft",1,TextEdits.fresh("{\"incomplete\":true}",1))
    @Test fun allFourEditorKindsRoundTripIncompleteBoundedFormState(){
        EditorKind.entries.forEach {kind->val d=draft(kind);assertEquals(d,DraftFormat.decode(DraftFormat.encode(d)))}
    }
    @Test fun incompatibleParentsVersionsIdentitiesAndMalformedUtf8Reject(){
        val d=draft()
        listOf(d.copy(version=2),d.copy(id="../escape"),d.copy(parent=ContentRef(ContentKind.QUIZ,"parent")),d.copy(sourceVersion="not-a-hash")).forEach {bad->assertThrows(IllegalArgumentException::class.java){DraftFormat.encode(bad)}}
        val bytes=DraftFormat.encode(d);val index=bytes.indexOf('D'.code.toByte());assertTrue(index>=0);bytes[index]=0xFF.toByte()
        assertThrows(java.nio.charset.CharacterCodingException::class.java){DraftFormat.decode(bytes)}
        assertThrows(IllegalArgumentException::class.java){DraftFormat.decode(ByteArray(DraftFormat.MAX_FILE_BYTES+1))}
    }
    @Test fun editorIdentitySeparatesTargetsParentsAndFrozenSourceVersions(){
        val d=draft();assertTrue(d.sameIdentity(d.copy(label="Updated",text=TextEdits.change(d.text,"Changed",2))))
        assertFalse(d.sameIdentity(d.copy(sourceVersion="a".repeat(64))))
        assertFalse(d.sameEditor(d.copy(target=ContentRef(ContentKind.NOTE,"other"))))
        assertFalse(d.sameEditor(d.copy(parent=ContentRef(ContentKind.SUBJECT,"other"))))
    }
}
