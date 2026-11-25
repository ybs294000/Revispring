package com.studyapp.android.data

import android.database.Cursor
import com.studyapp.engine.*
import java.io.File
import kotlinx.serialization.json.*

internal data class AnkiRawCard(
    val id: String, val noteId: String, val deckId: String, val ordinal: Int,
    val type: Int, val queue: Int, val due: Long, val interval: Int,
    val factor: Int, val repetitions: Int, val lapses: Int, val originalDue: Long, val originalDeckId: Long,
)
internal data class AnkiCollectionData(
    val createdSeconds: Long, val decks: Map<String, String>, val models: Map<String, AnkiModel>,
    val notes: Map<String, AnkiNote>, val cards: List<AnkiRawCard>,
)

/** Bounded read-only adapter, not an Anki scheduler. No imported SQL or template is executed. */
internal object AnkiDatabase {
    fun read(file: File, checkActive: () -> Unit = {}): AnkiCollectionData = AnkiSqlite(file).use { db ->
        var textBytes = 0L
        var configBytes = 0L
        fun blob(table: String, keys: Map<String, Long>): ByteArray = db.blob(table, "config", keys).also {
            configBytes += it.size; require(configBytes <= 16 * 1024 * 1024) { "Anki model configuration exceeds 16 MiB" }
        }
        fun text(table: String, column: String, keys: Map<String, Long>, maximum: Int): String =
            db.text(table, column, keys, maximum, checkActive).also {
                textBytes += it.toByteArray(Charsets.UTF_8).size
                require(textBytes <= 32 * 1024 * 1024) { "Anki collection text exceeds 32 MiB" }
            }
        fun Cursor.integer(index: Int): Long {
            require(getType(index) == Cursor.FIELD_TYPE_INTEGER) { "Invalid Anki integer" }; return getLong(index)
        }
        fun Cursor.id(index: Int): String = integer(index).also { require(it > 0) { "Invalid Anki identifier" } }.toString()
        fun Long.boundedInt(minimum: Int, maximum: Int): Int {
            require(this in minimum.toLong()..maximum.toLong()) { "Unsupported Anki integer range" }; return toInt()
        }
        val header = db.scan("col", "id", "crt", "ver", limit = 2).use {
            require(it.count == 1 && it.moveToFirst()) { "Invalid Anki collection header" }
            val id = it.id(0).toLong(); val created = it.integer(1); val version = it.integer(2)
            require(created in 0..MAX_EPOCH_MILLIS / 1000 && version in setOf(11L, 18L)) { "Unsupported Anki database version" }
            Triple(id, created, version)
        }
        val noteModels = linkedMapOf<String, String>()
        db.scan("notes", "id", "mid", limit = 50_001).use { cursor ->
            while (cursor.moveToNext()) {
                checkActive(); val id = cursor.id(0)
                require(noteModels.size < 50_000 && noteModels.put(id, cursor.id(1)) == null) { "Duplicate or excessive Anki notes" }
            }
        }
        val usedModels = noteModels.values.toSet()
        require(usedModels.size <= 1000) { "Anki package exceeds 1000 note types" }
        val models = linkedMapOf<String, AnkiModel>()
        val decks = linkedMapOf<String, String>()
        if (header.third == 11L) {
            fun json(column: String) = Portability.json.parseToJsonElement(text("col", column, mapOf("id" to header.first), 20_971_520)).jsonObject
            val rawModels = json("models")
            usedModels.forEach { id ->
                checkActive(); models[id] = AnkiModelFormats.legacy(id, requireNotNull(rawModels[id]) { "Missing Anki model" }.jsonObject)
            }
            json("decks").forEach { (id, value) ->
                require(id.toLongOrNull()?.let { it > 0 } == true && decks.size < 50_000) { "Invalid or excessive Anki decks" }
                val deck = value.jsonObject
                require(deck["id"]?.jsonPrimitive?.content == id) { "Anki deck identity mismatch" }
                decks[id] = deck.getValue("name").jsonPrimitive.let { require(it.isString); it.content }
            }
        } else {
            val fields = mutableMapOf<String, MutableList<AnkiModelFormats.Field>>()
            val templates = mutableMapOf<String, MutableList<AnkiModelFormats.Template>>()
            db.scan("fields", "ntid", "ord", limit = 100_001).use { cursor ->
                var count = 0
                while (cursor.moveToNext()) {
                    checkActive(); require(++count <= 100_000) { "Excessive Anki fields" }
                    val id = cursor.id(0); val ordinal = cursor.integer(1).boundedInt(0, 199)
                    if (id in usedModels) {
                        val values = fields.getOrPut(id) { mutableListOf() }; require(values.size < 200)
                        values += AnkiModelFormats.Field(ordinal, text("fields", "name", mapOf("ntid" to id.toLong(), "ord" to ordinal.toLong()), 100))
                    }
                }
            }
            db.scan("templates", "ntid", "ord", limit = 100_001).use { cursor ->
                var count = 0
                while (cursor.moveToNext()) {
                    checkActive(); require(++count <= 100_000) { "Excessive Anki templates" }
                    val id = cursor.id(0); val ordinal = cursor.integer(1).boundedInt(0, 99)
                    if (id in usedModels) {
                        val values = templates.getOrPut(id) { mutableListOf() }; require(values.size < 100)
                        val keys = mapOf("ntid" to id.toLong(), "ord" to ordinal.toLong())
                        values += AnkiModelFormats.Template(ordinal, text("templates", "name", keys, 300), blob("templates", keys))
                    }
                }
            }
            usedModels.forEach { id ->
                checkActive(); val keys = mapOf("id" to id.toLong())
                models[id] = AnkiModelFormats.normalized(id, text("notetypes", "name", keys, 300), blob("notetypes", keys), fields[id].orEmpty(), templates[id].orEmpty())
            }
            db.scan("decks", "id", limit = 50_001).use { cursor ->
                while (cursor.moveToNext()) {
                    checkActive(); val id = cursor.id(0)
                    require(decks.size < 50_000 && id !in decks) { "Duplicate or excessive Anki decks" }
                    decks[id] = text("decks", "name", mapOf("id" to id.toLong()), 300).replace("\u001f", "::")
                }
            }
        }
        require(decks.values.all { it.isNotBlank() && it.length <= 300 && it.none { c -> c.code < 32 } }) { "Invalid Anki deck name" }
        val notes = noteModels.mapValues { (id, model) ->
            checkActive(); val keys = mapOf("id" to id.toLong())
            AnkiNote(id, model, text("notes", "guid", keys, 128), text("notes", "flds", keys, 2_000_000).split('\u001f', limit = 201),
                text("notes", "tags", keys, 301_000).trim().let { if (it.isEmpty()) emptyList() else it.split(Regex("\\s+"), limit = 1002) }).also {
                it.validate(); require(it.fields.size == models.getValue(model).fields.size) { "Anki note fields do not match model" }
            }
        }
        val cards = mutableListOf<AnkiRawCard>(); val cardIds = mutableSetOf<String>()
        db.scan("cards", "id", "nid", "did", "ord", "type", "queue", "due", "ivl", "factor", "reps", "lapses", "odue", "odid", limit = 100_001).use { cursor ->
            while (cursor.moveToNext()) {
                checkActive(); require(cards.size < 100_000) { "Excessive Anki cards" }
                val card = AnkiRawCard(cursor.id(0), cursor.id(1), cursor.id(2), cursor.integer(3).boundedInt(0, 999),
                    cursor.integer(4).boundedInt(0, 3), cursor.integer(5).boundedInt(-3, 4), cursor.integer(6), cursor.integer(7).boundedInt(-Int.MAX_VALUE, Int.MAX_VALUE),
                    cursor.integer(8).boundedInt(0, Int.MAX_VALUE), cursor.integer(9).boundedInt(0, Int.MAX_VALUE), cursor.integer(10).boundedInt(0, Int.MAX_VALUE), cursor.integer(11), cursor.integer(12))
                require(cardIds.add(card.id) && card.noteId in notes && card.deckId in decks) { "Duplicate or disconnected Anki card" }
                val model = models.getValue(notes.getValue(card.noteId).modelId)
                require(model.cloze || card.ordinal in model.templates.indices) { "Invalid Anki card template" }
                cards += card
            }
        }
        AnkiCollectionData(header.second, decks, models, notes, cards)
    }
}
