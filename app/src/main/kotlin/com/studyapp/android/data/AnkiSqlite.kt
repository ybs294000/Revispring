package com.studyapp.android.data

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import java.io.Closeable
import java.io.File

/** Read only an extracted/staged Anki DB. Imported names are values, never SQL identifiers.
 * Anki indexes use a custom `unicase` collation absent from Android. Explicit table scans
 * prevent older Android SQLite optimizers from selecting those covering indexes.
 */
internal class AnkiSqlite(file: File) : Closeable {
    private val database = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS)
    private val sources = mutableMapOf<String, String>()
    private fun validate(table: String, columns: Collection<String>) {
        require(table in TABLES && columns.isNotEmpty() && columns.all { it.matches(Regex("[a-z][a-z0-9_]*")) })
        if (table in sources) return
        val withoutRowId = database.rawQuery("SELECT type,substr(sql,1,8192),length(sql) FROM sqlite_master WHERE name = ? LIMIT 2", arrayOf(table)).use {
            require(it.moveToFirst() && it.getString(0) == "table") { "Missing or unsupported Anki table: $table" }
            require(it.count == 1 && it.getLong(2) <= 8192) { "Unsupported Anki table definition" }
            Regex("without\\s+rowid", RegexOption.IGNORE_CASE).containsMatchIn(it.getString(1))
        }
        // Old SQLite may still select a unicase covering index for a WITHOUT ROWID table
        // despite NOT INDEXED. Force its integer-key primary tree explicitly instead.
        sources[table] = if (withoutRowId) {
            var primary: String? = null
            database.rawQuery("PRAGMA index_list(`$table`)", null).use { indexes ->
                val origin = indexes.getColumnIndex("origin")
                require(origin >= 0) { "Cannot identify Anki primary index" }
                while (indexes.moveToNext()) if (indexes.getString(origin) == "pk") {
                    require(primary == null) { "Ambiguous Anki primary index" }; primary = indexes.getString(indexes.getColumnIndexOrThrow("name"))
                }
            }
            require(primary != null && primary!!.matches(Regex("[A-Za-z0-9_]+"))) { "Unsupported Anki primary index" }
            "`$table` INDEXED BY `$primary`"
        } else "`$table` NOT INDEXED"
    }
    /** Callers request maximum+1 rows and reject overflow; never treat a limited scan as complete. */
    fun scan(table: String, vararg columns: String, limit: Int = 100_001): Cursor {
        validate(table, columns.toList()); require(limit in 1..500_001)
        val projection = columns.joinToString(",") { "`$it` COLLATE BINARY" }
        return database.rawQuery("SELECT $projection FROM ${sources.getValue(table)} LIMIT $limit", null)
    }
    private fun lookup(table: String, column: String, keys: Map<String, Long>): Pair<String, Array<String>> {
        require(keys.isNotEmpty())
        validate(table, keys.keys + column)
        return "FROM ${sources.getValue(table)} WHERE ${keys.keys.joinToString(" AND ") { "`$it` = ?" }} LIMIT 2" to keys.values.map { it.toString() }.toTypedArray()
    }
    private fun size(column: String, tail: String, arguments: Array<String>, type: String, maximum: Int): Int =
        database.rawQuery("SELECT typeof(`$column`),length(`$column`),CASE WHEN typeof(`$column`)='text' THEN instr(`$column`,char(0)) ELSE 0 END $tail", arguments).use {
            require(it.count == 1 && it.moveToFirst() && it.getString(0) == type && !it.isNull(1)) { "Missing, duplicate or incorrectly typed Anki value" }
            require(it.getLong(2) == 0L) { "Anki text contains an embedded NUL" }
            val size = it.getLong(1)
            require(size in 0..maximum.toLong()) { "Anki value exceeds its supported size" }; size.toInt()
        }
    /** SQLite substr counts Unicode code points. Keep chunks small enough for API26 CursorWindow,
     * then enforce the engine's UTF-16 character bound too. The staged DB is read-only/private.
     */
    fun text(table: String, column: String, keys: Map<String, Long>, maximum: Int, checkActive: () -> Unit = {}): String {
        require(maximum in 1..20_971_520)
        val (tail, arguments) = lookup(table, column, keys)
        val count = size(column, tail, arguments, "text", maximum)
        val result = StringBuilder(minOf(count, 16_384))
        var offset = 0
        while (offset < count) {
            checkActive()
            val amount = minOf(16_384, count - offset)
            database.rawQuery("SELECT substr(`$column`,${offset + 1},$amount) $tail", arguments).use {
                require(it.count == 1 && it.moveToFirst() && !it.isNull(0)) { "Anki value changed while reading" }
                val part = it.getString(0)
                require(part.codePointCount(0, part.length) == amount && part.length <= maximum - result.length) { "Anki text is too large or changed while reading" }
                result.append(part)
            }
            offset += amount
        }
        checkActive(); return result.toString()
    }
    fun blob(table: String, column: String, keys: Map<String, Long>, maximum: Int = 1024 * 1024): ByteArray {
        require(maximum in 1..1024 * 1024)
        val (tail, arguments) = lookup(table, column, keys)
        val count = size(column, tail, arguments, "blob", maximum)
        return database.rawQuery("SELECT `$column` $tail", arguments).use {
            require(it.count == 1 && it.moveToFirst()) { "Anki value changed while reading" }
            it.getBlob(0).also { bytes -> require(bytes.size == count) { "Anki value changed while reading" } }
        }
    }
    override fun close() = database.close()
    companion object { private val TABLES = setOf("col", "notes", "cards", "decks", "notetypes", "templates", "fields", "revlog") }
}
