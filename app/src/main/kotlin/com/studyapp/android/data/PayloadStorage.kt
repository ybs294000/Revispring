package com.studyapp.android.data

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.studyapp.engine.Portability
import kotlinx.serialization.encodeToString
import java.security.MessageDigest

@Entity(tableName = "payload_parts", primaryKeys = ["digest", "ordinal"])
data class PayloadPart(val digest: String, val ordinal: Int, val text: String)

@Dao interface PayloadDao {
    @Query("SELECT * FROM payload_parts WHERE digest = :digest ORDER BY ordinal") suspend fun parts(digest: String): List<PayloadPart>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun put(parts: List<PayloadPart>)
    @Query("SELECT DISTINCT digest FROM payload_parts") suspend fun digests(): List<String>
    @Query("DELETE FROM payload_parts WHERE digest = :digest") suspend fun delete(digest: String)
}

/** Immutable content-addressed chunks keep SQLite cursor rows below Android's CursorWindow limit.
 * Chunks and the owning row are committed in the caller's Room transaction. Old chunks remain
 * available to concurrent readers; reclaiming them requires a separate coherent maintenance pass.
 */
internal object PayloadStorage {
    const val CHUNK_CHARS = 128 * 1024
    const val MAX_CHARS = 32 * 1024 * 1024
    const val PREFIX = "@payload:"
    inline suspend fun <reified T> encode(db: StudyDatabase, value: T): String = store(db, Portability.json.encodeToString(value))
    inline suspend fun <reified T> decode(db: StudyDatabase, payload: String): T = Portability.json.decodeFromString(read(db, payload))

