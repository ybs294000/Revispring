package com.studyapp.engine

import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class NoteDraftsTest {
    private val original=Note("n","s","u","Note","Original",updatedAt=100)
    private val pack=StudyPack(subjects=listOf(Subject("s","Science")),chapters=listOf(Chapter("u","s","Cells")),notes=listOf(original))
    private fun draft(note:Note=original.copy(markdown="Draft"),version:String?=NoteDrafts.version(original))=EditorDraft("draft",EditorKind.NOTE,ContentRef(ContentKind.NOTE,note.id),ContentRef(ContentKind.SUBJECT,note.subjectId),version,note.title,200,TextEdits.fresh(DraftFormat.json.encodeToString(note),200))
    @Test fun validSaveUsesFrozenVersionAndPreservesCanonicalIdentity(){val saved=NoteDrafts.prepare(pack,draft(),300);assertEquals(original.copy(markdown="Draft",updatedAt=300),saved);assertEquals(original,pack.notes.single())}
    @Test fun changedRemovedAndRecreatedSourcesNeverAcceptAStaleDraft(){
        listOf(pack.copy(notes=listOf(original.copy(markdown="Changed"))),pack.copy(notes=emptyList()),pack.copy(notes=listOf(original.copy(updatedAt=999)))).forEach {p->assertThrows(IllegalArgumentException::class.java){NoteDrafts.prepare(p,draft(),300)}}
        assertThrows(IllegalArgumentException::class.java){NoteDrafts.prepare(pack,draft(version=null),300)}
        assertThrows(IllegalArgumentException::class.java){NoteDrafts.prepare(pack,draft(original.copy(id="wrong")),300)}
    }
    @Test fun newDraftMayCreateOnlyAnAvailableValidNoteAndSharingOmitsAcknowledgements(){
        val empty=pack.copy(notes=emptyList());val d=draft(version=null);val saved=NoteDrafts.prepare(empty,d,300)
        val receipt=EditorSaveReceipt("operation",d.id,d.kind,d.target,d.parent,d.text.revision,d.text.digest,d.sourceVersion,NoteDrafts.version(saved),300);receipt.validate();assertTrue(receipt.matches(d))
        val p=empty.copy(notes=listOf(saved),workspace=StudyWorkspace(editorSaves=listOf(receipt)));assertEquals(p,Portability.decode(Portability.encode(p)))
        assertTrue(SelectedBundle.select(p,BundleSelection(subjectIds=setOf("s"))).workspace.editorSaves.isEmpty())
        assertThrows(IllegalArgumentException::class.java){NoteDrafts.prepare(empty,draft(original.copy(title=""),null),300)}
        assertThrows(IllegalArgumentException::class.java){NoteDrafts.prepare(empty.copy(chapters=emptyList()),d,300)}
    }
    @Test fun saveReceiptsBoundInsertionOrderAndRejectConflictingRequests(){
        val d=draft();val r=EditorSaveReceipt("operation",d.id,d.kind,d.target,d.parent,0,d.text.digest,d.sourceVersion,"a".repeat(64),300)
        assertEquals(listOf(r),EditorSaves.merge(listOf(r),listOf(r)))
        assertThrows(IllegalArgumentException::class.java){EditorSaves.merge(listOf(r),listOf(r.copy(revision=1)))}
        val many=(0..999).map {r.copy(id="save-$it",at=1000L+it)};val latest=r.copy(id="latest",at=0)
        assertEquals("latest",EditorSaves.merge(many,listOf(latest)).last().id);assertEquals(1000,EditorSaves.merge(many,listOf(latest)).size)
    }
    @Test fun newDraftCannotReuseAnIdentityRetainedByASaveReceipt(){
        val d=draft(version=null);val receipt=EditorSaveReceipt("prior-save","prior-draft",d.kind,d.target,d.parent,0,d.text.digest,null,"a".repeat(64),100)
        val retained=pack.copy(notes=emptyList(),workspace=StudyWorkspace(editorSaves=listOf(receipt)))
        assertThrows(IllegalArgumentException::class.java){NoteDrafts.prepare(retained,d,300)}
    }

    @Test fun rawTagSeparatorsAndLegacyFormsSurviveUndoWithoutCanonicalNormalisation(){
        val legacy=DraftFormat.json.encodeToString(original.copy(tags=listOf("First")))
        assertEquals("First",NoteDrafts.form(legacy).tagsText)
        val raw=NoteEditorForm(original," Biology,  Chemistry, ")
        val text=NoteDrafts.encode(raw);assertEquals(raw,NoteDrafts.form(text))
        val d=draft().copy(text=TextEdits.change(TextEdits.fresh(legacy,200),text,300,"tags"))
        assertEquals(listOf("Biology","Chemistry"),NoteDrafts.decode(d).tags)
        assertEquals(legacy,TextEdits.undo(d.text,400).current)
        assertEquals(raw,NoteDrafts.form(TextEdits.redo(TextEdits.undo(d.text,400),500).current))
    }
    @Test fun unsupportedNoteFormsAndInvalidCanonicalTagsAreKeptButNotSaved(){
        val raw=NoteEditorForm(original,(1..31).joinToString(","){"Tag $it"})
        val d=draft().copy(text=TextEdits.fresh(NoteDrafts.encode(raw),200))
        assertEquals(raw,NoteDrafts.form(d.text.current))
        assertThrows(IllegalArgumentException::class.java){NoteDrafts.prepare(pack,d,300)}
        assertThrows(IllegalArgumentException::class.java){NoteDrafts.form(NoteDrafts.encode(raw.copy(formVersion=2)))}
    }
    @Test fun untouchedImportedTagsKeepLiteralCommasUntilTheFieldIsExplicitlyEdited(){
        val note=original.copy(tags=listOf("Biology, Chemistry","Cells"))
        val legacy=draft(note);assertEquals(note.tags,NoteDrafts.decode(legacy).tags)
        val form=NoteEditorForm(note);val d=draft(note).copy(text=TextEdits.fresh(NoteDrafts.encode(form),200))
        assertEquals(note.tags,NoteDrafts.decode(d).tags)
        val edited=d.copy(text=TextEdits.fresh(NoteDrafts.encode(form.copy(tagsEdited=true)),200))
        assertEquals(listOf("Biology","Chemistry","Cells"),NoteDrafts.decode(edited).tags)
    }
}
