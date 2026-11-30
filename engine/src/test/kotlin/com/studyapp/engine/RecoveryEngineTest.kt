package com.studyapp.engine

import org.junit.Assert.*
import org.junit.Test

class RecoveryEngineTest {
    private fun pack()=RecoverySnapshotsTest().pack()
    private fun delete(p:StudyPack,ref:ContentRef,id:String="deleted"):StudyPack = RecoveryEngine.delete(p,ref,RecoverySnapshots.capture(p,ref,200,id).definitionVersion(),200,id).pack
    private fun restore(p:StudyPack,id:String="deleted",operation:String="restored",parents:Boolean=false)=RecoveryEngine.restore(p,id,300,operation,parents)
    private fun comparable(p:StudyPack)=p.copy(subjects=p.subjects.sortedBy {it.id},chapters=p.chapters.sortedBy {it.id},quizzes=p.quizzes.sortedBy {it.id},decks=p.decks.sortedBy {it.id},notes=p.notes.sortedBy {it.id},qaBanks=p.qaBanks.sortedBy {it.id},reviews=p.reviews.sortedBy {it.questionId},learningStates=p.learningStates.sortedBy {it.itemId},recallPolicies=p.recallPolicies.sortedBy {it.scope.toString()},workspace=p.workspace.copy(trash=emptyList(),recoveryEvents=emptyList()))
    @Test fun allThirteenKindsDeleteAndRestoreWithoutRewritingHistory(){
        val p=pack()
        val roots=ContentCatalog.refs(p).filterNot {it.id in setOf("other","other-note")}
        assertEquals(13,roots.map {it.kind}.distinct().size)
        for(ref in roots){
            val deleted=delete(p,ref)
            assertFalse("Deleted $ref",ref in ContentCatalog.refs(deleted))
            assertEquals(p.attempts,deleted.attempts);assertEquals(p.reviewLogs,deleted.reviewLogs)
            val restored=restore(Portability.decode(Portability.encode(deleted))).pack
            assertEquals("Restored $ref",comparable(p),comparable(restored))
        }
    }
    @Test fun staleDeleteAndChangedRecoveryRequestsRejectAndReplaysAreDurable(){
        val p=pack();val ref=ContentRef(ContentKind.NOTE,"note");val hash=RecoverySnapshots.capture(p,ref,100,"deleted").definitionVersion()
        val edited=p.copy(notes=p.notes.map {if(it.id=="note")it.copy(markdown="New text") else it})
        assertThrows(IllegalArgumentException::class.java){RecoveryEngine.delete(edited,ref,hash,200,"deleted")}
        val deleted=delete(p,ref);assertTrue(RecoveryEngine.delete(deleted,ref,hash,201,"deleted").reused)
        val restored=restore(deleted)
        assertTrue(restore(Portability.decode(Portability.encode(restored.pack))).reused)
        assertThrows(IllegalArgumentException::class.java){RecoveryEngine.purge(restored.pack,"deleted",300,"restored")}
        val purged=RecoveryEngine.purge(deleted,"deleted",300,"purged").pack
        assertTrue(RecoveryEngine.purge(purged,"deleted",301,"purged").reused)
        assertFalse(ContentRef(ContentKind.NOTE,"note") in ContentCatalog.refs(purged))
    }
    @Test fun unitRestoreKeepsNewEditsAndLatestTransportWhileReportingSkippedMembership(){
        val deleted=delete(pack(),ContentRef(ContentKind.UNIT,"u"))
        val edited=deleted.copy(subjects=deleted.subjects.map {if(it.id=="s")it.copy(name="Renamed") else it},notes=deleted.notes.map {if(it.id=="note")it.copy(markdown="New text") else it},workspace=deleted.workspace.copy(audioNotes=deleted.workspace.audioNotes.map {it.copy(resumeMs=9000)},documents=deleted.workspace.documents.map {it.copy(lastPage=0)},examinations=deleted.workspace.examinations.map {it.copy(topics=it.topics.map {t->t.copy(completedPercent=90)})}))
        val result=restore(edited)
        assertEquals(7,result.event!!.reattached);assertEquals(1,result.event.skipped)
        assertNull(result.pack.notes.first {it.id=="note"}.chapterId)
        assertEquals("New text",result.pack.notes.first {it.id=="note"}.markdown)
        assertEquals("Renamed",result.pack.subjects.first {it.id=="s"}.name)
        assertEquals(9000L,result.pack.workspace.audioNotes.single().resumeMs)
        assertEquals("u",result.pack.workspace.audioNotes.single().unitId)
        assertEquals(0,result.pack.workspace.documents.single().lastPage)
        assertEquals(90,result.pack.workspace.examinations.single().topics.single().completedPercent)
    }
    @Test fun restoreNeverOverwritesRecreatedIdentitiesOrNewParentNames(){
        val p=pack();val deleted=delete(p,ContentRef(ContentKind.NOTE,"note"))
        val collision=deleted.copy(notes=deleted.notes+p.notes.first().copy(markdown="Replacement"))
        assertThrows(IllegalArgumentException::class.java){restore(collision)}
        val renamed=deleted.copy(subjects=deleted.subjects.map {if(it.id=="s")it.copy(name="New subject") else it},chapters=deleted.chapters.map {it.copy(name="New chapter")})
        val result=restore(renamed).pack
        assertEquals("New subject",result.subjects.first {it.id=="s"}.name);assertEquals("New chapter",result.chapters.single().name)
    }
    @Test fun parentsInTrashMustBeRestoredFirstAndPurgedParentsNeedExplicitRecreation(){
        val child=delete(pack(),ContentRef(ContentKind.QUESTION,"q2"),"child")
        val parent=delete(child,ContentRef(ContentKind.QUIZ,"quiz"),"parent")
        assertThrows(IllegalArgumentException::class.java){restore(parent,"child",parents=true)}
        val parentRestored=restore(parent,"parent","restore-parent").pack
        assertEquals(pack().quizzes,restore(parentRestored,"child").pack.quizzes)
        val purged=RecoveryEngine.purge(parent,"parent",300,"purge-parent").pack
        assertThrows(IllegalArgumentException::class.java){restore(purged,"child")}
        val recreated=restore(purged,"child",parents=true)
        assertEquals(1,recreated.event!!.recreated)
        assertEquals(listOf("q2"),recreated.pack.quizzes.single().questions.map {it.id})
    }
    @Test fun childRestoresIntoMovedParentAndNativeSourceConflictRejects(){
        val p=pack();val ref=ContentRef(ContentKind.CARD,p.decks.single().cards.last().id)
        val deleted=delete(p,ref)
        val moved=deleted.copy(decks=deleted.decks.map {it.copy(subjectId="other",chapterId=null,title="Moved deck")})
        val restored=restore(moved).pack
        assertEquals("other",restored.decks.single().subjectId);assertEquals("Moved deck",restored.decks.single().title)
        assertEquals(p.decks.single().cards,restored.decks.single().cards)
        val changed=deleted.copy(decks=deleted.decks.map {deck->deck.copy(cards=deck.cards.map {it.copy(native=it.native!!.copy(hint="Changed group"))})})
        assertThrows(IllegalArgumentException::class.java){restore(changed)}
    }
    @Test fun audioRestoreDoesNotClobberEditedPlaylistsAndPlaylistDependenciesAreExplicit(){
        val p=pack();val audio=delete(p,ContentRef(ContentKind.AUDIO,"audio"))
        val edited=audio.copy(workspace=audio.workspace.copy(audioPlaylists=audio.workspace.audioPlaylists.map {it.copy(title="Edited playlist")}))
        val restored=restore(edited);assertEquals(1,restored.event!!.skipped)
        assertTrue(restored.pack.workspace.audioPlaylists.single().trackIds.isEmpty())
        val playlist=delete(p,ContentRef(ContentKind.PLAYLIST,"playlist"),"playlist-trash")
        val noTrack=delete(playlist,ContentRef(ContentKind.AUDIO,"audio"),"audio-trash")
        assertThrows(IllegalArgumentException::class.java){restore(noTrack,"playlist-trash",parents=true)}
        val purged=RecoveryEngine.purge(noTrack,"audio-trash",300,"purge-track").pack
        assertThrows(IllegalArgumentException::class.java){restore(purged,"playlist-trash")}
        val recovered=restore(purged,"playlist-trash",parents=true)
        assertEquals(1,recovered.event!!.recreated);assertEquals(listOf("audio"),recovered.pack.workspace.audioPlaylists.single().trackIds)
        assertTrue(recovered.pack.workspace.audioNotes.single().note.isEmpty())
    }
    @Test fun boundedTrashRejectsFurtherDeletesWithoutDroppingEarlierSnapshots(){
        val p=pack();val first=delete(p,ContentRef(ContentKind.NOTE,"note"))
        val entry=first.workspace.trash.single()
        val full=first.copy(workspace=first.workspace.copy(trash=(1..100).map {entry.copy(id="snapshot-$it")}))
        Portability.validate(full)
        assertThrows(IllegalArgumentException::class.java){delete(full,ContentRef(ContentKind.QUIZ,"quiz"),"one-more")}
        assertEquals(100,full.workspace.trash.size);assertEquals(2,full.quizzes.single().questions.size)
    }
    @Test fun selectedSharingExcludesTrashWhileFullBackupKeepsMediaAndReceipts(){
        val p=pack();val deleted=delete(p,ContentRef(ContentKind.SUBJECT,"s"))
        val roundTrip=Portability.decode(Portability.encode(deleted));assertEquals(deleted,roundTrip)
        assertTrue("c".repeat(64) in StudyBundle.mediaIds(roundTrip))
        val selected=SelectedBundle.select(roundTrip,BundleSelection(subjectIds=setOf("other")))
        assertTrue(selected.workspace.trash.isEmpty());assertTrue(selected.workspace.recoveryEvents.isEmpty())
        assertTrue(selected.workspace.attachments.isEmpty());assertFalse("c".repeat(64) in StudyBundle.mediaIds(selected))
        val restored=restore(roundTrip).pack
        assertTrue(SelectedBundle.select(restored,BundleSelection(subjectIds=setOf("s"))).workspace.recoveryEvents.isEmpty())
    }


