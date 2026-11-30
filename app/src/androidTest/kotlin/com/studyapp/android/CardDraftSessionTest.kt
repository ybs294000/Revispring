package com.studyapp.android

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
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
import java.io.ByteArrayOutputStream

@RunWith(AndroidJUnit4::class) class CardDraftSessionTest {
    private val app=ApplicationProvider.getApplicationContext<Context>()
    private lateinit var root:File;private lateinit var ctx:Context;private lateinit var db:StudyDatabase
    private lateinit var repo:StudyRepository;private lateinit var content:ContentRepository;private lateinit var images:ImageStorage
    private lateinit var store:DraftStore;private lateinit var controller:AuthoringDraftController
    private val card=Flashcard("card","Energy?","ATP",typed=TypedRecall(listOf("ATP\nADP")))
    private val deck=Deck("deck","s",title="Cells",cards=listOf(card))
    @Before fun setup():Unit=runBlocking {
        root=File(app.cacheDir,"card-draft-${newId()}").apply {check(mkdir())}
        ctx=object:ContextWrapper(app){override fun getFilesDir()=File(root,"files").apply {mkdirs()};override fun getNoBackupFilesDir()=File(root,"private").apply {mkdirs()};override fun getCacheDir()=File(root,"cache").apply {mkdirs()}}
        db=Room.inMemoryDatabaseBuilder(app,StudyDatabase::class.java).build();wire()
        withContext(Dispatchers.IO){repo.save(Subject("s","Biology"));content.save(deck,100);content.save(deck.copy(id="dest",title="Rescue deck",cards=emptyList()),100)}
    }
    private fun wire(){repo=StudyRepository(db);content=ContentRepository(db,repo);images=ImageStorage(ctx);store=DraftStore(ctx);controller=AuthoringDraftController(db,repo,content,store,images,ctx)}
    @After fun close():Unit=runBlocking {controller.resetForTests();db.close();check(root.canonicalFile.parentFile==app.cacheDir.canonicalFile);root.deleteRecursively()}
    private suspend fun open(id:String="card",wanted:String?=null)=((controller.openCard("deck",id,false,wanted)) as DraftOpen.Ready).session
    private suspend fun waitFor(condition:()->Boolean){withTimeout(30000){while(!condition())delay(20)}}
    private suspend fun main(block:()->Unit)=withContext(Dispatchers.Main){block()}
    private suspend fun snapshot()=withContext(Dispatchers.IO){repo.snapshot()}
    @Test fun hundredVariantJournalUpdatesAllCardsAndKeepsItsReceipt():Unit=runBlocking {
        val text=(1..100).joinToString(" "){"{{c$it::Answer $it}}"}+"\n"+"Useful context sentence. ".repeat(350)
        val source=NativeCardSource("large",NativeCardMode.CLOZE,text,"Extra explanation. ".repeat(100))
        withContext(Dispatchers.IO){content.save(deck.copy(cards=NativeCards.generate(source)),100)}
        val session=open("large");main {session.editCard("back"){it.copy(source=it.source.copy(back="Updated after recreation"))}}
        waitFor {session.cardForm().source.back=="Updated after recreation"}
        main {session.save()};waitFor {session.state.value.completed || session.state.value.error!=null}
        assertNull(session.state.value.error);assertTrue(session.state.value.completed)
        val p=snapshot();assertEquals(100,p.decks.first {it.id=="deck"}.cards.size);assertTrue(p.decks.first {it.id=="deck"}.cards.all {it.native!!.back=="Updated after recreation"});assertEquals(1,p.workspace.editorSaves.size)
    }
    @Test fun typedSeparatorsKeepResumeUndoAndUnrelatedLegacyEditsAreLossless():Unit=runBlocking {
        val session=open();main {session.editCard("hint"){it.copy(source=it.source.copy(hint="Private hint"))};session.keep()};waitFor {session.state.value.completed}
        val resumed=open(wanted=session.state.value.record.id);assertFalse(resumed.cardForm().alternativesEdited)
        main {resumed.save()};waitFor {resumed.state.value.completed};val first=snapshot().decks.single {it.id=="deck"}.cards.single();assertNull(first.native);assertEquals(listOf("ATP\nADP"),first.typed!!.alternatives)
        val raw=open();main {raw.editCard("typed"){it.copy(alternativesText=" ATP\n\nADP\n",alternativesEdited=true)};raw.keep()};waitFor {raw.state.value.completed}
        val again=open(wanted=raw.state.value.record.id);assertEquals(" ATP\n\nADP\n",again.cardForm().alternativesText)
        main {again.undo()};assertFalse(again.cardForm().alternativesEdited);main {again.redo();again.save()};waitFor {again.state.value.completed}
        assertEquals(listOf("ATP","ADP"),snapshot().decks.single {it.id=="deck"}.cards.single().typed!!.alternatives)
    }
    @Test fun groupConflictsCopyFreshVariantsAndReplayNeverResurrectsRemovedCopies():Unit=runBlocking {
        val source=NativeCardSource("group",NativeCardMode.REVERSED,"Front","Back")
        withContext(Dispatchers.IO){content.save(deck.copy(cards=NativeCards.generate(source)),100)}
        val session=open("group");main {session.editCard("back"){it.copy(source=it.source.copy(back="Private back"))}}
        withContext(Dispatchers.IO){content.save(deck.copy(cards=NativeCards.generate(source.copy(hint="External change"))),200)}
        main {session.save()};waitFor {!session.state.value.working && session.state.value.error!=null};val record=session.state.value.record
        main {session.saveCopy(ContentRef(ContentKind.DECK,"dest"))};waitFor {session.state.value.completed}
        val p=snapshot();val copy=p.decks.single {it.id=="dest"};assertEquals(2,copy.cards.size);assertTrue(copy.cards.all {it.native!!.back=="Private back"});assertTrue(copy.cards.none {c->NativeCards.generate(source).any {it.id==c.id}})
        val receipt=p.workspace.editorSaves.single();withContext(Dispatchers.IO){content.save(copy.copy(cards=emptyList()),300);assertEquals(receipt,content.saveDraftCard(record,receipt.id,ContentRef(ContentKind.DECK,"dest"),now=400))}
        assertTrue(snapshot().decks.single {it.id=="dest"}.cards.isEmpty())
    }
    @Test fun reanchoredGroupReceiptReopensAFileDatabaseWithoutOverwritingLaterEdits():Unit=runBlocking {
        controller.resetForTests();db.close();val file=File(root,"persistent.db");db=Room.databaseBuilder(app,StudyDatabase::class.java,file.absolutePath).build();wire()
        val source=NativeCardSource("group",NativeCardMode.REVERSED,"Front","Back")
        withContext(Dispatchers.IO){repo.save(Subject("s","Biology"));content.save(deck.copy(cards=NativeCards.generate(source)),100)}
        val session=open(NativeCards.id("group",2));main {session.editCard("mode"){it.copy(source=it.source.copy(mode=NativeCardMode.BASIC,variant=1))}}
        waitFor {session.state.value.persistedRevision==session.state.value.record.text.revision};val record=session.state.value.record
        withContext(Dispatchers.IO){val receipt=content.saveDraftCard(record,"operation",now=200);assertEquals("group",receipt.created.id);assertNull(receipt.copyParent);val current=repo.snapshot().decks.single();content.saveCardsVersion("deck",source.copy(mode=NativeCardMode.BASIC,variant=1,back="Later canonical back"),NativeCards.version(current.cards),false,300)}
        controller.resetForTests();withContext(Dispatchers.IO){store.write(record,null)};db.close();db=Room.databaseBuilder(app,StudyDatabase::class.java,file.absolutePath).build();wire()
        val result=controller.openCard("deck",record.target.id,false,record.id);assertTrue(result is DraftOpen.Finished);assertEquals("group",(result as DraftOpen.Finished).target);assertEquals("Later canonical back",snapshot().decks.single().cards.single().back);assertNull(store.read(record.id))
    }
    @Test fun lateReceiptFailureRollsBackAllVariantAndScheduleChanges():Unit=runBlocking {
        withContext(Dispatchers.IO){WorkspaceRepository(db,repo).update {it.copy(knowledge=KnowledgeState(favourites=setOf(ContentRef(ContentKind.DECK,"deck"))))}}
        val session=open();main {session.editCard("back"){it.copy(source=it.source.copy(back="Private back"))}};val record=session.state.value.record;val before=snapshot()
        withContext(Dispatchers.IO){db.openHelper.writableDatabase.execSQL("CREATE TRIGGER reject_card_receipt BEFORE UPDATE ON workspace_state BEGIN SELECT RAISE(ABORT,'injected card receipt failure'); END");try{content.saveDraftCard(record,"operation",now=200);fail()}catch(_:android.database.sqlite.SQLiteException){};assertEquals(before,repo.snapshot());db.openHelper.writableDatabase.execSQL("DROP TRIGGER reject_card_receipt")}
        main {session.save()};waitFor {session.state.value.completed};assertEquals("Private back",snapshot().decks.single {it.id=="deck"}.cards.single().back);assertEquals(1,snapshot().workspace.editorSaves.size)
    }
    @Test fun deletedParentAndNewClozeWithoutOrdinalOneCanBeRescued():Unit=runBlocking {
        val session=open();main {session.editCard("mode"){it.copy(source=it.source.copy(mode=NativeCardMode.CLOZE,front="Only {{c2::ATP}}",variant=2),typedEnabled=false)};session.keep()};waitFor {session.state.value.completed}
        withContext(Dispatchers.IO){content.delete(LearningKind.FLASHCARD,"deck")};val resumed=open(wanted=session.state.value.record.id)
        main {resumed.saveCopy(ContentRef(ContentKind.DECK,"dest"))};waitFor {resumed.state.value.completed}
        val copy=snapshot().decks.single().cards.single();assertEquals(2,copy.native!!.variant);assertEquals(copy.id,resumed.state.value.savedTarget)
        val fresh=(controller.openCard("dest","new-cloze",true) as DraftOpen.Ready).session
        main {fresh.editCard("mode"){it.copy(source=NativeCardSource("new-cloze",NativeCardMode.CLOZE,"Only {{c2::DNA}}","",variant=2))};fresh.save()};waitFor {fresh.state.value.completed};assertEquals(NativeCards.id("new-cloze",2),fresh.state.value.savedTarget)
    }
    @Test fun rawImageGeometryMaterialisesRealMasksAndKeepsOriginalBytes():Unit=runBlocking {
        val bitmap=Bitmap.createBitmap(100,80,Bitmap.Config.ARGB_8888).apply {eraseColor(Color.GREEN)}
        val bytes=try{ByteArrayOutputStream().also {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}.toByteArray()}finally{bitmap.recycle()}
        val asset=withContext(Dispatchers.IO){images.importLeased(bytes.inputStream(),"Diagram.png","seed")}
        val session=(controller.openCard("deck","image-group",true) as DraftOpen.Ready).session
        main {session.editCard("image"){it.copy(source=NativeCardSource("image-group",NativeCardMode.IMAGE_OCCLUSION,"Identify the part","",occlusion=ImageOcclusion(asset.id,listOf(OcclusionRegion(1,2500,2500,7500,7500,"Nucleus")))),regionBounds=mapOf(1 to CardRegionBounds(asset.id,1,"-","25","75","75")))}}
        waitFor {session.state.value.persistedRevision==session.state.value.record.text.revision};withContext(Dispatchers.IO){images.releaseLease("seed")}
        main {session.save()};waitFor {!session.state.value.working && session.state.value.error!=null};assertEquals(1,snapshot().decks.single {it.id=="deck"}.cards.size)
        main {session.editCard("left"){it.copy(regionBounds=it.regionBounds+(1 to it.regionBounds.getValue(1).copy(left="12.50")))};session.save()};waitFor {session.state.value.completed}
        val saved=snapshot().decks.single {it.id=="deck"}.cards.single {it.id=="image-group"};val plan=saved.native!!.occlusion!!;assertEquals(1250,plan.regions.single().left)
        withContext(Dispatchers.IO){val image=BitmapFactory.decodeFile(images.readVerified(plan.maskedImages.getValue(1))!!.file.path);try{assertEquals(OcclusionRenderer.MASK_COLOR,image.getPixel(50,40));assertEquals(Color.GREEN,image.getPixel(5,5))}finally{image.recycle()};assertArrayEquals(bytes,images.readVerified(asset.id)!!.open().use {it.readBytes()})}
        val retained=open("image-group");main {retained.editCard("mode"){it.copy(source=NativeCardSource("image-group",NativeCardMode.BASIC,"Plain","Answer"),regionBounds=emptyMap())}}
        waitFor {retained.state.value.persistedRevision==retained.state.value.record.text.revision};withContext(Dispatchers.IO){content.save(deck.copy(cards=emptyList()),500);assertEquals(0,StorageMaintenance(db,repo,images,com.studyapp.android.features.ai.AiJobStore(ctx)).clean().media.removed)}
        main {retained.discard()};waitFor {retained.state.value.completed};withContext(Dispatchers.IO){assertTrue(StorageMaintenance(db,repo,images,com.studyapp.android.features.ai.AiJobStore(ctx)).clean().media.removed>=2)}
    }
    @Test fun rawAudioBoundsPreserveHistoricalCuesAndOnlyPublishValidMilliseconds():Unit=runBlocking {
        val asset=StudyAttachment("a".repeat(64),"Voice.wav","audio/wav",100,AttachmentKind.AUDIO,durationMs=10000);val cue=CardAudio(asset.id,1000,3000,"Recall")
        withContext(Dispatchers.IO){WorkspaceRepository(db,repo).update {it.copy(attachments=listOf(asset))};content.save(deck.copy(cards=listOf(card.copy(frontAudio=cue))),100);content.rate("card",Rating.GOOD,"ATP",true,100,"rating",Preferences(),2000)}
        val before=snapshot();val session=open();main {session.editCard("bounds"){it.copy(audioBounds=mapOf("front" to CardAudioBounds(asset.id,"-","2.500")))};session.keep()};waitFor {session.state.value.completed}
        val resumed=open(wanted=session.state.value.record.id);assertEquals("-",resumed.cardForm().audioBounds.getValue("front").start)
        main {resumed.save()};waitFor {!resumed.state.value.working && resumed.state.value.error!=null};assertEquals(cue,snapshot().decks.single {it.id=="deck"}.cards.single().frontAudio)
        main {resumed.editCard("bounds"){it.copy(audioBounds=mapOf("front" to CardAudioBounds(asset.id,"1.125","2.500")))};resumed.save()};waitFor {resumed.state.value.completed}
        val after=snapshot();assertEquals(cue.copy(startMs=1125,endMs=2500),after.decks.single {it.id=="deck"}.cards.single().frontAudio);assertEquals(before.learningEvents,after.learningEvents)
    }
}
