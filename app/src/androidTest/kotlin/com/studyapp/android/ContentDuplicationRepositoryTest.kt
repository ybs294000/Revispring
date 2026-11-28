package com.studyapp.android

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.data.*
import com.studyapp.engine.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class ContentDuplicationRepositoryTest {
    private lateinit var db:StudyDatabase;private lateinit var repo:StudyRepository;private lateinit var content:ContentRepository
    @Before fun setup():Unit=runBlocking {
        db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),StudyDatabase::class.java).build();repo=StudyRepository(db);content=ContentRepository(db,repo)
        repo.save(Subject("s","Science"));repo.save(Chapter("u","s","Cells"));content.save(Note("n","s","u","Original","Membrane transport",tags=listOf("Biology")),100)
    }
    @After fun close(){db.close()}
    @Test fun noteCopyStartsFreshAndPortableRestoreKeepsOriginalHistory():Unit=runBlocking {
        content.rate("n",Rating.GOOD,"Recall",false,null,"event",Preferences(),200)
        val before=repo.snapshot();val ref=ContentRef(ContentKind.NOTE,"n");val preview=content.duplicationPreview(ref)
        val plan=content.duplicate(ref,"New note",preview.version,300)
        val after=repo.snapshot();assertEquals(before.learningEvents,after.learningEvents);assertEquals(before.learningStates,after.learningStates.filter {it.itemId=="n"})
        val copied=after.notes.single {it.id==plan.created.id};assertEquals("Membrane transport",copied.markdown);assertEquals(listOf("Biology"),copied.tags);assertEquals("u",copied.chapterId)
        val schedule=after.learningStates.single {it.itemId==copied.id};assertEquals(300L,schedule.dueAt);assertEquals(0,schedule.repetitions);assertNull(schedule.lastReviewedAt)
        val target=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),StudyDatabase::class.java).build()
        try{val restored=StudyRepository(target);restored.import(Portability.decode(Portability.encode(after)));assertEquals(after,restored.snapshot())}finally{target.close()}
    }
    @Test fun changedOrRemovedSourceRejectsWithoutPartiallyCreatingData():Unit=runBlocking {
        val ref=ContentRef(ContentKind.NOTE,"n");val preview=content.duplicationPreview(ref)
        content.save(repo.snapshot().notes.single().copy(markdown="Edited"),200);val edited=repo.snapshot()
        try{content.duplicate(ref,"Copy",preview.version,300);fail()}catch(_:IllegalArgumentException){}
        assertEquals(edited,repo.snapshot());content.delete(LearningKind.NOTE,"n");val removed=repo.snapshot()
        try{content.duplicate(ref,"Copy",preview.version,400);fail()}catch(_:IllegalArgumentException){}
        assertEquals(removed,repo.snapshot())
    }
    @Test fun partialNativeAudioGroupsAndTagsCopyWithoutOriginalPersonalState():Unit=runBlocking {
        val asset=StudyAttachment("a".repeat(64),"Voice.wav","audio/wav",100,AttachmentKind.AUDIO,durationMs=10000)
        WorkspaceRepository(db,repo).update {it.copy(attachments=listOf(asset))}
        val source=NativeCardSource("group",NativeCardMode.CLOZE,"{{c1::Cell}} {{c2::ATP}} {{c3::Energy}}","Extra",typed=TypedRecall(listOf("Recall")),frontAudio=CardAudio(asset.id,1000,3000,"Cue"))
        val cards=NativeCards.generate(source).filter {it.native!!.variant!=2};content.save(Deck("d","s","u","Deck",cards),100)
        val k=KnowledgeRepository(db,repo,content);val ref=ContentRef(ContentKind.DECK,"d");k.favourite(ref,false,true);k.tags(ContentRef(ContentKind.CARD,cards.last().id),emptyList(),listOf("Exam"),200)
        val original=repo.snapshot();val plan=content.duplicate(ref,"Deck copy",content.duplicationPreview(ref).version,300);val after=repo.snapshot()
        val copy=after.decks.single {it.id==plan.created.id};assertEquals(listOf(1,3),copy.cards.map {it.native!!.variant});assertEquals(cards.map {it.frontAudio},copy.cards.map {it.frontAudio})
        assertEquals(setOf(ref),after.workspace.knowledge.favourites);assertEquals(listOf("Exam"),ContentCatalog.ownTags(after,ContentRef(ContentKind.CARD,copy.cards.last().id)))
        assertEquals(original.learningStates,after.learningStates.filter {it.sourceId!=copy.id});assertTrue(after.learningStates.filter {it.sourceId==copy.id}.all {it.repetitions==0 && it.dueAt==300L})
        Portability.validate(after)
    }
    @Test fun retryAfterFileDatabaseReopenReturnsTheSameCopyAndChecksRequestIdentity():Unit=runBlocking {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>();val name="duplication-reopen-${newId()}.db"
        val firstDb=Room.databaseBuilder(context,StudyDatabase::class.java,name).build();var open:StudyDatabase?=firstDb
        try {
            val firstRepo=StudyRepository(firstDb);val firstContent=ContentRepository(firstDb,firstRepo)
            firstRepo.save(Subject("s","Science"));firstContent.save(Note("n","s",title="Original",markdown="Body"),100)
            val ref=ContentRef(ContentKind.NOTE,"n");val preview=firstContent.duplicationPreview(ref)
            val first=firstContent.duplicate(ref,"Copy",preview.version,200,"operation")
            firstContent.save(firstRepo.snapshot().notes.single {it.id=="n"}.copy(markdown="Changed later"),300)
            val before=firstRepo.snapshot();firstDb.close();open=null
            val reopenedDb=Room.databaseBuilder(context,StudyDatabase::class.java,name).build();open=reopenedDb
            val reopenedRepo=StudyRepository(reopenedDb);val reopened=ContentRepository(reopenedDb,reopenedRepo)
            val retry=reopened.duplicate(ref,"Copy",preview.version,400,"operation");assertTrue(retry.reused);assertEquals(first.created,retry.created);assertEquals(before,reopenedRepo.snapshot())
            try{reopened.duplicate(ref,"Different name",preview.version,500,"operation");fail()}catch(_:IllegalArgumentException){}
            assertEquals(before,reopenedRepo.snapshot());reopened.delete(LearningKind.NOTE,first.created.id)
            val removed=reopenedRepo.snapshot();try{reopened.duplicate(ref,"Copy",preview.version,600,"operation");fail()}catch(_:IllegalArgumentException){}
            assertEquals(removed,reopenedRepo.snapshot())
        }finally{open?.close();check(name.matches(Regex("duplication-reopen-[a-f0-9-]+\\.db")));context.deleteDatabase(name)}
    }
    @Test fun metadataLimitFailureRollsBackCopiedDefinitionSchedulesAndReceipt():Unit=runBlocking {
        content.save(QaBank("qa","s","u","Bank",listOf(RecallQuestion("prompt","Q","A"))),100)
        val refs=listOf(ContentTags(ContentRef(ContentKind.QA_BANK,"qa"),listOf("Tag")))+(1..9999).map {ContentTags(ContentRef(ContentKind.DECK,"gone$it"),listOf("Tag"))}
        WorkspaceRepository(db,repo).update {it.copy(knowledge=KnowledgeState(tags=refs))}
        val before=repo.snapshot();val ref=ContentRef(ContentKind.QA_BANK,"qa")
        try{content.duplicate(ref,"Copy",content.duplicationPreview(ref).version,200,"failed-operation");fail()}catch(_:IllegalArgumentException){}
        assertEquals(before,repo.snapshot());assertTrue(repo.snapshot().workspace.copies.isEmpty())
    }

}
