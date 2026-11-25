package com.studyapp.android.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

// No source-deck FK: provenance is shared across decks and must survive ordinary source edits.
@Entity(tableName = "anki_archives") data class AnkiArchiveRow(@PrimaryKey val id: String, val payload: String)

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `anki_archives` (`id` TEXT NOT NULL, `payload` TEXT NOT NULL, PRIMARY KEY(`id`))")
    }
}
