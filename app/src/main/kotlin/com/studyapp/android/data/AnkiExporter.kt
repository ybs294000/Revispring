package com.studyapp.android.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.github.luben.zstd.ZstdOutputStream
import com.studyapp.engine.*
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.json.*

data class AnkiExportFile(val file: File, val warnings: List<String>)

/** Writes a common schema-11 interchange DB in legacy or current compressed APKG transport. */
@Singleton class AnkiExporter @Inject constructor(@ApplicationContext private val context: Context, private val images: ImageStorage) {
    fun export(pack: StudyPack, deckIds: Set<String>, modern: Boolean, includeProgress: Boolean, checkActive: () -> Unit = {}): AnkiExportFile = images.withStableImages {
        val folder = File(context.cacheDir, "anki-export-${UUID.randomUUID()}")
        require(folder.mkdir())
        val target = File(context.cacheDir, "anki-${UUID.randomUUID()}.apkg")
        try {
            val selected = pack.decks.filter { it.id in deckIds }
            val required = selected.flatMap { deck -> deck.cards.flatMap { RichText.mediaIds(it.front) + RichText.mediaIds(it.back) } }.toMutableSet()
            val archiveIds = selected.mapNotNull { it.ankiArchiveId }.toSet()
            pack.ankiArchives.filter { it.id in archiveIds }.forEach { required += it.mediaNames.values }
            val verified = required.associateWith { requireNotNull(images.readVerified(it)) { "A required image is missing or corrupt; restore it before exporting" } }
            val plan = AnkiExport.plan(pack, deckIds, verified.mapValues { it.value.asset }, includeProgress, System.currentTimeMillis(), checkActive = checkActive)
            val database = File(folder, "export.sqlite")
            writeDatabase(database, plan, checkActive)
            require(database.length() <= 128 * 1024 * 1024L) { "Anki interchange database exceeds 128 MiB" }
            target.outputStream().use { fileOutput ->
                ZipOutputStream(fileOutput).use { zip ->
                    fun entry(name: String, write: (OutputStream) -> Unit) {
                        checkActive(); zip.putNextEntry(ZipEntry(name))
                        if (modern && name != "meta") {
                            // Closing the compressor finishes the frame without closing the ZIP.
                            ZstdOutputStream(object : java.io.FilterOutputStream(zip) { override fun close() { flush() } }).use(write)
                        } else write(zip)
                        zip.closeEntry()
                    }
                    entry("meta") { it.write(byteArrayOf(8, if (modern) 3 else 1)) }
                    entry(if (modern) "collection.anki21b" else "collection.anki2") { output -> database.inputStream().use { copy(it, output, checkActive) } }
                    val mediaIndex = if (modern) ByteArrayOutputStream().apply {
                        plan.media.forEach { (name, asset) ->
                            val sha = MessageDigest.getInstance("SHA-1")
                            verified.getValue(asset.id).open().use { stream -> val buffer = ByteArray(32768); while (true) { checkActive(); val n = stream.read(buffer); if (n < 0) break; sha.update(buffer, 0, n) } }
                            val record = ByteArrayOutputStream().apply { field(1, name.toByteArray()); write(16); varint(asset.bytes); field(3, sha.digest()) }
                            field(1, record.toByteArray())
                        }
                    }.toByteArray() else JsonObject(plan.media.keys.mapIndexed { i, name -> i.toString() to JsonPrimitive(name) }.toMap()).toString().toByteArray()
                    entry("media") { it.write(mediaIndex) }
                    plan.media.entries.forEachIndexed { ordinal, (_, asset) -> entry(ordinal.toString()) { output -> verified.getValue(asset.id).open().use { copy(it, output, checkActive) } } }
                }
            }
            require(target.length() in 1..256 * 1024 * 1024L) { "Anki package exceeds 256 MiB" }
            checkActive()
            return@withStableImages AnkiExportFile(target, plan.warnings)
        } catch (error: Throwable) { target.delete(); throw error }
        finally { folder.deleteRecursively() } // Only this newly created, private generated directory.
    }
    private fun copy(input: java.io.InputStream, output: OutputStream, check: () -> Unit) {
        val buffer = ByteArray(32768)
        while (true) { check(); val n = input.read(buffer); if (n < 0) break; output.write(buffer, 0, n) }
    }
    private fun ByteArrayOutputStream.varint(number: Long) { var n = number; do { val byte = (n and 127).toInt(); n = n ushr 7; write(byte or if (n > 0) 128 else 0) } while (n > 0) }
    private fun ByteArrayOutputStream.field(number: Int, bytes: ByteArray) { varint((number * 8 + 2).toLong()); varint(bytes.size.toLong()); write(bytes) }
    private fun json(value: Any?): JsonElement = when (value) {
        null -> JsonNull; is JsonElement -> value; is String -> JsonPrimitive(value); is Boolean -> JsonPrimitive(value); is Number -> JsonPrimitive(value)
        is List<*> -> JsonArray(value.map(::json)); is Map<*, *> -> JsonObject(value.entries.associate { it.key.toString() to json(it.value) }); else -> error("Invalid interchange value")
    }
    private fun obj(vararg pairs: Pair<String, Any?>) = json(pairs.toMap())
    private fun writeDatabase(file: File, plan: AnkiExportPlan, check: () -> Unit) {
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.CREATE_IF_NECESSARY or SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.NO_LOCALIZED_COLLATORS).use { db ->
            val tables = mapOf(
                "col" to "id integer primary key,crt integer not null,mod integer not null,scm integer not null,ver integer not null,dty integer not null,usn integer not null,ls integer not null,conf text not null,models text not null,decks text not null,dconf text not null,tags text not null",
                "notes" to "id integer primary key,guid text not null,mid integer not null,mod integer not null,usn integer not null,tags text not null,flds text not null,sfld integer not null,csum integer not null,flags integer not null,data text not null",
                "cards" to "id integer primary key,nid integer not null,did integer not null,ord integer not null,mod integer not null,usn integer not null,type integer not null,queue integer not null,due integer not null,ivl integer not null,factor integer not null,reps integer not null,lapses integer not null,left integer not null,odue integer not null,odid integer not null,flags integer not null,data text not null",
                "revlog" to "id integer primary key,cid integer not null,usn integer not null,ease integer not null,ivl integer not null,lastIvl integer not null,factor integer not null,time integer not null,type integer not null",
                "graves" to "usn integer not null,oid integer not null,type integer not null")
            db.beginTransaction()
            try {
                tables.forEach { (name, columns) -> db.execSQL("CREATE TABLE $name ($columns)") }
                val models = plan.models.associate { entry -> entry.id.toString() to entry.model.let { m -> obj(
                    "id" to entry.id, "name" to m.name, "type" to if (m.cloze) 1 else 0, "mod" to plan.modifiedMillis / 1000, "usn" to -1, "sortf" to 0, "did" to null,
                    "flds" to m.fields.mapIndexed { i, name -> obj("name" to name, "ord" to i, "sticky" to false, "rtl" to false, "font" to "Arial", "size" to 20) },
                    "tmpls" to m.templates.mapIndexed { i, t -> obj("name" to t.name, "ord" to i, "qfmt" to t.front, "afmt" to t.back, "bqfmt" to "", "bafmt" to "", "did" to null) },
                    "css" to m.css, "latexPre" to "", "latexPost" to "", "latexsvg" to false,
                    "req" to if (m.cloze) emptyList<Any>() else m.templates.indices.map { listOf<Any>(it, "any", m.fields.indices.toList()) }) } }
                val decks = plan.decks.mapValues { (id, name) -> obj("id" to id, "name" to name, "desc" to "", "mod" to plan.modifiedMillis / 1000, "usn" to -1, "dyn" to 0, "conf" to 1, "collapsed" to true, "browserCollapsed" to false, "newToday" to listOf(0, 0), "revToday" to listOf(0, 0), "lrnToday" to listOf(0, 0), "timeToday" to listOf(0, 0), "extendNew" to 0, "extendRev" to 0) }
                val options = obj("1" to obj("id" to 1, "name" to "Default", "mod" to 0, "usn" to -1, "maxTaken" to 60, "timer" to 0, "autoplay" to true, "replayq" to true,
                    "new" to obj("delays" to listOf(1, 10), "ints" to listOf(1, 4, 7), "initialFactor" to 2500, "perDay" to 20, "order" to 1, "bury" to true),
                    "rev" to obj("perDay" to 200, "ease4" to 1.3, "fuzz" to .05, "ivlFct" to 1.0, "maxIvl" to 36500, "bury" to true),
                    "lapse" to obj("delays" to listOf(10), "mult" to 0.0, "minInt" to 1, "leechFails" to 8, "leechAction" to 0)))
                db.execSQL("INSERT INTO col VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)", arrayOf<Any>(1, plan.createdSeconds, plan.modifiedMillis, plan.modifiedMillis, 11, 0, 0, 0, "{}", json(models).toString(), json(decks).toString(), options.toString(), "{}"))
                plan.notes.forEach { n ->
                    check()
                    val first = AnkiExport.sortField(n.fields.first())
                    val checksum = MessageDigest.getInstance("SHA-1").digest(first.toByteArray()).take(4).fold(0L) { acc, b -> (acc shl 8) or (b.toLong() and 255) }
                    db.execSQL("INSERT INTO notes VALUES(?,?,?,?,?,?,?,?,?,?,?)", arrayOf<Any>(n.id, n.guid, n.modelId, plan.modifiedMillis / 1000, -1, " " + n.tags.joinToString(" ") + " ", n.fields.joinToString("\u001f"), first, checksum, 0, ""))
                }
                plan.cards.forEach { c -> check(); db.execSQL("INSERT INTO cards VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", arrayOf<Any>(c.id, c.noteId, c.deckId, c.ordinal, plan.modifiedMillis / 1000, -1, c.type, c.queue, c.due, c.interval, c.factor, c.repetitions, c.lapses, 0, 0, 0, 0, "")) }
                db.setTransactionSuccessful()
            } finally { db.endTransaction() }
            db.rawQuery("PRAGMA quick_check", null).use { require(it.moveToFirst() && it.getString(0) == "ok") { "Exported Anki database failed integrity verification" } }
        }
    }
}
