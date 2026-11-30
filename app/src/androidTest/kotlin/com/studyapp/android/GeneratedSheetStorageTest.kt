package com.studyapp.android

import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.data.*
import com.studyapp.engine.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class) class GeneratedSheetStorageTest {
    private val app=ApplicationProvider.getApplicationContext<Context>()
    private lateinit var root:File;private lateinit var ctx:Context;private lateinit var db:StudyDatabase;private lateinit var repo:StudyRepository;private lateinit var content:ContentRepository;private lateinit var images:ImageStorage;private lateinit var store:DraftStore;private lateinit var controller:AuthoringDraftController
    private val original=Note("n","s","u","Note","Original body",updatedAt=100)
    @Before fun setup():Unit=runBlocking {
        root=File(app.cacheDir,"note-session-${newId()}").apply {check(mkdir())}
        ctx=object:ContextWrapper(app){override fun getFilesDir()=File(root,"files").apply {mkdirs()};override fun getNoBackupFilesDir()=File(root,"private").apply {mkdirs()};override fun getCacheDir()=File(root,"cache").apply {mkdirs()}}
        db=Room.inMemoryDatabaseBuilder(app,StudyDatabase::class.java).build();repo=StudyRepository(db);content=ContentRepository(db,repo);images=ImageStorage(ctx);store=DraftStore(ctx);controller=AuthoringDraftController(db,repo,content,store,images,ctx)
        withContext(Dispatchers.IO){repo.save(Subject("s","Science"));repo.save(Chapter("u","s","Cells"));content.save(original,100)}
    }
    @After fun close():Unit=runBlocking {controller.resetForTests();db.close();check(root.canonicalFile.parentFile==app.cacheDir.canonicalFile);root.deleteRecursively()}
    private fun draft(id:String)=NoteDrafts.form(checkNotNull(store.list().drafts.singleOrNull {it.draft.target.id==id}).draft.text.current).note
    @Test fun explicitChapterAndTypeFiltersProduceOnlyPrivateSnapshots():Unit=runBlocking {
        withContext(Dispatchers.IO){content.save(Note("other","s",title="Other chapter",markdown="DO_NOT_INCLUDE"),100)}
        controller.generateSheet("sheet","s","u","My sheet",true,false,false,false)
        val generated=withContext(Dispatchers.IO){draft("sheet")}
        assertTrue(generated.sheet);assertEquals("u",generated.chapterId);assertEquals(listOf("n"),generated.sourceIds)
        assertTrue(generated.markdown.contains("Original body"));assertFalse(generated.markdown.contains("DO_NOT_INCLUDE"))
        assertEquals(2,withContext(Dispatchers.IO){repo.snapshot().notes.size});assertTrue(withContext(Dispatchers.IO){repo.snapshot().notes.none {it.sheet}})
    }
    @Test fun repeatedTargetNeverOverwritesAnAlreadyPreparedPrivateSnapshot():Unit=runBlocking {
        controller.generateSheet("sheet","s","u","First snapshot",true,false,false,false)
        val before=withContext(Dispatchers.IO){draft("sheet")}
        withContext(Dispatchers.IO){content.save(original.copy(markdown="Later source edit"),200)}
        controller.generateSheet("sheet","s","u","Another title",true,false,false,false)
        assertEquals(before,withContext(Dispatchers.IO){draft("sheet")});assertEquals(1,withContext(Dispatchers.IO){store.list().drafts.size})
    }
    @Test fun missingChapterOrEmptySourcesDoNotPublishPartialDrafts():Unit=runBlocking {
        try{controller.generateSheet("missing","s","missing","Sheet",true,false,false,false);fail()}catch(_:IllegalArgumentException){}
        try{controller.generateSheet("empty","s","u","Sheet",false,true,false,false);fail()}catch(_:IllegalArgumentException){}
        assertTrue(withContext(Dispatchers.IO){store.list().drafts.isEmpty()});assertEquals(listOf(original),withContext(Dispatchers.IO){repo.snapshot().notes})
    }
    @Test fun caseStudyContextIsPartOfTheGeneratedQuizAnswerSnapshot():Unit=runBlocking {
        val q=Question("q","Explain",QuestionType.DESCRIPTIVE,descriptive=DescriptiveSpec("Model explanation"),context=QuestionContext("context","Case","Important case details",QuestionContextKind.CASE_STUDY))
        withContext(Dispatchers.IO){repo.save(Quiz("quiz","s","u","Case quiz",questions=listOf(q)),100)}
        controller.generateSheet("sheet","s","u","Cases",false,false,false,true)
        val note=withContext(Dispatchers.IO){draft("sheet")};assertTrue(note.markdown.contains("Important case details"));assertTrue(note.markdown.contains("Model explanation"));assertEquals(listOf("q"),note.sourceIds)
    }
}
