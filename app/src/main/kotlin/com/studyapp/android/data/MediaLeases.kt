package com.studyapp.android.data

import android.util.AtomicFile
import com.studyapp.engine.*
import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

@Serializable internal data class MediaLeaseState(val managed: Set<String> = emptySet(), val owners: Map<String, Set<String>> = emptyMap())
/** Persistent draft/import pins. Untracked legacy objects are conservatively protected. */
internal class MediaLeases(root: File) {
    private val file = AtomicFile(File(root,"media-leases.json"))
    fun read(): MediaLeaseState {
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return MediaLeaseState()
        val value = file.openRead().use { input ->
            val output = java.io.ByteArrayOutputStream(); val buffer = ByteArray(8192)
            while (true) { val n = input.read(buffer); if (n < 0) break; output.write(buffer,0,n); require(output.size() <= 8 * 1024 * 1024) { "Media lease journal is too large" } }
            Portability.json.decodeFromString<MediaLeaseState>(output.toString("UTF-8"))
        }
        require(value.managed.size <= 100000 && value.managed.all(::validMediaId) && value.owners.size <= 10000)
        require(value.owners.all { (owner,ids) -> (owner == "legacy" || validId(owner)) && ids.size <= 100000 && ids.all { it in value.managed } })
        return value
    }
    fun write(value: MediaLeaseState) {
        val bytes = Portability.json.encodeToString(value).toByteArray(Charsets.UTF_8)
        require(bytes.size <= 8 * 1024 * 1024)
        val stream = file.startWrite()
        try { stream.write(bytes); file.finishWrite(stream) } catch (error: Exception) { file.failWrite(stream); throw error }
    }
    fun acquire(owner: String, id: String) {
        require(owner == "legacy" || validId(owner)); require(validMediaId(id))
        val before = read(); require(before.managed.size < 100000 || id in before.managed); require(before.owners.size < 10000 || owner in before.owners)
        write(before.copy(managed = before.managed + id, owners = before.owners + (owner to (before.owners[owner].orEmpty() + id))))
    }
    fun release(owner: String) { require(validId(owner)); val before = read(); if (owner in before.owners) write(before.copy(owners = before.owners - owner)) }
}
data class MediaCleanup(val removed: Int = 0, val bytes: Long = 0, val protected: Int = 0)
