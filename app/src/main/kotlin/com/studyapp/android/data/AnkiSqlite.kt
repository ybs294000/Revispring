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
    fun scan(table: String, vararg columns: String): Cursor {
        require(table in TABLES && columns.isNotEmpty() && columns.all { it.matches(Regex("[a-z][a-z0-9_]*")) })
        database.rawQuery("SELECT type FROM sqlite_master WHERE name = ?", arrayOf(table)).use {
            require(it.moveToFirst() && it.getString(0) == "table") { "Missing or unsupported Anki table: $table" }
        }
        val projection = columns.joinToString(",") { "`$it` COLLATE BINARY" }
        return database.rawQuery("SELECT $projection FROM `$table` NOT INDEXED", null)
    }
    override fun close() = database.close()
    companion object { private val TABLES = setOf("col", "notes", "cards", "decks", "notetypes", "templates", "fields", "revlog") }
}
