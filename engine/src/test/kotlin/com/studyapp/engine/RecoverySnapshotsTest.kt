package com.studyapp.engine

import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class RecoverySnapshotsTest {
    private val subject=Subject("s","Science")
    private val asset=StudyAttachment("a".repeat(64),"Voice.wav","audio/wav",100,AttachmentKind.AUDIO,durationMs=10000)
    private val pdf=StudyAttachment("b".repeat(64),"Notes.pdf","application/pdf",100,AttachmentKind.PDF,pages=2)
    internal fun pack():StudyPack {
        val context=QuestionContext("passage","Read","A shared passage")
        val questions=(1..2).map {Question("q$it","Question $it",options=listOf(Option("a$it","A"),Option("b$it","B")),correctIds=setOf("a$it"),context=context)}
        val quiz=Quiz("quiz","s","u","Quiz",questions=questions)
        val cards=NativeCards.generate(NativeCardSource("group",NativeCardMode.CLOZE,"{{c1::Cell}} {{c2::ATP}}","Extra",frontAudio=CardAudio(asset.id,1000,3000,"Cue")))
        val note=Note("note","s","u","Note","![Diagram](media:${"c".repeat(64)})",tags=listOf("Biology"),updatedAt=10)
        val states=cards.map {LearningState(it.id,"deck",LearningKind.FLASHCARD,1000,4,2500,2,0,100)}+LearningState("note","note",LearningKind.NOTE,1100)+LearningState("prompt","qa",LearningKind.QA,1200)
        return StudyPack(subjects=listOf(subject,Subject("other","Other")),chapters=listOf(Chapter("u","s","Cells")),quizzes=listOf(quiz),decks=listOf(Deck("deck","s","u","Deck",cards)),notes=listOf(note,Note("other-note","other",title="Other note")),qaBanks=listOf(QaBank("qa","s","u","Q&A",listOf(RecallQuestion("prompt","Q","A")))),learningStates=states,reviews=listOf(ReviewState("q1","quiz",1000)),
            attempts=listOf(QuizEngine.finish(QuizEngine.start(quiz,now=10),20)),reviewLogs=listOf(ReviewLog("log","q1",20,Rating.GOOD,1000,"QUIZ")),
            recallPolicies=listOf(RecallPolicy(RecallScope(RecallScopeKind.TYPE,"FLASHCARD"),included=false),RecallPolicy(RecallScope(RecallScopeKind.UNIT,"u"),paused=true),RecallPolicy(RecallScope(RecallScopeKind.CARD,cards.last().id),notifications=false)),
            workspace=StudyWorkspace(attachments=listOf(asset,pdf),audioNotes=listOf(AudioNote("audio","s","u","Audio",asset.id,listOf(AudioBookmark("mark",1000,"Stop")),2000,"Listening notes")),audioPlaylists=listOf(AudioPlaylist("playlist","s","u","Playlist",listOf("audio"))),documents=listOf(StudyDocument("document","s","u","PDF",pdf.id,1,bookmarks=listOf(PdfBookmark("bookmark",1,"Later")))),examinations=listOf(Examination(id="exam",subjectId="s",title="Exam",date="2026-12-01",topics=listOf(SyllabusTopic("topic","Cells","u",completedPercent=35)))))
        ).also(Portability::validate)
    }
    private fun capture(p:StudyPack,ref:ContentRef)=RecoverySnapshots.capture(p,ref,200,"snapshot")
    @Test fun everyExistingContentKindHasAStructuredRoundTrippableSnapshot(){
        val p=pack();val roots=listOf(ContentRef(ContentKind.SUBJECT,"s"),ContentRef(ContentKind.UNIT,"u"),ContentRef(ContentKind.QUIZ,"quiz"),ContentRef(ContentKind.QUESTION,"q2"),ContentRef(ContentKind.DECK,"deck"),ContentRef(ContentKind.CARD,p.decks.single().cards.last().id),ContentRef(ContentKind.NOTE,"note"),ContentRef(ContentKind.QA_BANK,"qa"),ContentRef(ContentKind.QA_PROMPT,"prompt"),ContentRef(ContentKind.AUDIO,"audio"),ContentRef(ContentKind.PLAYLIST,"playlist"),ContentRef(ContentKind.DOCUMENT,"document"),ContentRef(ContentKind.EXAM,"exam"))
        for(root in roots){val snapshot=capture(p,root);val restored=Portability.json.decodeFromString<RecoverySnapshot>(Portability.json.encodeToString(snapshot));assertEquals(snapshot,restored);restored.validate(p.ankiArchives,p.workspace.attachments);assertTrue(root in snapshot.removed)}
    }
    @Test fun subjectSnapshotKeepsOwnDefinitionsSchedulesAndPoliciesWithoutDuplicatingHistory(){
        val p=pack();val s=capture(p,ContentRef(ContentKind.SUBJECT,"s"));val reconstructed=s.content.asPack(p.ankiArchives,p.workspace.attachments,s.reviews,s.states,s.policies)
        assertFalse(s.removed.any {it.id=="other" || it.id=="other-note"});assertEquals(p.notes.first(),s.content.notes.single())
        assertEquals(p.learningStates,s.states);assertEquals(p.reviews,s.reviews);assertFalse(s.policies.any {it.scope.kind==RecallScopeKind.TYPE})
        assertTrue(reconstructed.attempts.isEmpty());assertTrue(reconstructed.learningEvents.isEmpty());assertTrue(reconstructed.reviewLogs.isEmpty());assertTrue(reconstructed.workspace.assessments.isEmpty())
        assertEquals(p.workspace.documents,s.content.documents);assertEquals(p.workspace.audioNotes,s.content.audioNotes)
    }
    @Test fun unitCapturesLocationGuardsInsteadOfCopyingLiveContentAndIgnoresPlaybackProgress(){
        val p=pack();val s=capture(p,ContentRef(ContentKind.UNIT,"u"));val after=RecoveryDefinitions.detachUnit(p,"u")
        assertTrue(s.content.notes.isEmpty());assertTrue(s.content.decks.isEmpty());assertEquals(setOf(ContentRef(ContentKind.UNIT,"u")),s.removed)
        assertEquals(8,s.detached.size);assertEquals(setOf("topic"),s.detached.single {it.ref.kind==ContentKind.EXAM}.topicIds)
        for(item in s.detached)assertEquals(item.afterVersion,RecoveryDefinitions.version(after,item.ref))
        val moved=after.copy(notes=after.notes.map {if(it.id=="note")it.copy(markdown="New work") else it},workspace=after.workspace.copy(audioNotes=after.workspace.audioNotes.map {it.copy(resumeMs=9000)},documents=after.workspace.documents.map {it.copy(lastPage=0)}))
        assertNotEquals(s.detached.single {it.ref.kind==ContentKind.NOTE}.afterVersion,RecoveryDefinitions.version(moved,ContentRef(ContentKind.NOTE,"note")))
        assertEquals(s.detached.single {it.ref.kind==ContentKind.AUDIO}.afterVersion,RecoveryDefinitions.version(moved,ContentRef(ContentKind.AUDIO,"audio")))
        assertEquals(s.detached.single {it.ref.kind==ContentKind.DOCUMENT}.afterVersion,RecoveryDefinitions.version(moved,ContentRef(ContentKind.DOCUMENT,"document")))
        Portability.validate(after)
    }
    @Test fun childCardRetainsNativeSourceAudioAndItsOriginalPositionWithoutCopyingSiblings(){
        val p=pack();val card=p.decks.single().cards.last();val s=capture(p,ContentRef(ContentKind.CARD,card.id))
        assertEquals(ContentRef(ContentKind.DECK,"deck"),s.parent);assertEquals(1,s.position);assertEquals(listOf(card),s.content.decks.single().cards);assertEquals(listOf(p.learningStates.first {it.itemId==card.id}),s.states)
        assertEquals(card.native,s.content.decks.single().cards.single().native);assertEquals(card.frontAudio,s.content.decks.single().cards.single().frontAudio)
        assertEquals(listOf(asset),s.content.asPack(p.ankiArchives,p.workspace.attachments).workspace.attachments)
    }
    @Test fun audioDeletionRecordsPlaylistPatchAndPlaylistDependenciesDoNotDuplicateListeningNotes(){
        val p=pack();val audio=capture(p,ContentRef(ContentKind.AUDIO,"audio"));val patch=audio.playlistPatches.single()
        assertEquals(p.workspace.audioPlaylists.single(),patch.before)
        val after=p.copy(workspace=p.workspace.copy(audioPlaylists=listOf(patch.before.copy(trackIds=emptyList()))))
        assertEquals(patch.afterVersion,RecoveryDefinitions.version(after,ContentRef(ContentKind.PLAYLIST,"playlist")))
        val playlist=capture(p,ContentRef(ContentKind.PLAYLIST,"playlist"));assertEquals(setOf(ContentRef(ContentKind.PLAYLIST,"playlist")),playlist.removed)
        assertTrue(playlist.content.audioNotes.single().note.isEmpty());assertTrue(playlist.content.audioNotes.single().bookmarks.isEmpty());assertEquals(asset.id,playlist.content.audioNotes.single().assetId)
        assertEquals("Listening notes",p.workspace.audioNotes.single().note)
    }
    @Test fun malformedScopesParentsSchedulesAndMissingAssetsReject(){
        val p=pack();val s=capture(p,ContentRef(ContentKind.NOTE,"note"))
        val malformed=listOf(s.copy(removed=s.removed+ContentRef(ContentKind.SUBJECT,"s")),s.copy(parent=ContentRef(ContentKind.SUBJECT,"s")),s.copy(content=s.content.copy(decks=p.decks)),s.copy(content=s.content.copy(subject=Subject("wrong","Wrong"))),s.copy(states=p.learningStates))
        malformed.forEach {bad->assertThrows(IllegalArgumentException::class.java){bad.validate(p.ankiArchives,p.workspace.attachments)}}
        val card=capture(p,ContentRef(ContentKind.DECK,"deck"));assertThrows(IllegalArgumentException::class.java){card.validate(emptyList(),emptyList())}
        assertThrows(IllegalArgumentException::class.java){capture(p,ContentRef(ContentKind.NOTE,"missing"))}
    }
    @Test fun originalAnkiArchivesAreReferencedAndValidatedWithoutRepeatingTheirHiddenFields(){
        val p=pack();val model=AnkiModel("10","Basic",fields=listOf("F","B","Extra"),templates=listOf(AnkiTemplate("Card","{{F}}","{{B}}")))
        val note=AnkiNote("20","10","guid",listOf("F","B","Private unused original field"));val raw=AnkiCardRecord("30","20","40",0,0,0,1,0,0,0,0,0,0)
        val archive=AnkiArchive("archive","Source","0".repeat(64),0,listOf(model),listOf(note),mapOf("imported-card" to raw),mapOf("40" to "Imported"))
        val imported=Deck("imported","s","u","Imported",listOf(Flashcard("imported-card","F","B",ankiOrigin=AnkiCardOrigin("20",0,null,AnkiImport.hash("F"),AnkiImport.hash("B")))),"archive")
        val source=p.copy(decks=p.decks+imported,ankiArchives=listOf(archive));val s=capture(source,ContentRef(ContentKind.DECK,"imported"))
        assertEquals(imported,s.content.decks.single());assertFalse(Portability.json.encodeToString(s).contains("Private unused original field"))
        assertThrows(IllegalArgumentException::class.java){s.validate(emptyList(),source.workspace.attachments)}
        assertEquals(listOf(archive),s.content.asPack(source.ankiArchives,source.workspace.attachments).ankiArchives)
    }
    @Test fun previewVersionTracksDefinitionsAndScopeButNotHistoryOrTransportChanges(){
        val p=pack();val ref=ContentRef(ContentKind.SUBJECT,"s");val original=capture(p,ref).definitionVersion()
        val progress=p.copy(reviews=p.reviews.map {it.copy(dueAt=9999)},workspace=p.workspace.copy(audioNotes=p.workspace.audioNotes.map {it.copy(resumeMs=5000)},documents=p.workspace.documents.map {it.copy(lastPage=0)},examinations=p.workspace.examinations.map {it.copy(topics=it.topics.map {t->t.copy(completedPercent=80)})}))
        assertEquals(original,RecoverySnapshots.capture(progress,ref,300,"other-snapshot").definitionVersion())
        assertEquals(original,capture(p.copy(notes=p.notes.reversed()),ref).definitionVersion())
        assertNotEquals(original,capture(p.copy(notes=p.notes.map {if(it.id=="note")it.copy(markdown="Changed") else it}),ref).definitionVersion())
        assertNotEquals(original,capture(p.copy(notes=p.notes+Note("new","s",title="New")),ref).definitionVersion())
    }
}