    @Test fun explicitPermanentRemovalWorksForAllKindsAndPreservesHistoricalSnapshots(){
        val p=pack()
        for(ref in ContentCatalog.refs(p)){
            val preview=RecoveryEngine.deletionOptions(p,ref,200)
            val result=RecoveryEngine.deletePermanently(p,ref,preview.version,200,"permanent-${ref.id}")
            assertFalse(ref in ContentCatalog.refs(result.pack));assertTrue(result.pack.workspace.trash.isEmpty())
            assertEquals(p.attempts,result.pack.attempts);assertEquals(p.reviewLogs,result.pack.reviewLogs)
            assertTrue(RecoveryEngine.deletePermanently(Portability.decode(Portability.encode(result.pack)),ref,preview.version,201,"permanent-${ref.id}").reused)
        }
    }
    @Test fun fullTrashCanBeBypassedOnlyByExplicitPermanentOperationWithoutLosingSnapshots(){
        val first=delete(pack(),ContentRef(ContentKind.NOTE,"note"));val entry=first.workspace.trash.single()
        val full=first.copy(workspace=first.workspace.copy(trash=(1..100).map {entry.copy(id="snapshot-$it")}))
        val ref=ContentRef(ContentKind.QUIZ,"quiz");val preview=RecoveryEngine.deletionOptions(full,ref,200)
        assertFalse(preview.trashAvailable);assertEquals("Trash is full.",preview.reason)
        assertThrows(IllegalArgumentException::class.java){RecoveryEngine.delete(full,ref,preview.version,200,"ordinary")}
        val removed=RecoveryEngine.deletePermanently(full,ref,preview.version,200,"explicit").pack
        assertEquals(full.workspace.trash,removed.workspace.trash);assertTrue(removed.quizzes.isEmpty())
    }
    @Test fun oversizedLibraryCanRemoveAReviewedSelectionWithoutNeedingATrashSizedCopy(){
        val text="x".repeat(80000);val p=StudyPack(subjects=listOf(Subject("large","Large subject")),notes=(1..280).map {Note("note-$it","large",title="Note $it",markdown=text)})
        Portability.validate(p);assertThrows(IllegalArgumentException::class.java){Portability.encode(p)}
        val ref=ContentRef(ContentKind.SUBJECT,"large");val preview=RecoveryEngine.deletionOptions(p,ref,200)
        assertFalse(preview.trashAvailable);assertEquals(setOf("large"),preview.export.subjectIds)
        val removed=RecoveryEngine.deletePermanently(p,ref,preview.version,200,"explicit").pack
        assertTrue(removed.subjects.isEmpty());assertTrue(removed.notes.isEmpty());Portability.encode(removed)
    }
    @Test fun permanentRemovalRejectsStaleVersionsAndOldReceiptsCannotDeleteRecreatedContent(){
        val p=pack();val ref=ContentRef(ContentKind.NOTE,"note");val preview=RecoveryEngine.deletionOptions(p,ref,200)
        val changed=p.copy(notes=p.notes.map {if(it.id=="note")it.copy(markdown="A later edit") else it})
        assertThrows(IllegalArgumentException::class.java){RecoveryEngine.deletePermanently(changed,ref,preview.version,200,"explicit")}
        val removed=RecoveryEngine.deletePermanently(p,ref,preview.version,200,"explicit").pack
        val recreated=removed.copy(notes=removed.notes+p.notes.single {it.id=="note"}.copy(markdown="Recreated"))
        val replay=RecoveryEngine.deletePermanently(recreated,ref,preview.version,201,"explicit")
        assertTrue(replay.reused);assertEquals(recreated,replay.pack)
        val child=RecoveryEngine.deletionOptions(p,ContentRef(ContentKind.QUESTION,"q2"),200)
        assertTrue(child.exportIncludesParent);assertEquals(setOf("quiz"),child.export.collectionIds)
        val unit=RecoveryEngine.deletionOptions(p,ContentRef(ContentKind.UNIT,"u"),200)
        assertEquals(setOf("u"),unit.export.chapterIds)
    }
}
