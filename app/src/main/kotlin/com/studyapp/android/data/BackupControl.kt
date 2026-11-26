package com.studyapp.android.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import com.studyapp.engine.Portability

@Serializable data class ManagedBackup(val folder: String, val uri: String, val at: Long)
@Serializable data class PendingBackup(val folder: String, val uri: String)
@Serializable data class BackupControlState(
    val folder: String? = null, val enabled: Boolean = false, val intervalHours: Long = 24, val keep: Int = 5,
    val verified: List<ManagedBackup> = emptyList(), val pending: List<PendingBackup> = emptyList(),
    val lastSuccessAt: Long? = null, val lastFolder: String? = null, val lastError: String? = null,
)
/** Device-specific grants and managed-file ownership never enter portable study packs. */
@Singleton class BackupControl @Inject constructor(private val documents: BackupDocuments, @javax.inject.Named("backup-control") private val data: androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences>) {
    private val key = stringPreferencesKey("state")
    val state = data.data.map { Portability.json.decodeFromString<BackupControlState>(it[key] ?: "{}") }
    suspend fun update(transform: (BackupControlState) -> BackupControlState) {
        data.edit { prefs ->
            val next = transform(Portability.json.decodeFromString(prefs[key] ?: "{}"))
            require(next.intervalHours in setOf(24L, 168L) && next.keep in 3..30 && next.verified.size <= 1000 && next.pending.size <= 30)
            require((listOfNotNull(next.folder, next.lastFolder) + next.verified.flatMap { listOf(it.folder, it.uri) } + next.pending.flatMap { listOf(it.folder, it.uri) }).all { it.length <= 8192 && Uri.parse(it).scheme == "content" })
            require(next.verified.map { it.uri }.distinct().size == next.verified.size && next.pending.map { it.uri }.distinct().size == next.pending.size)
            prefs[key] = Portability.json.encodeToString(next)
        }
    }
    suspend fun choose(uri: Uri) {
        require(uri.scheme == "content" && DocumentsContract.isTreeUri(uri)) { "Choose a folder through Android's folder picker" }
        documents.retain(uri)
        require(granted(uri.toString())) { "Read/write access to this folder was not granted" }
        update { it.copy(folder = uri.toString(), lastError = null) }
    }
    fun granted(folder: String): Boolean = documents.granted(folder)
    suspend fun enable(value: Boolean) {
        val current = state.first()
        require(!value || current.folder?.let(::granted) == true) { "Choose a folder and grant access first" }
        update { it.copy(enabled = value, lastError = null) }
    }
}
