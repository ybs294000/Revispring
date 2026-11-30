package com.studyapp.android

import android.graphics.Bitmap
import android.graphics.Color
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import android.os.Bundle
import android.os.Process
import android.util.AtomicFile
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.studyapp.android.data.*
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.File

/** Shell-only synthetic process-interruption harness. Absent from release source/manifest. */
class DraftProcessHarnessActivity:ComponentActivity(){
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        check(BuildConfig.DEBUG && packageName.endsWith(".debug"))
        val nonce=intent.getStringExtra("nonce").orEmpty();require(Regex("[0-9a-f]{32}").matches(nonce))
        val mode=intent.getStringExtra("mode").orEmpty();require(mode in setOf("seed","verify","verify-ack"))
        val kind=intent.getStringExtra("kind") ?: "note";require(kind in setOf("note","qa","question","card"))
        val qa=kind=="qa";val question=kind=="question";val card=kind=="card"
        val report=AtomicFile(File(noBackupFilesDir,"draft-process-$nonce.json"))
        val deps=EntryPointAccessors.fromApplication(applicationContext,TestDependencies::class.java)
        val subject="process-$nonce";val bank="$subject-bank";val target="$subject-${if(qa)"prompt" else if(question)"question" else if(card)"card" else "note"}"
        fun publish(value:JSONObject){val out=report.startWrite();try{out.write(value.toString().toByteArray(Charsets.UTF_8));report.finishWrite(out)}catch(error:Throwable){report.failWrite(out);throw error}}
        lifecycleScope.launch {
            suspend fun open(wanted:String?=null)=if(qa)deps.editors().openQa(bank,target,false,wanted) else if(question)deps.editors().openQuestion(bank,target,false,wanted) else if(card)deps.editors().openCard(bank,target,false,wanted) else deps.editors().open(subject,target,false,false,null,wanted)
            fun body(session:AuthoringDraftSession)=if(qa)session.qaForm().question.answer else if(question)session.questionForm().question.descriptive!!.modelAnswer else if(card)session.cardForm().source.back else session.note().markdown
            fun edit(session:AuthoringDraftSession,group:String,value:String){if(qa)session.editQa(group){it.copy(question=it.question.copy(answer=value))} else if(question)session.editQuestion(group){it.copy(question=it.question.copy(descriptive=it.question.descriptive!!.copy(modelAnswer=value)))} else if(card)session.editCard(group){it.copy(source=it.source.copy(back=value))} else session.edit(group){it.copy(markdown=value)}}
            suspend fun canonical()=withContext(Dispatchers.IO){val pack=deps.repository().snapshot();if(qa)pack.qaBanks.single {it.id==bank}.questions.single {it.id==target}.answer else if(question)pack.quizzes.single {it.id==bank}.questions.single {it.id==target}.descriptive!!.modelAnswer else if(card)pack.decks.single {it.id==bank}.cards.single {it.id==target}.let {it.native?.back ?: it.back} else pack.notes.single {it.id==target}.markdown}
            suspend fun waitForDisk(session:AuthoringDraftSession){withTimeout(30000){while(session.state.value.persistedRevision!=session.state.value.record.text.revision){require(session.state.value.diskError==null){session.state.value.diskError.orEmpty()};delay(25)}}}
            try {
                val result=JSONObject().put("nonce",nonce).put("kind",kind).put("pid",Process.myPid())
                if(mode=="seed"){
                    withContext(Dispatchers.IO){
                        require(deps.repository().snapshot().subjects.none {it.id==subject});deps.repository().save(Subject(subject,"Process recovery $nonce"))
                        if(qa)deps.content().save(QaBank(bank,subject,title="Process recovery bank",questions=listOf(RecallQuestion(target,"Process recovery prompt","Original synthetic body"))),1000)
                        else if(question)deps.repository().save(Quiz(bank,subject,title="Process recovery quiz",questions=listOf(Question(target,"Process recovery question",QuestionType.DESCRIPTIVE,descriptive=DescriptiveSpec("Original synthetic body"))),config=QuizConfig(marking=Marking(2500,-500,250))),1000)
                        else if(card){
                            val images=ImageStorage(applicationContext);val owner="process-assets-$nonce"
                            val bitmap=Bitmap.createBitmap(80,60,Bitmap.Config.ARGB_8888).apply {eraseColor(Color.GREEN)}
                            val imageBytes=try{ByteArrayOutputStream().also {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}.toByteArray()}finally{bitmap.recycle()}
                            val image=images.importLeased(imageBytes.inputStream(),"Process.png",owner)
                            val plan=OcclusionRenderer(images,applicationContext).prepare(ImageOcclusion(image.id,listOf(OcclusionRegion(1,2500,2500,7500,7500,"Cell"))),owner)
                            val bytes=ByteBuffer.allocate(64044).order(ByteOrder.LITTLE_ENDIAN).apply {put("RIFF".toByteArray());putInt(64036);put("WAVEfmt ".toByteArray());putInt(16);putShort(1);putShort(1);putInt(8000);putInt(16000);putShort(2);putShort(16);put("data".toByteArray());putInt(64000)}.array()
                            val audio=deps.attachments().import(bytes.inputStream(),"Process.wav",AttachmentKind.AUDIO)
                            deps.workspace().update {it.copy(attachments=it.attachments.filterNot {a->a.id==audio.id}+audio)}
                            val source=NativeCardSource(target,NativeCardMode.IMAGE_OCCLUSION,"Identify","Original synthetic body",frontAudio=CardAudio(audio.id,1000,3000,"Synthetic excerpt"),occlusion=plan)
                            deps.content().save(Deck(bank,subject,title="Process recovery deck",cards=NativeCards.generate(source)),1000);images.releaseLease(owner)
                        }
                        else deps.content().save(Note(target,subject,title="Process recovery note",markdown="Original synthetic body"),1000)
                    }
                    val session=(open() as DraftOpen.Ready).session
                    if(qa)session.editQa("threshold"){it.copy(thresholdText="-",thresholdEdited=true)}
                    if(question)session.editQuestion("raw"){it.copy(overrideEnabled=true,correctText="-",minimumText="-",wordTargetsEdited=true,rubricText="First\n\nSecond\n",rubricEdited=true)}
                    if(card)session.editCard("raw"){form->val source=form.source;val cue=source.frontAudio!!;val plan=source.occlusion!!;form.copy(typedEnabled=true,alternativesText="First\n\nSecond\n",alternativesEdited=true,audioBounds=mapOf("front" to CardAudioBounds(cue.assetId,"-","2.500")),regionBounds=mapOf(1 to CardRegionBounds(plan.imageId,1,"-","25","75","75")))}
                    edit(session,"first","First unfinished नमस्ते 😀");edit(session,"second","Second unfinished body");session.undo();waitForDisk(session)
                    result.put("stage","seeded").put("draftId",session.state.value.record.id)
                }else {
                    val previous=withContext(Dispatchers.IO){JSONObject(report.openRead().use {it.readBytes().toString(Charsets.UTF_8)})}
                    require(previous.getString("nonce")==nonce && previous.getString("kind")==kind && previous.getInt("pid")!=Process.myPid()){"A different application process is required"}
                    val id=previous.getString("draftId")
                    if(mode=="verify"){
                        require(previous.getString("stage")=="seeded");require(canonical()=="Original synthetic body")
                        val session=(open(id) as DraftOpen.Ready).session
                        require(body(session)=="First unfinished नमस्ते 😀")
                        if(qa)require(session.qaForm().thresholdText=="-" && session.qaForm().thresholdEdited)
                        if(question)require(session.questionForm().correctText=="-" && session.questionForm().minimumText=="-" && session.questionForm().rubricText=="First\n\nSecond\n")
                        if(card){val form=session.cardForm();require(form.alternativesText=="First\n\nSecond\n" && form.audioBounds.getValue("front").start=="-" && form.regionBounds.getValue(1).left=="-");withContext(Dispatchers.IO){require(deps.attachments().readVerified(form.source.frontAudio!!.assetId)!=null);val images=ImageStorage(applicationContext);require(images.readVerified(form.source.occlusion!!.imageId)!=null);require(form.source.occlusion!!.maskedImages.values.all {images.readVerified(it)!=null})}}
                        session.undo();require(body(session)=="Original synthetic body");session.redo();require(body(session)=="First unfinished नमस्ते 😀");session.redo();require(body(session)=="Second unfinished body")
                        if(qa)session.editQa("threshold"){it.copy(thresholdText="75",thresholdEdited=true)}
                        if(question)session.editQuestion("raw"){it.copy(correctText="3.125",minimumText="10")}
                        if(card)session.editCard("raw"){it.copy(audioBounds=it.audioBounds+("front" to it.audioBounds.getValue("front").copy(start="1.125")),regionBounds=it.regionBounds+(1 to it.regionBounds.getValue(1).copy(left="12.50")))}
                        session.save();withTimeout(30000){while(!session.state.value.completed){require(session.state.value.error==null){session.state.value.error.orEmpty()};delay(25)}}
                        require(canonical()=="Second unfinished body");require(withContext(Dispatchers.IO){deps.editors().store.read(id)}==null)
                        if(qa)require(withContext(Dispatchers.IO){deps.repository().snapshot().qaBanks.single {it.id==bank}.questions.single().keywords.threshold}==75)
                        if(question)require(withContext(Dispatchers.IO){deps.repository().snapshot().quizzes.single {it.id==bank}.questions.single().let {it.marking==Marking(3125,-500,250) && it.descriptive!!.minimumWords==10 && it.descriptive!!.rubric==listOf("First","Second")}})
                        if(card)require(withContext(Dispatchers.IO){deps.repository().snapshot().decks.single {it.id==bank}.cards.single().let {it.frontAudio?.startMs==1125L && it.frontAudio?.endMs==2500L && it.typed?.alternatives==listOf("First","Second") && it.native!!.occlusion!!.regions.single().left==1250}})
                        // Simulate death after database acknowledgement but before private-file cleanup.
                        val later=(open() as DraftOpen.Ready).session
                        edit(later,"body","Committed before cleanup");waitForDisk(later);val record=later.state.value.record
                        withContext(Dispatchers.IO){
                            deps.content().saveDraft(record,"ack-$nonce",now=3000)
                            val pack=deps.repository().snapshot()
                            if(qa){val current=pack.qaBanks.single {it.id==bank};deps.content().save(current.copy(questions=current.questions.map {if(it.id==target)it.copy(answer="Later canonical version") else it}),4000)}
                            else if(question){val current=pack.quizzes.single {it.id==bank};deps.repository().save(current.copy(questions=current.questions.map {if(it.id==target)it.copy(descriptive=it.descriptive!!.copy(modelAnswer="Later canonical version")) else it}),4000)}
                            else if(card){val current=pack.decks.single {it.id==bank};val source=current.cards.single().native!!;deps.content().saveCardsVersion(bank,source.copy(back="Later canonical version"),NativeCards.version(current.cards),false,4000)}
                            else deps.content().save(pack.notes.single {it.id==target}.copy(markdown="Later canonical version"),4000)
                        }
                        result.put("stage","verified-ready-ack").put("draftId",record.id).put("firstProcess",previous.getInt("pid"))
                    }else {
                        require(previous.getString("stage")=="verified-ready-ack")
                        val opened=open(id);require(opened is DraftOpen.Finished && opened.target==target)
                        require(canonical()=="Later canonical version")
                        require(withContext(Dispatchers.IO){deps.repository().snapshot().workspace.editorSaves.count {it.target.id==target}}==2)
                        require(withContext(Dispatchers.IO){deps.editors().store.read(id)}==null)
                        result.put("stage","passed").put("draftId",id).put("firstProcess",previous.getInt("firstProcess")).put("secondProcess",previous.getInt("pid"))
                    }
                }
                withContext(Dispatchers.IO){publish(result)}
            }catch(error:Exception){withContext(Dispatchers.IO){publish(JSONObject().put("nonce",nonce).put("kind",kind).put("stage","failed").put("pid",Process.myPid()).put("error",error.toString()))}}
            finally {finish()}
        }
    }
}
