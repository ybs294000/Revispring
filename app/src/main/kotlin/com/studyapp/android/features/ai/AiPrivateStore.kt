package com.studyapp.android.features.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import com.studyapp.engine.*
import com.studyapp.android.data.ImageStorage
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

@Serializable data class AiSecrets(val enabled:Boolean=false,val adult:Boolean=false,val terms:Boolean=false,val model:String="openai/gpt-oss-20b",val apiKey:String="",val version:Int=1){
    fun validate(){require(version==1 && model.matches(Regex("[A-Za-z0-9][A-Za-z0-9._/-]{0,119}")));require(apiKey.isEmpty() || apiKey.length in 10..500 && apiKey.all {it.code in 33..126}){"Enter a valid provider key without spaces or line breaks"};require(!enabled || adult && terms && apiKey.isNotEmpty()){"Confirm eligibility, provider terms and a saved key before enabling AI"}}
    override fun toString()="AiSecrets(enabled=$enabled, model=$model, key=redacted)"
}
data class AiSettings(val enabled:Boolean=false,val adult:Boolean=false,val terms:Boolean=false,val model:String="openai/gpt-oss-20b",val hasKey:Boolean=false)
internal fun AiSecrets.summary()=AiSettings(enabled,adult,terms,model,apiKey.isNotEmpty())

