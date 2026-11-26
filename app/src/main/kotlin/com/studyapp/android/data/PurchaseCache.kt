package com.studyapp.android.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import com.studyapp.engine.Portability

@Serializable data class PurchaseCacheRecord(val json: String, val signature: String, val acknowledged: Boolean)
/** No-backup, authenticated local cache; neither receipts nor beta access enter study packs. */
class PurchaseCache(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir,"play-purchase.bin"))
    private val alias = "revispring-play-purchase"
    private fun key(): javax.crypto.SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias,null) as? javax.crypto.SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    @Synchronized fun read(): PurchaseCacheRecord? = try {
        val bytes = file.openRead().use { input -> val bytes = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            while (true) { val count = input.read(buffer); if (count < 0) break; bytes.write(buffer, 0, count); require(bytes.size() <= 65536) }
            bytes.toByteArray() }
        require(bytes.size in 29..65536)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,bytes.copyOfRange(0,12))) }
        Portability.json.decodeFromString<PurchaseCacheRecord>(String(cipher.doFinal(bytes.copyOfRange(12,bytes.size)),Charsets.UTF_8))
    } catch (_: Exception) { null }
    @Synchronized fun write(record: PurchaseCacheRecord) {
        val payload = Portability.json.encodeToString(record).toByteArray()
        require(payload.size <= 60000)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE,key()) }
        val output = file.startWrite()
        try { output.write(cipher.iv); output.write(cipher.doFinal(payload)); file.finishWrite(output) }
        catch (error: Exception) { file.failWrite(output); throw error }
    }
    @Synchronized fun clear() { file.delete() }
}
