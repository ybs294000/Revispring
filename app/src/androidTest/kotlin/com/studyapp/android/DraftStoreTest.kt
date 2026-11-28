package com.studyapp.android

import android.content.Context
import android.content.ContextWrapper
import android.util.AtomicFile
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.data.DraftStore
import com.studyapp.engine.*
import java.io.File
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class DraftStoreTest {
    private val app=ApplicationProvider.getApplicationContext<Context>()
    private lateinit var root:File;private lateinit var context:Context;private lateinit var store:DraftStore
    @Before fun setup(){root=File(app.cacheDir,"draft-test-${newId()}").apply {check(mkdir())};context=object:ContextWrapper(app){override fun getNoBackupFilesDir()=root};store=DraftStore(context)}
    @After fun cleanup(){check(root.canonicalFile.parentFile==app.cacheDir.canonicalFile);root.deleteRecursively()}
    private fun draft(id:String="draft",target:String="note",text:String="Initial")=EditorDraft(id,EditorKind.NOTE,ContentRef(ContentKind.NOTE,target),ContentRef(ContentKind.SUBJECT,"s"),"a".repeat(64),"Note",1,TextEdits.fresh(text,1))
    private fun file(id:String)=File(root,"authoring-drafts-v1/$id.json")
    @Test fun actualReopenKeepsUnicodeUndoRedoAndFrozenSourceIdentity(){
        var d=draft(text="नमस्ते 🚀");d=d.copy(text=TextEdits.change(d.text,"Changed 😀",2,"body"));d=d.copy(text=TextEdits.undo(d.text,3))
        val saved=store.write(d,null);val reopened=DraftStore(context).read(d.id)!!;assertEquals(saved,reopened);assertEquals("Changed 😀",TextEdits.redo(reopened.draft.text,4).current)
        assertEquals(listOf(saved),store.list().drafts);assertTrue(store.list().problems.isEmpty())
    }
    @Test fun staleWritersConflictingRevisionsAndLateSavesAfterDiscardReject(){
        val first=store.write(draft(),null);val next=first.draft.copy(text=TextEdits.change(first.draft.text,"New",2));val saved=store.write(next,first.token)
        assertEquals(saved,store.write(next,first.token))
        try {store.write(first.draft,first.token);fail()}catch(_:IllegalArgumentException){}
        try {store.write(next.copy(label="Other writer"),saved.token);fail()}catch(_:IllegalArgumentException){}
        try {store.remove("draft",first.token);fail()}catch(_:IllegalArgumentException){}
        assertEquals(saved,store.read("draft"));store.remove("draft",saved.token)
        try {store.write(next,saved.token);fail()}catch(_:IllegalArgumentException){}
        assertNull(store.read("draft"));assertTrue(store.list().drafts.isEmpty())
    }
    @Test fun cancellationDuringAnAtomicWriteRetainsThePreviousAcknowledgedDraft(){
        val first=store.write(draft(),null);val next=first.draft.copy(text=TextEdits.change(first.draft.text,"x".repeat(80000),2));var calls=0
        try {store.write(next,first.token){if(++calls==4)throw java.util.concurrent.CancellationException("Injected interrupted write")};fail()}catch(_:java.util.concurrent.CancellationException){}
        assertEquals(first,DraftStore(context).read("draft"));assertEquals(first.token,store.write(first.draft,first.token).token)
    }
    @Test fun interruptedPlatformAtomicFileStateReopensTheLastCommittedVersion(){
        val saved=store.write(draft(),null);val atomic=AtomicFile(file("draft"));val stream=atomic.startWrite();stream.write("partial".toByteArray());stream.close()
        assertEquals(saved,DraftStore(context).read("draft"))
    }
    @Test fun corruptAndUnknownVersionFilesAreKeptAndNeverTurnIntoEmptySuccessfulDrafts(){
        store.write(draft(),null);val bytes="{broken".toByteArray();file("draft").writeBytes(bytes)
        assertEquals(1,store.list().problems.size);assertTrue(store.list().drafts.isEmpty());assertArrayEquals(bytes,file("draft").readBytes())
        try {store.read("draft");fail()}catch(_:Exception){}
        try {store.write(draft(),null);fail()}catch(_:Exception){}
        assertArrayEquals(bytes,file("draft").readBytes())
        val version=DraftFormat.encode(draft()).toString(Charsets.UTF_8).replace("\"version\":1","\"version\":99").toByteArray(Charsets.UTF_8);file("draft").writeBytes(version)
        assertEquals(1,store.list().problems.size);assertArrayEquals(version,file("draft").readBytes())
    }
    @Test fun countLimitsAndDuplicateEditorsDoNotEvictOtherWork(){
        repeat(DraftStore.MAX_DRAFTS){store.write(draft("draft-$it","note-$it"),null)}
        try {store.write(draft("extra","extra"),null);fail()}catch(_:IllegalArgumentException){}
        assertEquals(20,store.list().drafts.size)
        val saved=store.read("draft-0")!!;store.remove("draft-0",saved.token)
        try {store.write(draft("duplicate","note-1"),null);fail()}catch(_:IllegalArgumentException){}
        assertEquals(19,store.list().drafts.size)
    }
    @Test fun explicitUnreadableDiscardPreservesOtherDraftsAndRefusesRepairedFiles(){
        val first=store.write(draft(),null);val other=store.write(draft("other","other-note"),null)
        file("draft").writeText("broken",Charsets.UTF_8);assertEquals(1,store.list().problems.size)
        store.removeUnreadable("draft");assertNull(store.read("draft"));assertEquals(other,store.read("other"))
        try {store.removeUnreadable("other");fail()}catch(_:IllegalArgumentException){}
        try {store.write(first.draft,first.token);fail()}catch(_:IllegalArgumentException){}
        assertEquals(other,store.read("other"));assertEquals(1,store.list().drafts.size)
    }
    @Test fun totalByteBudgetRejectsTheNewDraftWithoutEvictingPublishedWork(){
        val text="x".repeat(1_700_000)
        repeat(19){store.write(draft("large-$it","note-$it",text),null)}
        val first=store.read("large-0")!!.token
        try {store.write(draft("large-extra","extra",text),null);fail()}catch(_:IllegalArgumentException){}
        assertNull(store.read("large-extra"));assertEquals(first,store.read("large-0")!!.token)
        assertEquals(19,File(root,"authoring-drafts-v1").listFiles()!!.count {it.name.endsWith(".json")})
    }

}
