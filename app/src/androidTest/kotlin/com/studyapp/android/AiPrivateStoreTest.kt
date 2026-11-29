package com.studyapp.android

import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.features.ai.*
import com.studyapp.engine.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class) class AiPrivateStoreTest {
    private val app=ApplicationProvider.getApplicationContext<Context>()
    private lateinit var root:File;private lateinit var context:Context;private lateinit var vault:AiKeyVault
    private val secret="test-only-provider-key-not-valid"
    @Before fun setup(){root=File(app.cacheDir,"ai-vault-${newId()}").apply {check(mkdir())};context=object:ContextWrapper(app){override fun getNoBackupFilesDir()=File(root,"private").apply {mkdirs()}};vault=AiKeyVault(context)}
    @After fun cleanup(){vault.forget();check(root.canonicalFile.parentFile==app.cacheDir.canonicalFile);root.deleteRecursively()}
    @Test fun actualKeystoreEncryptionReopensAndUsesFreshAuthenticatedCiphertext(){
        val record=AiSecrets(true,true,true,apiKey=secret);vault.write(record)
        val file=File(context.noBackupFilesDir,"ai-credentials-v1.bin");val first=file.readBytes();assertFalse(first.toString(Charsets.UTF_8).contains(secret));assertEquals(record,AiKeyVault(context).read())
        vault.write(record);assertFalse(first.contentEquals(file.readBytes()));assertFalse(record.toString().contains(secret));assertFalse(record.summary().toString().contains(secret))
    }
    @Test fun tamperOrUnknownEncryptedDataIsRetainedUntilExplicitForget(){
        vault.write(AiSecrets(true,true,true,apiKey=secret));val file=File(context.noBackupFilesDir,"ai-credentials-v1.bin");val bytes=file.readBytes();bytes[bytes.lastIndex]=(bytes.last().toInt() xor 1).toByte();file.writeBytes(bytes)
        assertThrows(Exception::class.java){vault.read()};assertTrue(file.exists());assertTrue(bytes.contentEquals(file.readBytes()));vault.forget();assertEquals(AiSecrets(),vault.read())
        assertThrows(IllegalArgumentException::class.java){vault.write(AiSecrets(true,false,true,apiKey=secret))}
        assertThrows(IllegalArgumentException::class.java){vault.write(AiSecrets(apiKey="bad\r\nheader: value"))}
    }
    @Test fun privateWorkRetainsRawFieldsAndCorruptOrInterruptedFilesNeverBecomeEmptySuccess(){
        val store=AiJobStore(context);val record=AiRecord(instruction="Explain नमस्ते 😀",countText="-",includeProfile=true)
        store.write(record);assertEquals(record,AiJobStore(context).read())
        val file=File(context.noBackupFilesDir,"ai-workspace-v1.json");file.writeText("unreadable",Charsets.UTF_8)
        assertThrows(Exception::class.java){store.read()};assertEquals("unreadable",file.readText(Charsets.UTF_8));store.discard();assertNull(store.read())
        val pending=File(file.path+".new");pending.writeText("interrupted initial write",Charsets.UTF_8)
        assertThrows(IllegalArgumentException::class.java){store.read()};assertTrue(pending.exists());store.discard()
        val malformed="{\"version\":1,\"instruction\":\"".toByteArray()+byteArrayOf(0xc3.toByte(),0x28)+"\"}".toByteArray()
        file.writeBytes(malformed);assertThrows(Exception::class.java){store.read()};assertTrue(malformed.contentEquals(file.readBytes()));store.discard()
        assertThrows(IllegalArgumentException::class.java){store.write(record.copy(countText="\uD800"))}
    }
}
