package com.studyapp.android.data

import androidx.room.withTransaction
import com.studyapp.engine.*
import javax.inject.Inject
import javax.inject.Singleton

data class StorageCleanup(val chunks: Int, val media: MediaCleanup, val archives: Int)
/** Canonical references and chunk deletion share one Room transaction with all decoded readers. */
@Singleton class StorageMaintenance @Inject constructor(private val db: StudyDatabase, private val repository: StudyRepository, private val images: ImageStorage, private val aiJobs:com.studyapp.android.features.ai.AiJobStore) {
    suspend fun clean(): StorageCleanup = db.withTransaction {
        aiJobs.read() // Hydrate legacy private work first; unreadable work prevents every deletion.
        val old = repository.snapshot()
        Portability.validate(old) // Fail before deleting anything if the graph is inconsistent.
        val archives = (old.decks + old.workspace.trash.flatMap { it.content.decks }).mapNotNull { it.ankiArchiveId }.toSet()
        val obsolete = old.ankiArchives.filter { it.id !in archives }
        obsolete.forEach { db.contentDao().deleteAnkiArchive(it.id) }
        val pack = old.copy(ankiArchives = old.ankiArchives.filter { it.id in archives })
        val tables = listOf("quizzes", "attempts", "reviews", "review_logs", "decks", "notes", "qa_banks", "learning_states", "learning_events", "study_sessions", "daily_plans", "anki_archives", "recall_policies", "exam_presets", "workspace_state")
        val sqlite = db.openHelper.writableDatabase
        val live = mutableSetOf<String>()
        tables.forEach { table ->
            sqlite.query("SELECT DISTINCT substr(payload,10,64),length(payload) FROM `$table` WHERE substr(payload,1,9)='@payload:'").use { cursor ->
                while (cursor.moveToNext()) {
                    val digest = cursor.getString(0)
                    require(cursor.getInt(1) == 73 && validMediaId(digest)) { "Invalid live chunk reference" }
                    live += digest
                }
            }
        }
        val dead = db.payloadDao().digests().filter { it !in live }
        dead.forEach { db.payloadDao().delete(it) }
        StorageCleanup(dead.size, images.reclaim(StudyBundle.mediaIds(pack)), obsolete.size)
    }
}