    suspend fun store(db: StudyDatabase, text: String): String {
        require(text.length <= MAX_CHARS) { "Content record is too large" }
        if (text.length <= CHUNK_CHARS) return text
        val digest = hash(text)
        // A migrated payload can use different Unicode-safe boundaries. Reuse its complete
        // immutable representation instead of mixing two chunk layouts with the same digest.
        if (db.payloadDao().parts(digest).isNotEmpty()) {
            read(db, PREFIX + digest)
            return PREFIX + digest
        }
        val parts = mutableListOf<PayloadPart>()
        var start = 0
        while (start < text.length) {
            var end = minOf(start + CHUNK_CHARS, text.length)
            if (end < text.length && text[end - 1].isHighSurrogate()) end--
            parts += PayloadPart(digest, parts.size, text.substring(start, end)); start = end
        }
        db.payloadDao().put(parts)
        return PREFIX + digest
    }
    suspend fun read(db: StudyDatabase, payload: String): String {
        if (!payload.startsWith(PREFIX)) return payload
        val digest = payload.removePrefix(PREFIX)
        require(com.studyapp.engine.validMediaId(digest)) { "Invalid storage reference" }
        val parts = db.payloadDao().parts(digest)
        require(parts.isNotEmpty() && parts.size <= MAX_CHARS / (CHUNK_CHARS / 2) + 2) { "Missing content chunks" }
        val out = StringBuilder()
        parts.forEachIndexed { index, part ->
            require(part.ordinal == index && part.text.length in 1..CHUNK_CHARS) { "Invalid content chunk sequence" }
            require(out.length.toLong() + part.text.length <= MAX_CHARS) { "Stored content is too large" }
            out.append(part.text)
        }
        return out.toString().also { require(hash(it) == digest) { "Stored content checksum mismatch" } }
    }
    /** Migration-only bounded reader; table names are fixed by callers, identifiers stay bound. */
    fun readMigration(db: SupportSQLiteDatabase, table: String, id: String): String {
        require(table in setOf("anki_archives", "decks"))
        val root = StringBuilder()
        val length = db.query("SELECT length(payload) FROM `$table` WHERE id=?", arrayOf<Any>(id)).use { cursor -> require(cursor.moveToFirst()); cursor.getInt(0) }
        require(length in 1..MAX_CHARS)
        var position = 1
        while (position <= length) {
            val part = db.query("SELECT substr(payload,?,?) FROM `$table` WHERE id=?", arrayOf<Any>(position, CHUNK_CHARS / 2, id)).use { cursor -> require(cursor.moveToFirst()); cursor.getString(0) }
            require(root.length.toLong() + part.length <= MAX_CHARS); root.append(part); position += CHUNK_CHARS / 2
        }
        if (!root.startsWith(PREFIX)) return root.toString()
        val digest = root.removePrefix(PREFIX).toString(); require(com.studyapp.engine.validMediaId(digest))
        val text = StringBuilder(); var ordinal = 0
        db.query("SELECT ordinal,text FROM payload_parts WHERE digest=? ORDER BY ordinal LIMIT 515", arrayOf<Any>(digest)).use { cursor ->
            while (cursor.moveToNext()) {
                val part = cursor.getString(1)
                require(cursor.getInt(0) == ordinal++ && part.length in 1..CHUNK_CHARS && text.length.toLong() + part.length <= MAX_CHARS)
                text.append(part)
            }
        }
        require(ordinal in 1..514 && hash(text.toString()) == digest) { "Stored migration payload failed verification" }
        return text.toString()
    }
    fun hash(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        var start = 0
        while (start < text.length) {
            var end = minOf(start + CHUNK_CHARS, text.length)
            if (end < text.length && text[end - 1].isHighSurrogate()) end--
            digest.update(text.substring(start, end).toByteArray(Charsets.UTF_8)); start = end
        }
        return hex(digest)
    }
    fun hex(digest: MessageDigest): String = digest.digest().joinToString("") { "%02x".format(it) }
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `payload_parts` (`digest` TEXT NOT NULL, `ordinal` INTEGER NOT NULL, `text` TEXT NOT NULL, PRIMARY KEY(`digest`, `ordinal`))")
        val tables = listOf("quizzes" to "id", "attempts" to "id", "reviews" to "questionId", "review_logs" to "id", "decks" to "id", "notes" to "id", "qa_banks" to "id", "learning_states" to "itemId", "learning_events" to "id", "study_sessions" to "id", "daily_plans" to "date")
        tables.forEach { (table, key) ->
            // Query only identifiers/lengths, then bounded SQL substrings. Never fetch a large old
            // payload into a CursorWindow before splitting it.
            val records = mutableListOf<Pair<String, Int>>()
            db.query("SELECT `$key`,length(payload) FROM `$table` WHERE length(payload) > ${PayloadStorage.CHUNK_CHARS}").use { cursor ->
                while (cursor.moveToNext()) records += cursor.getString(0) to cursor.getInt(1)
            }
            records.forEach { (id, length) ->
                require(length <= PayloadStorage.MAX_CHARS) { "Existing content record exceeds storage limit" }
                fun forEachChunk(action: (Int, String) -> Unit) {
                    var start = 1
                    var ordinal = 0
                    while (start <= length) {
                        // SQL substr counts Unicode codepoints; smaller pieces also bound UTF-16 size.
                        db.query("SELECT substr(payload, ?, ?) FROM `$table` WHERE `$key` = ?", arrayOf<Any>(start, PayloadStorage.CHUNK_CHARS / 2, id)).use { cursor ->
                            check(cursor.moveToFirst()); action(ordinal, cursor.getString(0))
                        }
                        start += PayloadStorage.CHUNK_CHARS / 2; ordinal++
                    }
                }
                val checksum = MessageDigest.getInstance("SHA-256")
                var chars = 0L
                forEachChunk { _, text ->
                    chars += text.length
                    require(chars <= PayloadStorage.MAX_CHARS) { "Existing content record exceeds storage limit" }
                    checksum.update(text.toByteArray(Charsets.UTF_8))
                }
                val digest = PayloadStorage.hex(checksum)
                // Two bounded passes avoid keeping a second full legacy payload in memory.
                forEachChunk { index, text -> db.execSQL("INSERT OR IGNORE INTO payload_parts(digest,ordinal,text) VALUES(?,?,?)", arrayOf<Any>(digest, index, text)) }
                db.execSQL("UPDATE `$table` SET payload = ? WHERE `$key` = ?", arrayOf(PayloadStorage.PREFIX + digest, id))
            }
        }
    }
}
