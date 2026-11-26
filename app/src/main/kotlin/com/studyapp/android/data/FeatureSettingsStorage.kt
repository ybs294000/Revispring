package com.studyapp.android.data

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Entity(tableName = "recall_policies") data class RecallPolicyRow(@PrimaryKey val id: String, val payload: String)
@Entity(tableName = "exam_presets") data class ExamPresetRow(@PrimaryKey val id: String, val payload: String)
@Entity(tableName = "recall_claims") data class RecallClaimRow(@PrimaryKey val id: String, val claimedAt: Long)
@Dao interface FeatureSettingsDao {
    @Query("SELECT * FROM recall_policies") suspend fun policies(): List<RecallPolicyRow>
    @Query("SELECT * FROM exam_presets") suspend fun presets(): List<ExamPresetRow>
    @Query("SELECT * FROM recall_claims WHERE claimedAt >= :after") suspend fun claims(after: Long): List<RecallClaimRow>
    @Upsert suspend fun put(row: RecallPolicyRow)
    @Upsert suspend fun put(row: ExamPresetRow)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun claim(row: RecallClaimRow): Long
    @Query("DELETE FROM recall_policies WHERE id=:id") suspend fun deletePolicy(id: String)
    @Query("DELETE FROM exam_presets WHERE id=:id") suspend fun deletePreset(id: String)
    @Query("DELETE FROM recall_claims WHERE claimedAt < :before") suspend fun pruneClaims(before: Long)
}

val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS recall_policies (id TEXT NOT NULL, payload TEXT NOT NULL, PRIMARY KEY(id))")
        db.execSQL("CREATE TABLE IF NOT EXISTS exam_presets (id TEXT NOT NULL, payload TEXT NOT NULL, PRIMARY KEY(id))")
        db.execSQL("CREATE TABLE IF NOT EXISTS recall_claims (id TEXT NOT NULL, claimedAt INTEGER NOT NULL, PRIMARY KEY(id))")
        // Older imports kept buried/suspended originals without an automatic native schedule.
        // Materialize that existing intent as a persistent pause, preserving original bytes.
        val scheduled = mutableSetOf<String>()
        db.query("SELECT itemId FROM learning_states LIMIT 100001").use { cursor -> while (cursor.moveToNext()) scheduled += cursor.getString(0) }
        require(scheduled.size <= 100000)
        val deckIds = mutableListOf<String>()
        db.query("SELECT id FROM decks LIMIT 50001").use { cursor -> while (cursor.moveToNext()) deckIds += cursor.getString(0) }
        require(deckIds.size <= 50000)
        val cards = mutableMapOf<String, MutableSet<String>>()
        deckIds.forEach { id ->
            val deck = com.studyapp.engine.Portability.json.decodeFromString<com.studyapp.engine.Deck>(PayloadStorage.readMigration(db, "decks", id))
            deck.ankiArchiveId?.let { source -> cards.getOrPut(source) { mutableSetOf() }.addAll(deck.cards.map { it.id }.filterNot { it in scheduled }) }
        }
        cards.forEach { (source, ids) ->
            val archive = com.studyapp.engine.Portability.json.decodeFromString<com.studyapp.engine.AnkiArchive>(PayloadStorage.readMigration(db, "anki_archives", source))
            ids.filter { (archive.cards[it]?.queue ?: 0) < 0 }.forEach { id ->
                val policy = com.studyapp.engine.RecallPolicy(com.studyapp.engine.RecallScope(com.studyapp.engine.RecallScopeKind.CARD, id), paused = true)
                db.execSQL("INSERT OR IGNORE INTO recall_policies(id,payload) VALUES(?,?)", arrayOf<Any>("CARD:$id", com.studyapp.engine.Portability.json.encodeToString(com.studyapp.engine.RecallPolicy.serializer(), policy)))
            }
        }

    }
}

internal object FeatureSettingsStorage {
    suspend fun prune(db: StudyDatabase, pack: com.studyapp.engine.StudyPack) {
        val scopes = com.studyapp.engine.RecallPolicies.scopes(pack)
        pack.recallPolicies.filter { it.scope !in scopes }.forEach { db.featureSettingsDao().deletePolicy("${it.scope.kind}:${it.scope.id}") }
    }
}
