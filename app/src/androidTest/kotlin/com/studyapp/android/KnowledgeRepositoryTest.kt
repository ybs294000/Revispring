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

@RunWith(AndroidJUnit4::class) class KnowledgeRepositoryTest {
    private lateinit var db:StudyDatabase
    private lateinit var repo:StudyRepository
    private lateinit var content:ContentRepository
    private lateinit var knowledge:KnowledgeRepository
    private val note=ContentRef(ContentKind.NOTE,"n")
    private val unit=ContentRef(ContentKind.UNIT,"u")
    @Before fun setup():Unit=runBlocking {
        db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),StudyDatabase::class.java).build()
        repo=StudyRepository(db);content=ContentRepository(db,repo);knowledge=KnowledgeRepository(db,repo,content)
        repo.save(Subject("s","Science"));repo.save(Chapter("u","s","Cells"));content.save(Note("n","s","u","Recall","Cell transport",tags=listOf("Old")),100)
    }
    @After fun close(){db.close()}
    @Test fun metadataEditsAreAtomicPreserveSchedulesAndRejectStaleTags():Unit=runBlocking {
        val original=repo.snapshot()
        knowledge.tags(note,listOf("Old"),listOf("Biology"),200);knowledge.tags(unit,emptyList(),listOf("Exam"),201)
        knowledge.favourite(note,false,true);knowledge.pin(note,false,true);knowledge.opened(note,300)
        val current=repo.snapshot();assertEquals(original.learningStates,current.learningStates);assertEquals(original.notes.single().markdown,current.notes.single().markdown)
        assertEquals(listOf("Biology"),current.notes.single().tags);assertEquals(setOf("Exam","Biology"),ContentIndex.build(current).byRef.getValue(note).tags.toSet())
        try{knowledge.tags(note,listOf("Old"),listOf("Stale"),400);fail()}catch(_:IllegalArgumentException){}
        assertEquals(current,repo.snapshot())
    }
    @Test fun relationFailuresAndMissingSourcesRollBackWithoutOverwritingOtherMetadata():Unit=runBlocking {
        val relation=ContentRelation("relation",note,unit).normalized();knowledge.relation(null,relation)
        val before=repo.snapshot()
        try{knowledge.relation(null,relation.copy(label="Stale"));fail()}catch(_:IllegalArgumentException){}
        try{knowledge.relation(null,ContentRelation("missing",note,ContentRef(ContentKind.NOTE,"absent")));fail()}catch(_:IllegalArgumentException){}
        assertEquals(before,repo.snapshot());knowledge.favourite(note,false,true);knowledge.relation(relation,null)
        val after=repo.snapshot();assertTrue(note in after.workspace.knowledge.favourites);assertTrue(after.workspace.knowledge.relations.isEmpty())
    }
    @Test fun fullRestoreKeepsPersonalMetadataAndClockRollbackOrderWhileSharingExcludesIt():Unit=runBlocking {
        knowledge.opened(unit,200);knowledge.opened(note,100);knowledge.pin(note,false,true);knowledge.favourite(note,false,true);knowledge.tags(unit,emptyList(),listOf("Exam"),300)
        val snapshot=repo.snapshot();val decoded=Portability.decode(Portability.encode(snapshot))
        val target=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),StudyDatabase::class.java).build()
        try {val restored=StudyRepository(target);restored.import(decoded);assertEquals(snapshot,restored.snapshot());restored.import(decoded);assertEquals(snapshot,restored.snapshot())}finally{target.close()}
        val shared=SelectedBundle.select(snapshot,BundleSelection(collectionIds=setOf("n")),true)
        assertEquals(snapshot.workspace.knowledge.tags,shared.workspace.knowledge.tags);assertTrue(shared.workspace.knowledge.recent.isEmpty());assertTrue(shared.workspace.knowledge.pins.isEmpty());assertTrue(shared.workspace.knowledge.favourites.isEmpty())
    }
    @Test fun nativeTextIndexMatchesPhrasesAndUnicodeWithoutReturningUnmatchedRows():Unit=runBlocking {
        content.save(Note("cafe","s",title="Café recall",markdown="A separate fact"))
        val index=ContentIndex.build(repo.snapshot())
        assertEquals(note,index.search("transport").hits.single().entry.ref)
        assertEquals(note,index.search("\"cell transport\"").hits.single().entry.ref)
        assertEquals("cafe",index.search("CAFE\u0301").hits.single().entry.ref.id)
        assertEquals(0,index.search("not-present-unique-term").total)
    }
    @Test fun deletedReferencesStayPortableButDoNotAppearAsLiveSearchResults():Unit=runBlocking {
        knowledge.favourite(note,false,true);knowledge.tags(unit,emptyList(),listOf("Exam"),200)
        repo.deleteSubject("s");val snapshot=repo.snapshot();Portability.validate(snapshot)
        assertTrue(note in snapshot.workspace.knowledge.favourites);assertTrue(ContentIndex.build(snapshot).search("").hits.isEmpty())
        assertEquals(snapshot,Portability.decode(Portability.encode(snapshot)))
    }
    @Test fun cleanupRemovesOnlyReviewedMissingPointersAndKeepsRestoredSources():Unit=runBlocking {
        knowledge.favourite(note,false,true);knowledge.pin(note,false,true);knowledge.opened(note,200)
        content.delete(LearningKind.NOTE,"n")
        val gone=repo.snapshot();assertTrue(note in gone.workspace.knowledge.pins)
        content.save(Note("n","s","u","Restored","Recovered body"),300)
        knowledge.removeUnavailableShortcuts(setOf(note));assertTrue(note in repo.snapshot().workspace.knowledge.pins)
        content.delete(LearningKind.NOTE,"n");knowledge.removeUnavailableShortcuts(setOf(note))
        val cleaned=repo.snapshot();assertTrue(cleaned.workspace.knowledge.pins.isEmpty());assertTrue(cleaned.workspace.knowledge.favourites.isEmpty());assertTrue(cleaned.workspace.knowledge.recent.isEmpty())
        assertEquals(gone.subjects,cleaned.subjects);assertEquals(gone.chapters,cleaned.chapters)
    }

}
