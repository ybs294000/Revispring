package com.studyapp.engine

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException

class KnowledgeTest {
    private val subject=ContentRef(ContentKind.SUBJECT,"s")
    private val unit=ContentRef(ContentKind.UNIT,"u")
    private val note=ContentRef(ContentKind.NOTE,"n")
    private val card=ContentRef(ContentKind.CARD,"c")
    private val document=ContentRef(ContentKind.DOCUMENT,"doc")
    private fun pack():StudyPack {
        val pdf=StudyAttachment("a".repeat(64),"Study.pdf","application/pdf",10,AttachmentKind.PDF,pages=1)
        val audio=StudyAttachment("b".repeat(64),"Lecture.wav","audio/wav",10,AttachmentKind.AUDIO,durationMs=3000)
        return StudyPack(subjects=listOf(Subject("s","Science"),Subject("old","Archived",true)),chapters=listOf(Chapter("u","s","Cells")),
            quizzes=listOf(Quiz("q","s","u","Assessment",questions=listOf(Question("number","Find the numerical answer",QuestionType.NUMERICAL,numerical=NumericalSpec("42"))))),
            decks=listOf(Deck("d","s","u","Membranes",listOf(Flashcard("c","Explain diffusion","Particles move down a concentration gradient.","Passive transport")))),
            notes=listOf(Note("n","s","u","Diffusion","A café has a cell membrane. [Source](document:doc?page=1)",tags=listOf("Biology"),sourceIds=listOf("doc")),Note("other","s",title="Other note",markdown="Cell structure and a membrane are studied separately."),Note("archived","old",title="Old",markdown="Secret archived fact")),
            qaBanks=listOf(QaBank("bank","s","u","Recall",listOf(RecallQuestion("prompt","What is osmosis?","Water moves through a selectively permeable membrane.")))),
            workspace=StudyWorkspace(attachments=listOf(pdf,audio),documents=listOf(StudyDocument("doc","s","u","Book",pdf.id,annotations=listOf(PdfAnnotation("ann",0,PdfAnnotationKind.NOTE,text="Annotated mitochondria",createdAt=1)))),
                audioNotes=listOf(AudioNote("audio","s","u","Lecture",audio.id,bookmarks=listOf(AudioBookmark("bookmark",500,"Enzyme bookmark")),note="Listening recap about enzymes")),
                audioPlaylists=listOf(AudioPlaylist("playlist","s","u","Commute",listOf("audio"))),examinations=listOf(Examination("exam","Biology exam","s","2026-12-01",topics=listOf(SyllabusTopic("topic","Respiration"))))))
    }
    @Test fun typedReferencesDoNotAliasSubjectsAndNotesWithTheSameRawId() {
        val pack=StudyPack(subjects=listOf(Subject("same","Subject")),notes=listOf(Note("same","same",title="Note",markdown="Content")))
        Portability.validate(pack);val index=ContentIndex.build(pack)
        assertEquals(2,index.byRef.size);assertTrue(index.byRef.containsKey(ContentRef(ContentKind.SUBJECT,"same")));assertTrue(index.byRef.containsKey(ContentRef(ContentKind.NOTE,"same")))
    }
    @Test fun fullTextCoversAnswersHintsRecallsPdfAnnotationsAudioAndSyllabus() {
        val p=pack();Portability.validate(p);val index=ContentIndex.build(p)
        val cases=mapOf("42" to ContentKind.QUESTION,"gradient" to ContentKind.CARD,"passive transport" to ContentKind.CARD,"osmosis" to ContentKind.QA_PROMPT,"mitochondria" to ContentKind.DOCUMENT,"enzyme bookmark" to ContentKind.AUDIO,"respiration" to ContentKind.EXAM)
        cases.forEach {(query,kind)->assertTrue(query,index.search(query).hits.any {it.entry.ref.kind==kind})}
        assertTrue(index.search("Lecture").hits.any {it.entry.ref.kind==ContentKind.PLAYLIST})
    }
    @Test fun unicodeQuotedPhrasesAndLiteralTermsAreDeterministicAndTitleMatchesRankFirst() {
        val index=ContentIndex.build(pack())
        assertEquals(note,index.search("CAFE\u0301").hits.single().entry.ref)
        assertEquals(note,index.search("\"cell membrane\"").hits.single().entry.ref)
        assertEquals(note,index.search("diffusion").hits.first().entry.ref)
        assertThrows(IllegalArgumentException::class.java){index.search("\"unfinished")}
        val literal=ContentIndex.build(StudyPack(notes=listOf(Note("literal","s",title="Symbols",markdown="Literal a.+b is text."))))
        assertEquals(1,literal.search("a.+b").total);assertEquals(0,literal.search("a.*b").total)
    }
    @Test fun archivedAndScopeFiltersNeverLeakOtherSubjectsOrChapters() {
        val index=ContentIndex.build(pack())
        assertEquals(0,index.search("secret").total);assertEquals(1,index.search("secret",includeArchived=true).total)
        assertEquals(0,index.search("gradient",subject="old",includeArchived=true).total)
        assertTrue(index.search("",unit="u").hits.all {it.entry.unitId=="u"})
        val scoped=ContentIndex.build(pack(),"s","u");assertFalse(scoped.byRef.containsKey(ContentRef(ContentKind.NOTE,"other")));assertTrue(scoped.byRef.containsKey(unit));assertTrue(scoped.byRef.containsKey(card))
    }
    @Test fun directAndInheritedTagsRemainDistinctAndCaseNormalized() {
        val p=pack().let {it.copy(workspace=it.workspace.copy(knowledge=KnowledgeState(tags=listOf(ContentTags(subject,listOf("Science")),ContentTags(unit,listOf("Exam")),ContentTags(ContentRef(ContentKind.DECK,"d"),listOf("Difficult"))))))}
        val index=ContentIndex.build(p)
        assertEquals(setOf("Science","Exam","Difficult"),index.byRef.getValue(card).tags.toSet())
        assertEquals(listOf("Biology"),ContentCatalog.ownTags(p,note))
        assertEquals(note,index.search("",tags=setOf("science","BIOLOGY")).hits.single().entry.ref)
        assertEquals(listOf("Biology","Cells"),KnowledgeTags.clean(listOf(" Biology ","biology","Cells","Ｃｅｌｌｓ")))
    }
    @Test fun tagEditsPreserveUnrelatedDefinitionsAndRejectStaleOrMissingSources() {
        val p=pack();val updated=KnowledgeEdits.tags(p,note,listOf("Biology"),listOf(" New ","new"),100)
        assertEquals(listOf("New"),updated.notes.first().tags);assertEquals(p.notes.first().markdown,updated.notes.first().markdown);assertEquals(p.workspace,updated.workspace)
        assertThrows(IllegalArgumentException::class.java){KnowledgeEdits.tags(updated,note,listOf("Biology"),listOf("Old"),101)}
        assertThrows(IllegalArgumentException::class.java){KnowledgeEdits.tags(p,ContentRef(ContentKind.NOTE,"missing"),emptyList(),listOf("X"),100)}
        val changed=KnowledgeEdits.tags(p,card,emptyList(),listOf("Cell"),100);assertEquals(p.decks,changed.decks);assertEquals(listOf("Cell"),ContentCatalog.ownTags(changed,card))
    }
    @Test fun backlinksUseSanitizedRenderedLinksAndPreserveUnresolvedTargets() {
        val p=pack().copy(notes=pack().notes+Note("links","s",title="Links",markdown="[Source](note:n)\n\n`[Example](note:fake)`\n\n[Missing](note:missing)"))
        val index=ContentIndex.build(p);val link=ContentRef(ContentKind.NOTE,"links")
        assertTrue(index.edges.any {it.from==link && it.to==note && it.authored});assertFalse(index.edges.any {it.to.id=="fake"})
        assertTrue(index.edges.any {it.to==ContentRef(ContentKind.NOTE,"missing")});assertTrue(index.related(note).any {it.ref==link})
        assertTrue(index.edges.any {it.from==note && it.to==document && it.label=="Created from"})
    }
    @Test fun executableHtmlIsNotIndexedAndImageDescriptionsAndMathRemainSearchable() {
        val p=StudyPack(notes=listOf(Note("n","s",title="Rich",markdown="<p>Visible</p><script>hidden_secret</script>\n\n![Mitochondrion](media:${"a".repeat(64)})\n\n\\(x^2\\)")))
        val index=ContentIndex.build(p);assertEquals(0,index.search("hidden_secret").total);assertEquals(1,index.search("Mitochondrion").total);assertEquals(1,index.search("x^2").total)
    }
    @Test fun favouritesAndOrderedPinsAreCompareAndSetAndDoNotChangeProgress() {
        val p=pack();val state=KnowledgeEdits.favourite(p,note,false,true);assertTrue(note in state.favourites)
        val next=p.copy(workspace=p.workspace.copy(knowledge=state));assertThrows(IllegalArgumentException::class.java){KnowledgeEdits.favourite(next,note,false,true)}
        val pinned=KnowledgeEdits.pin(next,note,false,true);assertEquals(listOf(note),pinned.pins)
        assertEquals(p.decks,next.decks);assertEquals(p.learningStates,next.learningStates)
        val full=next.copy(workspace=next.workspace.copy(knowledge=state.copy(pins=(1..50).map {ContentRef(ContentKind.NOTE,"old$it")})))
        assertThrows(IllegalArgumentException::class.java){KnowledgeEdits.pin(full,note,false,true)}
    }
    @Test fun recentContentIsBoundedDeduplicatedAndSurvivesClockRollback() {
        var p=pack()
        for(i in 1..110){p=p.copy(notes=p.notes+Note("n$i","s",title="N$i"));p=p.copy(workspace=p.workspace.copy(knowledge=KnowledgeEdits.opened(p,ContentRef(ContentKind.NOTE,"n$i"),i.toLong())))}
        assertEquals(100,p.workspace.knowledge.recent.size)
        val next=KnowledgeEdits.opened(p,note,1);assertEquals(note,next.recent.first().ref);assertEquals(100,next.recent.size)
        val again=p.copy(workspace=p.workspace.copy(knowledge=next));assertEquals(1,KnowledgeEdits.opened(again,note,2).recent.count {it.ref==note})
    }
    @Test fun relationshipsAreCanonicalStaleSafeAndRejectDuplicatePairs() {
        val p=pack();val relation=ContentRelation("r",note,card).normalized();val state=KnowledgeEdits.relation(p,null,relation)
        val next=p.copy(workspace=p.workspace.copy(knowledge=state));assertTrue(ContentIndex.build(next).related(note).any {it.ref==card})
        assertThrows(IllegalArgumentException::class.java){KnowledgeEdits.relation(next,null,relation.copy(label="Changed"))}
        assertThrows(IllegalArgumentException::class.java){KnowledgeEdits.relation(next,null,relation.copy(id="duplicate"))}
        assertTrue(KnowledgeEdits.relation(next,relation,null).relations.isEmpty())
        assertThrows(IllegalArgumentException::class.java){KnowledgeEdits.relation(p,null,relation.copy(to=relation.from))}
    }
    @Test fun fullBackupMergePreservesKnowledgeAndRejectsConflictingTags() {
        val knowledge=KnowledgeState(tags=listOf(ContentTags(card,listOf("Cells"))),favourites=setOf(note),pins=listOf(note),recent=listOf(RecentContent(note,100)))
        val p=pack().let {it.copy(workspace=it.workspace.copy(knowledge=knowledge))};assertEquals(p,Portability.decode(Portability.encode(p)))
        assertEquals(knowledge,knowledge.merge(knowledge));assertEquals(knowledge,p.workspace.merge(StudyWorkspace()).knowledge)
        assertThrows(IllegalArgumentException::class.java){knowledge.merge(knowledge.copy(tags=listOf(ContentTags(card,listOf("Other")))))}
        val shared=SelectedBundle.select(p,BundleSelection(subjectIds=setOf("s"))).workspace.knowledge
        assertEquals(knowledge.tags,shared.tags);assertTrue(shared.favourites.isEmpty());assertTrue(shared.pins.isEmpty());assertTrue(shared.recent.isEmpty())
    }
    @Test fun paginationAndGraphAreBoundedAndCancellationReturnsNoPartialIndex() {
        val index=ContentIndex.build(pack());val first=index.search("",limit=2);val second=index.search("",offset=2,limit=2)
        assertEquals(first.total,second.total);assertTrue(first.hits.map {it.entry.ref}.intersect(second.hits.map {it.entry.ref}.toSet()).isEmpty())
        val graph=index.graph(subject,3);assertTrue(graph.nodes.size<=3);assertTrue(graph.edges.all {e->graph.nodes.any {it.ref==e.from} && graph.nodes.any {it.ref==e.to}})
        assertThrows(CancellationException::class.java){ContentIndex.build(pack()){throw CancellationException()}}
        assertThrows(CancellationException::class.java){index.search(""){throw CancellationException()}}
    }
    @Test fun tenThousandCardSearchIncludesTheLastAnswerAndHasNoSilentIndexTruncation() {
        val cards=(1..10000).map {Flashcard("card$it","Front $it",if(it==10000)"Last unique answer" else "Answer $it")}
        val p=StudyPack(subjects=listOf(Subject("s","S")),decks=listOf(Deck("d","s",title="Large",cards=cards)))
        Portability.validate(p);assertEquals("card10000",ContentIndex.build(p).search("unique answer").hits.single().entry.ref.id)
        val text="x".repeat(80000);val large=StudyPack(subjects=listOf(Subject("s","S")),notes=(1..260).map {Note("n$it","s",title="N$it",markdown=text)})
        assertThrows(IllegalArgumentException::class.java){ContentIndex.build(large)}
    }
    @Test fun sharedTagGraphsRemainConnectedAndReportAllOmittedNeighbors() {
        val notes=(1..150).map {Note("n$it","s",title="Note $it",tags=listOf("Topic"))}
        val index=ContentIndex.build(StudyPack(subjects=listOf(Subject("s","S")),notes=notes))
        val graph=index.graph(ContentRef(ContentKind.NOTE,"n1"),4)
        assertEquals(4,graph.nodes.size);assertEquals(147,graph.omitted) // 149 tag peers and the subject parent.
        assertTrue(graph.nodes.drop(1).all {node->graph.edges.any {it.from==graph.nodes.first().ref && it.to==node.ref}})
    }
    @Test fun unavailableShortcutCleanupPreservesRestoredSourcesAndAuthoredMetadata() {
        val restored=note;val missing=ContentRef(ContentKind.NOTE,"gone");val newlyMissing=ContentRef(ContentKind.CARD,"later")
        val authored=ContentTags(missing,listOf("Keep for recovery"))
        // Notes use their own authored tags, so model retained metadata on a missing deck instead.
        val tag=authored.copy(ref=ContentRef(ContentKind.DECK,"deleted-deck"))
        val relation=ContentRelation("lost-link",missing,restored).normalized()
        val old=KnowledgeState(tags=listOf(tag),favourites=setOf(restored,missing,newlyMissing),pins=listOf(missing,restored),recent=listOf(RecentContent(missing,1),RecentContent(restored,2)),relations=listOf(relation))
        val p=pack().let {it.copy(workspace=it.workspace.copy(knowledge=old))}
        val cleaned=KnowledgeEdits.removeUnavailableShortcuts(p,setOf(restored,missing))
        assertEquals(setOf(restored,newlyMissing),cleaned.favourites);assertEquals(listOf(restored),cleaned.pins)
        assertEquals(listOf(RecentContent(restored,2)),cleaned.recent);assertEquals(old.tags,cleaned.tags);assertEquals(old.relations,cleaned.relations)
        assertEquals(cleaned,KnowledgeEdits.removeUnavailableShortcuts(p.copy(workspace=p.workspace.copy(knowledge=cleaned)),setOf(missing)))
    }

    @Test fun sharingWarnsOnlyForRelevantAuthoredMetadataAndPreservesItInNativeSelections(){
        val p=pack();val refs=setOf(card)
        assertTrue(KnowledgeTransfer.warnings(p,refs).isEmpty())
        val relation=ContentRelation("external",card,note).normalized()
        val k=KnowledgeState(tags=listOf(ContentTags(card,listOf("Exam"))),favourites=setOf(card),relations=listOf(relation))
        val tagged=p.copy(workspace=p.workspace.copy(knowledge=k))
        assertTrue(KnowledgeTransfer.warnings(tagged,refs).isNotEmpty())
        assertTrue(KnowledgeTransfer.warnings(tagged,setOf(ContentRef(ContentKind.DECK,"unrelated"))).isEmpty())
        val shared=SelectedBundle.select(tagged,BundleSelection(collectionIds=setOf("d")))
        assertEquals(k.tags,shared.workspace.knowledge.tags);assertTrue(shared.workspace.knowledge.favourites.isEmpty());assertTrue(shared.workspace.knowledge.relations.isEmpty())
        val both=SelectedBundle.select(tagged,BundleSelection(collectionIds=setOf("d","n")))
        assertEquals(k.relations,both.workspace.knowledge.relations)
    }

}
