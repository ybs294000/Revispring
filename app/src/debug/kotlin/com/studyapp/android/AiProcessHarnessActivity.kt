package com.studyapp.android

import android.content.ContextWrapper
import android.os.Bundle
import android.os.Process
import android.util.AtomicFile
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.studyapp.android.data.*
import com.studyapp.android.features.ai.*
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import org.json.JSONObject
import java.io.File

/** Shell/DUMP guarded, synthetic-only process checks. Entirely absent from release builds. */
class AiProcessHarnessActivity:ComponentActivity(){
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        check(BuildConfig.DEBUG && packageName=="com.studyapp.android.debug")
        check(Runtime.getRuntime().exec(arrayOf("getprop","ro.kernel.qemu")).inputStream.bufferedReader().use {it.readText().trim()}=="1")
        val nonce=intent.getStringExtra("nonce").orEmpty();require(Regex("[0-9a-f]{32}").matches(nonce))
        val mode=intent.getStringExtra("mode").orEmpty();require(mode in setOf("seed","verify"))
        val scenario=intent.getStringExtra("scenario").orEmpty();require(scenario in setOf("preview","request","result","saved"))
        val report=AtomicFile(File(noBackupFilesDir,"ai-process-$nonce.json"))
        val root=File(noBackupFilesDir,"ai-process-private-$nonce").apply {check(isDirectory || mkdir())}
        val context=object:ContextWrapper(applicationContext){override fun getNoBackupFilesDir()=root}
        val deps=EntryPointAccessors.fromApplication(applicationContext,TestDependencies::class.java)
        val images=ImageStorage(context);val vault=AiKeyVault(context);val store=AiJobStore(context,images)
        val syntheticKey="synthetic-process-key-not-valid"
        val entered=CompletableDeferred<Unit>();var calls=0
        val transport=object:AiTransport {
            override suspend fun complete(request:AiRequest,key:String):String {
                calls++;check(mode=="seed");check(key==syntheticKey);entered.complete(Unit)
                if(scenario=="request")awaitCancellation()
                val text="Generated synthetic study text. "+request.sources.single().text
                val output=AiAuthoring.json.encodeToString(AiOutput(1,"Recovered synthetic note",text=text))
                return buildJsonObject {put("choices",buildJsonArray {add(buildJsonObject {put("finish_reason","stop");put("message",buildJsonObject {put("content",output)})})})}.toString()
            }
        }
        val ai=AiRepository(deps.database(),deps.repository(),deps.content(),vault,store,transport,context)
        val subject="ai-process-$nonce";val source="$subject-source"
        fun publish(value:JSONObject){val out=report.startWrite();try{out.write(value.toString().toByteArray(Charsets.UTF_8));report.finishWrite(out)}catch(error:Throwable){report.failWrite(out);throw error}}
        lifecycleScope.launch {
            suspend fun idle(){withTimeout(30000){while(ai.state.value.working)delay(20)};check(ai.state.value.error==null)}
            try {
                val result=JSONObject().put("nonce",nonce).put("scenario",scenario).put("pid",Process.myPid()).put("liveNetwork",false)
                if(mode=="seed"){
                    check(!report.baseFile.exists())
                    val asset=withContext(Dispatchers.IO){
                        deps.repository().save(Subject(subject,"Synthetic AI process recovery"))
                        val svg="""<svg xmlns="http://www.w3.org/2000/svg" width="10" height="10"><rect width="10" height="10" fill="green"/></svg>"""
                        val image=images.importLeased(svg.byteInputStream(),"Process.svg","ai-process-assets-$nonce")
                        deps.content().save(Note(source,subject,title="Synthetic source",markdown="Recall this synthetic diagram: ![Cell](media:${image.id})"),100)
                        images.releaseLease("ai-process-assets-$nonce");image
                    }
                    ai.initialize();ai.configure(true,true,true,"openai/gpt-oss-20b",syntheticKey)
                    withTimeout(10000){while(!ai.state.value.settings.enabled)delay(20)}
                    ai.edit {it.copy(instruction="Explain this synthetic material",subject=subject,selected=listOf(ContentRef(ContentKind.NOTE,source)))}
                    ai.prepare();idle();check(ai.state.value.record!!.phase==AiPhase.REVIEW)
                    if(scenario!="preview"){
                        ai.send()
                        if(scenario=="request")withTimeout(10000){entered.await()}else {idle();check(ai.state.value.record!!.phase==AiPhase.RESULT)}
                    }
                    if(scenario=="saved"){
                        ai.save();idle();check(ai.state.value.record!!.phase==AiPhase.SAVED)
                        val target=ai.state.value.record!!.saved.single().id
                        withContext(Dispatchers.IO){val note=deps.repository().snapshot().notes.single {it.id==target};deps.content().save(note.copy(markdown="Later canonical version"),200)}
                    }
                    val saved=withContext(Dispatchers.IO){checkNotNull(store.read())}
                    check(saved.phase==when(scenario){"preview"->AiPhase.REVIEW;"request"->AiPhase.REQUESTING;"result"->AiPhase.RESULT;else->AiPhase.SAVED})
                    publish(result.put("stage","seeded").put("imageId",asset.id).put("calls",calls).put("phase",saved.phase.name))
                }else {
                    val previous=JSONObject(report.openRead().use {it.readBytes().toString(Charsets.UTF_8)})
                    check(previous.getString("stage")=="seeded" && previous.getString("scenario")==scenario && previous.getInt("pid")!=Process.myPid())
                    ai.initialize();check(calls==0);check(ai.state.value.settings.enabled)
                    check(withContext(Dispatchers.IO){vault.read().apiKey==syntheticKey})
                    val record=checkNotNull(ai.state.value.record)
                    val expected=when(scenario){"preview"->AiPhase.REVIEW;"request"->AiPhase.INTERRUPTED;"result"->AiPhase.RESULT;else->AiPhase.SAVED}
                    check(record.phase==expected)
                    if(scenario=="result")check(ai.state.value.preview!=null)
                    if(scenario=="saved"){
                        ai.save();idle()
                        check(withContext(Dispatchers.IO){deps.repository().snapshot().notes.single {it.id==record.saved.single().id}.markdown}=="Later canonical version")
                    }
                    withContext(Dispatchers.IO){
                        check(!Portability.encode(deps.repository().snapshot()).contains(syntheticKey))
                        check(!File(root,"ai-workspace-v1.json").readText(Charsets.UTF_8).contains(syntheticKey))
                        deps.repository().deleteSubject(subject)
                        val snapshot=deps.repository().snapshot().workspace.trash.single {subject in it.removed.map {r->r.id}}
                        RecoveryRepository(deps.database(),deps.repository()).purge(snapshot.id,newId(),System.currentTimeMillis())
                        StorageMaintenance(deps.database(),deps.repository(),images,store).clean()
                        check(images.readVerified(previous.getString("imageId"))!=null)
                    }
                    ai.stopForTests()
                    withContext(Dispatchers.IO){vault.forget();store.discard();check(!vault.read().summary().hasKey)}
                    check(calls==0)
                    publish(result.put("stage","passed").put("firstProcess",previous.getInt("pid")).put("phase",expected.name).put("keyReopened",true).put("keyForgotten",true).put("imageRetainedAfterPurge",true).put("automaticRequests",calls))
                    finish()
                }
            }catch(error:Throwable){publish(JSONObject().put("nonce",nonce).put("scenario",scenario).put("stage","failed").put("error",error.javaClass.simpleName).put("line",error.stackTrace.firstOrNull {it.className.startsWith("com.studyapp.android")}?.lineNumber ?: -1));finish()}
        }
    }
}
