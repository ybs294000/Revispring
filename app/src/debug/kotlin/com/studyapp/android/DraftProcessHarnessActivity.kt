package com.studyapp.android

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
        val report=AtomicFile(File(noBackupFilesDir,"draft-process-$nonce.json"))
        val deps=EntryPointAccessors.fromApplication(applicationContext,TestDependencies::class.java)
        val subject="process-$nonce";val target="$subject-note"
        fun publish(value:JSONObject){val out=report.startWrite();try{out.write(value.toString().toByteArray(Charsets.UTF_8));report.finishWrite(out)}catch(error:Throwable){report.failWrite(out);throw error}}
        lifecycleScope.launch {
            try {
                val result=JSONObject().put("nonce",nonce).put("pid",Process.myPid())
                if(mode=="seed"){
                    withContext(Dispatchers.IO){require(deps.repository().snapshot().subjects.none {it.id==subject});deps.repository().save(Subject(subject,"Process recovery $nonce"));deps.content().save(Note(target,subject,title="Process recovery note",markdown="Original synthetic body"),1000)}
                    val s=(deps.noteEditors().open(subject,target,false,false,null) as NoteDraftOpen.Ready).session
                    s.edit("first"){it.copy(markdown="First unfinished नमस्ते 😀")};s.edit("second"){it.copy(markdown="Second unfinished body")};s.undo()
                    withTimeout(30000){while(s.state.value.persistedRevision!=s.state.value.record.text.revision)delay(25)}
                    result.put("stage","seeded").put("draftId",s.state.value.record.id)
                }else {
                    val previous=withContext(Dispatchers.IO){JSONObject(report.openRead().use {it.readBytes().toString(Charsets.UTF_8)})}
                    require(previous.getString("nonce")==nonce && previous.getInt("pid")!=Process.myPid()){"A different application process is required"}
                    val id=previous.getString("draftId")
                    if(mode=="verify"){
                        require(previous.getString("stage")=="seeded")
                        require(withContext(Dispatchers.IO){deps.repository().snapshot().notes.single {it.id==target}.markdown}=="Original synthetic body")
                        val s=(deps.noteEditors().open(subject,target,false,false,null,id) as NoteDraftOpen.Ready).session
                        require(s.note().markdown=="First unfinished नमस्ते 😀");s.undo();require(s.note().markdown=="Original synthetic body");s.redo();require(s.note().markdown=="First unfinished नमस्ते 😀");s.redo();require(s.note().markdown=="Second unfinished body")
                        s.save();withTimeout(30000){while(!s.state.value.completed){require(s.state.value.error==null){s.state.value.error.orEmpty()};delay(25)}}
                        require(withContext(Dispatchers.IO){deps.repository().snapshot().notes.single {it.id==target}.markdown}=="Second unfinished body")
                        require(withContext(Dispatchers.IO){deps.noteEditors().store.read(id)}==null)
                        // Simulate a crash after canonical acknowledgement but before private-file cleanup.
                        val later=(deps.noteEditors().open(subject,target,false,false,null) as NoteDraftOpen.Ready).session
                        later.edit("body"){it.copy(markdown="Committed before cleanup")}
                        withTimeout(30000){while(later.state.value.persistedRevision!=later.state.value.record.text.revision)delay(25)}
                        val record=later.state.value.record
                        withContext(Dispatchers.IO){deps.content().saveDraftNote(record,"ack-$nonce",3000);val saved=deps.repository().snapshot().notes.single {it.id==target};deps.content().save(saved.copy(markdown="Later canonical version"),4000)}
                        result.put("stage","verified-ready-ack").put("draftId",record.id).put("firstProcess",previous.getInt("pid"))
                    }else {
                        require(previous.getString("stage")=="verified-ready-ack")
                        val opened=deps.noteEditors().open(subject,target,false,false,null,id)
                        require(opened is NoteDraftOpen.Finished && opened.target==target)
                        val pack=withContext(Dispatchers.IO){deps.repository().snapshot()}
                        require(pack.notes.single {it.id==target}.markdown=="Later canonical version")
                        require(pack.workspace.editorSaves.count {it.target.id==target}==2)
                        require(withContext(Dispatchers.IO){deps.noteEditors().store.read(id)}==null)
                        result.put("stage","passed").put("draftId",id).put("firstProcess",previous.getInt("firstProcess")).put("secondProcess",previous.getInt("pid")).put("checks",8)
                    }
                }
                withContext(Dispatchers.IO){publish(result)}
            }catch(error:Exception){withContext(Dispatchers.IO){publish(JSONObject().put("nonce",nonce).put("stage","failed").put("pid",Process.myPid()).put("error",error.toString()))}}
            finally {finish()}
        }
    }
}
