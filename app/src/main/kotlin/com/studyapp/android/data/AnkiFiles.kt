package com.studyapp.android.data

import android.content.Context
import com.github.luben.zstd.ZstdInputStream
import com.studyapp.engine.*
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.security.DigestInputStream
import java.security.MessageDigest
import java.text.Normalizer
import java.time.ZoneId
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.json.*

/** APKG transport adapter. Everything remains private/transient until the shared confirmation. */
@Singleton class AnkiFiles @Inject constructor(@ApplicationContext private val context: Context, private val images: ImageStorage) {
    fun preview(
        input: InputStream, subject: Subject, existing: StudyPack, selectedUnit: String?, keepSchedule: Boolean,
        sourceName: String = "Anki package.apkg", now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault(), checkActive: () -> Unit = {},
    ): StudyImportCandidate {
        val digest = MessageDigest.getInstance("SHA-256")
        val stage = SafeZip.stage(DigestInputStream(input, digest), context.cacheDir, checkActive = checkActive)
        var working: File? = null
        try {
            val work = Files.createTempDirectory(context.cacheDir.toPath(), "anki-transport-").toFile(); working = work
            var expanded = 0L
            fun decompressed(file: File, limit: Long, name: String): File {
                val target = File(work, name)
                file.inputStream().use { source -> ZstdInputStream(source).use { decoded -> target.outputStream().use { output ->
                    var count = 0L; val buffer = ByteArray(32 * 1024)
                    while (true) {
                        checkActive(); val size = decoded.read(buffer); if (size == -1) break; if (size == 0) continue
                        count += size; expanded += size
                        require(count <= limit && expanded <= 512 * 1024 * 1024L) { "Expanded Anki package exceeds supported size" }
                        output.write(buffer, 0, size)
                    }
                } } }
                return target
            }
            val version = stage.files["meta"]?.let { require(it.length() <= 1024) { "Anki package metadata is too large" }; AnkiWire.packageVersion(it.readBytes()) } ?: 1
            val modern = version == 3
            val databaseName = when {
                modern -> "collection.anki21b"
                "collection.anki21b" in stage.files -> error("Compressed Anki package metadata is missing or inconsistent")
                "collection.anki21" in stage.files -> "collection.anki21"
                else -> "collection.anki2"
            }
            val sourceDb = requireNotNull(stage.files[databaseName]) { "Anki collection database is missing" }
            val database = if (modern) decompressed(sourceDb, 128 * 1024 * 1024L, "collection.sqlite") else sourceDb.also { expanded += it.length() }
            database.inputStream().use { stream ->
                val header = ByteArray(16); require(stream.read(header) == 16 && String(header, Charsets.US_ASCII) == "SQLite format 3\u0000") { "Invalid Anki collection database" }
            }
            val indexFile = requireNotNull(stage.files["media"]) { "Anki media index is missing" }
            val mediaIndex = if (modern) decompressed(indexFile, AnkiWire.MAX_INDEX_BYTES.toLong(), "media-index") else indexFile
            require(mediaIndex.length() <= AnkiWire.MAX_INDEX_BYTES) { "Anki media index is too large" }
            data class Entry(val key: String, val name: String, val size: Long? = null, val sha1: ByteArray? = null)
            val entries = if (modern) AnkiWire.mediaIndex(mediaIndex.readBytes()).mapIndexed { index, entry ->
                Entry((entry.legacyZipFilename ?: index.toLong()).toString(), entry.name, entry.size, entry.sha1)
            } else {
                val json = Portability.json.parseToJsonElement(AnkiWire.utf8(mediaIndex.readBytes())).jsonObject
                json.map { (key, value) ->
                    require(key.toIntOrNull()?.let { it >= 0 && it.toString() == key } == true) { "Invalid Anki media entry key" }
                    val name = value.jsonPrimitive; require(name.isString) { "Invalid Anki media filename" }; Entry(key, name.content)
                }
            }
            require(entries.size <= 19_998 && entries.map { it.key }.distinct().size == entries.size) { "Too many or duplicate Anki media entries" }
            val names = mutableSetOf<String>()
            val warnings = mutableListOf<String>()
            val assets = linkedMapOf<String, MediaAsset>(); val files = linkedMapOf<String, File>()
            entries.forEachIndexed { ordinal, entry ->
                checkActive()
                require(entry.name.isNotBlank() && entry.name.length <= 255 && entry.name.none { it.code < 32 || it == '/' || it == '\\' } && entry.name !in setOf(".", "..")) { "Unsafe Anki media filename" }
                require(names.add(Normalizer.normalize(entry.name, Normalizer.Form.NFC).lowercase(Locale.ROOT))) { "Duplicate or ambiguous Anki media filenames" }
                val packed = requireNotNull(stage.files[entry.key]) { "Anki media file is missing: ${entry.name}" }
                val file = if (modern) decompressed(packed, MediaAsset.MAX_MEDIA_BYTES, "media-$ordinal") else packed.also { expanded += it.length(); require(expanded <= 512 * 1024 * 1024L) }
                require(file.length() <= MediaAsset.MAX_MEDIA_BYTES && (entry.size == null || file.length() == entry.size)) { "Anki media length differs from its index" }
                entry.sha1?.let { expected ->
                    val sha = MessageDigest.getInstance("SHA-1")
                    file.inputStream().use { stream -> val buffer = ByteArray(32 * 1024); while (true) { checkActive(); val n = stream.read(buffer); if (n == -1) break; sha.update(buffer, 0, n) } }
                    require(expected.contentEquals(sha.digest())) { "Anki media checksum failed: ${entry.name}" }
                }
                val extension = entry.name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                if (extension in setOf("mp3", "mp4", "wav", "ogg", "m4a", "webm", "css", "js", "woff", "woff2", "ttf")) {
                    warnings += "${entry.name}: Audio/video, scripts and external fonts/styles are not imported."
                } else {
                    val asset = try { images.inspect(file, entry.name, checkActive) }
                    catch (error: IllegalArgumentException) {
                        if (extension in setOf("png", "jpg", "jpeg", "gif", "webp", "svg")) throw error
                        warnings += "${entry.name}: Unsupported media file was not imported."; null
                    }
                    if (asset != null) { assets[entry.name] = asset; files.putIfAbsent(asset.id, file) }
                }
            }
            val known = setOf("meta", "media", "collection.anki2", "collection.anki21", "collection.anki21b") + entries.map { it.key }
            stage.files.keys.filter { it !in known }.forEach { warnings += "$it: File outside the Anki media index was not imported." }
            val collection = AnkiDatabase.read(database, checkActive)
            val sourceHash = digest.digest().joinToString("") { "%02x".format(it) }
            val plan = AnkiImport.plan(subject, collection, sourceName, sourceHash, assets, existing, selectedUnit, keepSchedule, now, zone, checkActive)
            require(StudyBundle.mediaIds(plan.pack) == plan.media.map { it.id }.toSet()) { "Anki import has incomplete image references" }
            return object : StudyImportCandidate {
                override val pack = plan.pack
                override val media = plan.media
                override val warnings = warnings + plan.warnings
                override val locations = plan.locations
                override fun image(id: String): File = requireNotNull(files[id]) { "Image is not part of this Anki package" }
                override fun close() { stage.close(); work.deleteRecursively() }
            }
        } catch (error: Throwable) { stage.close(); working?.deleteRecursively(); throw error }
    }
}