/** Authenticated encryption under Android Keystore; never included in study packs or Android backup. */
@Singleton class AiKeyVault @Inject constructor(@ApplicationContext context:Context){
    private val file=AtomicFile(File(context.noBackupFilesDir,"ai-credentials-v1.bin"))
    private val alias="revispring-ai-"+RecoveryDefinitions.hash(context.noBackupFilesDir.absolutePath).take(24)
    companion object {private val lock=Any()}
    private fun key(create:Boolean):SecretKey {
        val store=KeyStore.getInstance("AndroidKeyStore").apply {load(null)}
        (store.getKey(alias,null) as? SecretKey)?.let {return it}
        require(create){"The AI key cannot be unlocked. Forget it explicitly to set up a new key."}
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setRandomizedEncryptionRequired(true).build())
        }.generateKey()
    }
    fun read():AiSecrets=synchronized(lock){
        if(!file.baseFile.exists() && !File(file.baseFile.path+".bak").exists()){require(!File(file.baseFile.path+".new").exists()){"An interrupted key file was kept"};return@synchronized AiSecrets()}
        val bytes=file.openRead().use {it.readBytesBounded(16384)}
        require(bytes.size>=29){"The saved AI settings are unreadable and have been kept"}
        val cipher=Cipher.getInstance("AES/GCM/NoPadding").apply {init(Cipher.DECRYPT_MODE,key(false),GCMParameterSpec(128,bytes.copyOfRange(0,12)));updateAAD("revispring-ai-v1".toByteArray(Charsets.UTF_8))}
        val plain=cipher.doFinal(bytes.copyOfRange(12,bytes.size))
        try {AiAuthoring.json.decodeFromString<AiSecrets>(plain.strictAiUtf8()).also {it.validate()}}finally {plain.fill(0);bytes.fill(0)}
    }
    fun write(value:AiSecrets)=synchronized(lock){
        value.validate();val plain=AiAuthoring.json.encodeToString(value).toByteArray(Charsets.UTF_8)
        val cipher=Cipher.getInstance("AES/GCM/NoPadding").apply {init(Cipher.ENCRYPT_MODE,key(true));updateAAD("revispring-ai-v1".toByteArray(Charsets.UTF_8))}
        val out=file.startWrite()
        try {out.write(cipher.iv);out.write(cipher.doFinal(plain));file.finishWrite(out)}catch(error:Throwable){file.failWrite(out);throw error}finally {plain.fill(0)}
    }
    fun forget()=synchronized(lock){file.delete();File(file.baseFile.path+".new").let {if(it.exists())require(it.delete()){ "Could not remove interrupted private work" }};require(!file.baseFile.exists() && !File(file.baseFile.path+".bak").exists() && !File(file.baseFile.path+".new").exists()){"Could not remove saved AI settings"};KeyStore.getInstance("AndroidKeyStore").apply {load(null);deleteEntry(alias)}}
}
private fun ByteArray.strictAiUtf8()=Charsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT).decode(java.nio.ByteBuffer.wrap(this)).toString()
internal fun java.io.InputStream.readBytesBounded(limit:Int):ByteArray {
    val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(8192)
    while(true){val n=read(buffer);if(n<0)break;require(out.size().toLong()+n<=limit){"Response exceeds the allowed size"};out.write(buffer,0,n)}
    return out.toByteArray()
}
@Serializable enum class AiPhase { DRAFT,REVIEW,REQUESTING,RESULT,SAVING,SAVED,INTERRUPTED }
@Serializable data class AiRecord(
    val id:String=newId(),val task:AiTask=AiTask.NOTE,val instruction:String="",val selected:List<ContentRef> = emptyList(),
    val subject:String?=null,val chapter:String?=null,val targetNote:String?=null,val countText:String="5",val includeProfile:Boolean=false,val phase:AiPhase=AiPhase.DRAFT,
    val request:AiRequest?=null,val outputText:String="",val error:String?=null,val saved:List<ContentRef> = emptyList(),
    val pendingSave:String?=null,val pendingDigest:String?=null,val version:Int=1,
){
    fun validate(){require(version==1 && validId(id) && instruction.length<=4000 && countText.length<=20 && selected.size<=5 && selected.distinct().size==selected.size && outputText.toByteArray(Charsets.UTF_8).size<=AiAuthoring.MAX_RESPONSE_BYTES);TextEdits.checkText(instruction);TextEdits.checkText(countText);TextEdits.checkText(outputText);selected.forEach {it.validate()};request?.validate();require(request==null || request.id==id);require(subject==null || validId(subject));require(chapter==null || validId(chapter));require(targetNote==null || validId(targetNote));require(pendingSave==null || validId(pendingSave));require(pendingDigest==null || validMediaId(pendingDigest));require(saved.size<=20);saved.forEach {it.validate()}}
    override fun toString()="AiRecord(id=$id, task=$task, phase=$phase, content=redacted)"
}
@Singleton class AiJobStore @Inject constructor(@ApplicationContext context:Context,private val images:ImageStorage=ImageStorage(context)){
    private val mediaOwner="ai-workspace-"+RecoveryDefinitions.hash(context.noBackupFilesDir.absolutePath).take(32)
    private val file=AtomicFile(File(context.noBackupFilesDir,"ai-workspace-v1.json"))
    companion object {private val lock=Any();private val unicodeEscape=Regex("""\\u([a-fA-F0-9]{4})""")}
    /** Pin before publishing a file or releasing a frozen Room snapshot. Over-retain until discard. */
    fun retain(record:AiRecord)=synchronized(lock){record.validate();images.pinForDraft(mediaOwner,mediaIds(record))}
    private fun mediaIds(record:AiRecord):Set<String> {
        val texts=listOf(record.instruction,record.outputText,record.request?.instruction.orEmpty(),record.request?.profileText.orEmpty())+record.request?.sources.orEmpty().map {it.text}
        return texts.flatMap {text->
            var decoded=text
            repeat(2){decoded=unicodeEscape.replace(decoded){it.groupValues[1].toInt(16).toChar().toString()}}
            DraftMedia.references(decoded)
        }.toSet().also {require(it.size<=10000)}
    }
    fun read():AiRecord?=synchronized(lock){
        if(!file.baseFile.exists() && !File(file.baseFile.path+".bak").exists()){
            require(!File(file.baseFile.path+".new").exists()){"An interrupted AI workspace was kept"};null
        }else AiAuthoring.json.decodeFromString<AiRecord>(file.openRead().use {it.readBytesBounded(1024*1024).strictAiUtf8()}).also {it.validate();retain(it)}
    }
    fun write(record:AiRecord)=synchronized(lock){
        record.validate();val data=AiAuthoring.json.encodeToString(record).toByteArray(Charsets.UTF_8);require(data.size<=1024*1024)
        retain(record)
        val out=file.startWrite();try{out.write(data);file.finishWrite(out)}catch(error:Throwable){file.failWrite(out);throw error}
    }
    fun discard()=synchronized(lock){
        file.delete();File(file.baseFile.path+".new").let {if(it.exists())require(it.delete()){ "Could not remove interrupted private work" }}
        require(!file.baseFile.exists() && !File(file.baseFile.path+".bak").exists() && !File(file.baseFile.path+".new").exists()){"Could not discard the private AI workspace"}
        images.releaseLease(mediaOwner)
    }
}
