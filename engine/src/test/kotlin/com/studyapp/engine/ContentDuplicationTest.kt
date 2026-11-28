package com.studyapp.engine

import org.junit.Assert.*
import org.junit.Test

class ContentDuplicationTest {
    private val subject=Subject("s","Science")
    private val now=1000L
    private fun prepare(pack:StudyPack,ref:ContentRef)=ContentDuplication.prepare(pack,ref,"Copy",ContentDuplication.version(pack,ref),now)
    @Test fun quizCopiesRemapAllStructuredAnswersAndSharedPassageIds(){
        val context=QuestionContext("context","Passage","Read this")
        val choice=Question("choice","Pick",options=listOf(Option("a","A"),Option("b","B")),correctIds=setOf("b"),context=context,marking=Marking(2000,-500,100),hint="Hint")
        val matching=Question("match","Match",QuestionType.MATCHING,matching=MatchingSpec(listOf(Option("l1","Left"),Option("l2","Next")),listOf(Option("r1","Right"),Option("r2","Other")),mapOf("l1" to "r2","l2" to "r1")),context=context)
        val ordering=Question("order","Order",QuestionType.ORDERING,options=listOf(Option("o1","First"),Option("o2","Second")),correctOrder=listOf("o2","o1"))
        val blank=Question("blank","Fill",QuestionType.FILL_BLANKS,blanks=listOf(TextBlank("blank-id","Gap",listOf("Answer"))))
        val quiz=Quiz("quiz","s",title="Original",questions=listOf(choice,matching,ordering,blank),config=QuizConfig(shuffleQuestions=true))
        val attempt=QuizEngine.finish(QuizEngine.start(quiz,now=10),20)
        val p=StudyPack(subjects=listOf(subject),quizzes=listOf(quiz),attempts=listOf(attempt));val copy=prepare(p,ContentRef(ContentKind.QUIZ,quiz.id)).content
        val q=copy.quizzes.single();assertNotEquals(quiz.id,q.id);assertEquals(quiz.config,q.config);assertTrue(copy.attempts.isEmpty());assertEquals(attempt,p.attempts.single())
        assertEquals(q.questions[0].context,q.questions[1].context);assertNotEquals(context.id,q.questions[0].context!!.id)
        assertEquals("B",q.questions[0].options.single {it.id in q.questions[0].correctIds}.text);assertEquals(choice.marking,q.questions[0].marking)
        val m=q.questions[1].matching!!;assertEquals("Other",m.right.single {it.id==m.correct.getValue(m.left.first().id)}.text)
        assertEquals("Second",q.questions[2].options.single {it.id==q.questions[2].correctOrder.first()}.text)
        assertNotEquals(blank.blanks.single().id,q.questions[3].blanks.single().id);assertEquals(blank.blanks.single().accepted,q.questions[3].blanks.single().accepted)
        assertTrue(Grading.question(q.questions[0],Answer(selected=q.questions[0].correctIds),q.config).correct)
        assertTrue(Grading.question(q.questions[1],Answer(matches=q.questions[1].matching!!.correct),q.config).correct)
        assertTrue(Grading.question(q.questions[2],Answer(order=q.questions[2].correctOrder),q.config).correct)
        assertTrue(Grading.question(q.questions[3],Answer(blanks=mapOf(q.questions[3].blanks.single().id to "Answer")),q.config).correct)
        Portability.validate(copy)
    }
    @Test fun partialNativeGroupsKeepOnlyActiveVariantsAndPreserveTypedAudioFaces(){
        val asset=StudyAttachment("a".repeat(64),"Voice.wav","audio/wav",100,AttachmentKind.AUDIO,durationMs=10000)
        val cue=CardAudio(asset.id,1000,3000,"Clip")
        val source=NativeCardSource("group",NativeCardMode.CLOZE,"{{c1::Alpha}} {{c2::Beta}} {{c3::Gamma}}","Extra",typed=TypedRecall(listOf("Recall")),frontAudio=cue)
        val cards=NativeCards.generate(source).filter {it.native!!.variant!=2}
        val p=StudyPack(subjects=listOf(subject),decks=listOf(Deck("deck","s",title="D",cards=cards)),workspace=StudyWorkspace(attachments=listOf(asset)))
        val copy=prepare(p,ContentRef(ContentKind.DECK,"deck")).content;val cloned=copy.decks.single().cards
        assertEquals(listOf(1,3),cloned.map {it.native!!.variant});assertEquals(cards.map {it.front},cloned.map {it.front});assertTrue(cloned.map {it.id}.intersect(cards.map {it.id}.toSet()).isEmpty())
        assertEquals(1,cloned.map {it.native!!.groupId}.distinct().size);assertEquals(cue,cloned.last().frontAudio);assertEquals(source.typed,cloned.first().typed)
        assertTrue(copy.learningStates.isEmpty());assertEquals(listOf(asset),copy.workspace.attachments);Portability.validate(copy)
    }
    @Test fun authoredTagsAndOnlyInternalRelationshipsCopyWithoutPersonalMetadata(){
        val card=Flashcard("card","F","B");val d=Deck("deck","s",title="D",cards=listOf(card))
        val root=ContentRef(ContentKind.DECK,"deck");val child=ContentRef(ContentKind.CARD,"card");val outer=ContentRef(ContentKind.SUBJECT,"s")
        val k=KnowledgeState(tags=listOf(ContentTags(child,listOf("Exam"))),favourites=setOf(root),pins=listOf(child),recent=listOf(RecentContent(root,20)),relations=listOf(ContentRelation("inside",root,child).normalized(),ContentRelation("outside",root,outer).normalized()))
        val p=StudyPack(subjects=listOf(subject),decks=listOf(d),workspace=StudyWorkspace(knowledge=k));val copy=prepare(p,root).content
        assertEquals(listOf("Exam"),copy.workspace.knowledge.tags.single().tags);assertEquals(ContentRef(ContentKind.CARD,copy.decks.single().cards.single().id),copy.workspace.knowledge.tags.single().ref)
        assertEquals(1,copy.workspace.knowledge.relations.size);assertNotEquals("inside",copy.workspace.knowledge.relations.single().id)
        assertTrue(copy.workspace.knowledge.favourites.isEmpty());assertTrue(copy.workspace.knowledge.pins.isEmpty());assertTrue(copy.workspace.knowledge.recent.isEmpty());assertEquals(k,p.workspace.knowledge)
    }
    @Test fun notesAndQaKeepAuthoredContentWhileSourceVersionAndIdsGuardStaleCopies(){
        val note=Note("note","s",title="Note",markdown="[Self](note:note)",sheet=true,tags=listOf("Tag"),updatedAt=20)
        val bank=QaBank("qa","s",title="Bank",questions=listOf(RecallQuestion("prompt","Q","A",KeywordPolicy(required=listOf("Cell")))))
        val p=StudyPack(subjects=listOf(subject),notes=listOf(note),qaBanks=listOf(bank));val ref=ContentRef(ContentKind.NOTE,"note")
        val n=prepare(p,ref).content.notes.single();assertEquals(note.markdown,n.markdown);assertEquals(note.tags,n.tags);assertTrue(n.sheet);assertEquals(now,n.updatedAt)
        val q=prepare(p,ContentRef(ContentKind.QA_BANK,"qa")).content.qaBanks.single().questions.single();assertNotEquals("prompt",q.id);assertEquals(bank.questions.single().keywords,q.keywords)
        val version=ContentDuplication.version(p,ref)
        assertThrows(IllegalArgumentException::class.java){ContentDuplication.prepare(p.copy(notes=listOf(note.copy(markdown="New"))),ref,"Copy",version,now)}
        assertThrows(IllegalArgumentException::class.java){ContentDuplication.prepare(p,ref,"Copy",version,now){"note"}}
        assertThrows(IllegalArgumentException::class.java){ContentDuplication.prepare(p,ref," ",version,now)}
        val oldEvent=LearningEvent("event",LearningSnapshot("deleted","removed","s",LearningKind.NOTE,"Old","Prompt","Answer"),rating=Rating.GOOD,at=10,nextDueAt=null,scheduled=false)
        assertThrows(IllegalArgumentException::class.java){ContentDuplication.prepare(p.copy(learningEvents=listOf(oldEvent)),ref,"Copy",version,now){"deleted"}}
    }
    @Test fun importedAnkiCopiesFlattenProvenanceExplicitlyAndTenThousandCardsHaveFreshIdentities(){
        val model=AnkiModel("10","Basic",fields=listOf("F","B"),templates=listOf(AnkiTemplate("Card","{{F}}","{{B}}")))
        val note=AnkiNote("20","10","guid",listOf("F","B"));val raw=AnkiCardRecord("30","20","40",0,0,0,1,0,0,0,0,0,0)
        val archive=AnkiArchive("archive","Source","0".repeat(64),0,listOf(model),listOf(note),mapOf("card" to raw),mapOf("40" to "D"))
        val origin=AnkiCardOrigin("20",0,null,AnkiImport.hash("F"),AnkiImport.hash("B"))
        val p=StudyPack(subjects=listOf(subject),decks=listOf(Deck("deck","s",title="D",cards=listOf(Flashcard("card","F","B",ankiOrigin=origin)),ankiArchiveId="archive")),ankiArchives=listOf(archive))
        val plan=prepare(p,ContentRef(ContentKind.DECK,"deck"));assertTrue(plan.warnings.any {it.contains("Anki")});assertNull(plan.content.decks.single().ankiArchiveId);assertNull(plan.content.decks.single().cards.single().ankiOrigin);assertTrue(plan.content.ankiArchives.isEmpty());assertEquals(archive,p.ankiArchives.single())
        val large=StudyPack(subjects=listOf(subject),decks=listOf(Deck("large","s",title="Large",cards=(1..10000).map {Flashcard("c$it","F$it","B$it")})))
        val copy=prepare(large,ContentRef(ContentKind.DECK,"large")).content.decks.single()
        assertEquals(10000,copy.cards.size);assertEquals("B10000",copy.cards.last().back);assertTrue(copy.cards.map {it.id}.intersect(large.decks.single().cards.map {it.id}.toSet()).isEmpty())
    }
    @Test fun privateOperationReceiptsAreBoundedPortableAndNeverShared(){
        val ref=ContentRef(ContentKind.NOTE,"source")
        fun receipt(id:String,at:Long)=DuplicationReceipt(id,ref,"0".repeat(64),"Copy",ContentRef(ContentKind.NOTE,id),at)
        val old=(1..1000).map {receipt("copy$it",it.toLong())};val newest=receipt("rollback-clock",0)
        val retained=DuplicationReceipts.record(old,newest);assertEquals(1000,retained.size);assertEquals(newest,retained.last());assertFalse(retained.any {it.id=="copy1"})
        val p=StudyPack(subjects=listOf(subject),notes=listOf(Note("source","s",title="N")),workspace=StudyWorkspace(copies=retained))
        assertEquals(p,Portability.decode(Portability.encode(p)))
        assertTrue(SelectedBundle.select(p,BundleSelection(collectionIds=setOf("source"))).workspace.copies.isEmpty())
        assertEquals(retained,p.workspace.merge(StudyWorkspace()).copies)
    }
    @Test fun conflictingOperationRequestsAndMismatchedRootIdentitiesReject(){
        val r=DuplicationReceipt("copy",ContentRef(ContentKind.NOTE,"source"),"0".repeat(64),"Copy",ContentRef(ContentKind.NOTE,"copy"),100)
        r.validate();assertTrue(r.matches(r.source," Copy ",r.sourceVersion));assertFalse(r.matches(r.source,"Other",r.sourceVersion))
        assertThrows(IllegalArgumentException::class.java){DuplicationReceipts.record(listOf(r),r.copy(title="Other"))}
        assertThrows(IllegalArgumentException::class.java){r.copy(created=ContentRef(ContentKind.NOTE,"wrong")).validate()}
    }

    @Test fun retainedMissingReferencesCannotBeReassignedToANewCopy(){
        val ref=ContentRef(ContentKind.NOTE,"n");val ghost=ContentRef(ContentKind.DECK,"deleted-deck")
        val p=StudyPack(subjects=listOf(subject),notes=listOf(Note("n","s",title="N")),workspace=StudyWorkspace(knowledge=KnowledgeState(tags=listOf(ContentTags(ghost,listOf("Retained"))))))
        assertThrows(IllegalArgumentException::class.java){ContentDuplication.prepare(p,ref,"Copy",ContentDuplication.version(p,ref),now){ghost.id}}
    }

}
