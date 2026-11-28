package com.studyapp.engine

import java.io.File
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*

@Serializable data class BundleManifest(
    val format: String = "studyapp-bundle", val version: Int = 1,
    val librarySha256: String, val media: List<MediaAsset> = emptyList(), val attachments: List<StudyAttachment> = emptyList(),
)

/** Versioned portable container. SAF/filesystem and final repository transactions stay in Android. */
object StudyBundle {
    class Candidate internal constructor(
        private val staging: SafeZip.Staged, override val pack: StudyPack, override val media: List<MediaAsset>, override val attachments: List<StudyAttachment> = emptyList(),
    ) : StudyImportCandidate {
        override fun image(id: String): File = requireNotNull(staging.files["media/$id"]) { "Image is not in this bundle" }
        override fun attachment(id: String): File = requireNotNull(staging.files["attachments/$id"]) { "Attachment is not in this bundle" }
        override fun close() = staging.close()
    }

    /** Includes embedded media in historical snapshots as well as current authored content. */
    fun mediaIds(pack: StudyPack): Set<String> {
        val ids = linkedSetOf<String>()
        fun visit(value: JsonElement) {
            when (value) {
                is JsonObject -> value.values.forEach(::visit)
                is JsonArray -> value.forEach(::visit)
                is JsonPrimitive -> if (value.isString && value.content.contains("media:", ignoreCase = true)) ids += RichText.mediaIds(value.content)
            }
        }
        // Original Anki HTML is source metadata, not native Markdown. Its assets are
        // enumerated by the validated filename map, never by interpreting hidden fields.
        visit(Portability.json.encodeToJsonElement(pack.copy(ankiArchives = emptyList())))
        (pack.decks+pack.workspace.trash.flatMap {it.content.decks}).forEach { deck -> deck.cards.forEach { card -> card.native?.occlusion?.let { image -> ids += image.imageId; ids += image.maskedImages.values } } }
        pack.ankiArchives.forEach { ids += it.mediaNames.values }
        return ids
    }

    /** Caller owns output; all supplied media must be referenced, complete and digest-correct. */
    fun write(pack: StudyPack, media: List<MediaAsset>, openMedia: (String) -> InputStream, output: OutputStream, checkActive: () -> Unit = {}) =
        writeWithAttachments(pack,media,openMedia,emptyList(),{ error("No binary attachment supplied") },output,checkActive)

    fun writeWithAttachments(pack: StudyPack, media: List<MediaAsset>, openMedia: (String)->InputStream, attachments: List<StudyAttachment>, openAttachment: (String)->InputStream, output: OutputStream, checkActive: ()->Unit = {}) {
        require(attachments.sortedBy { it.id }==pack.workspace.attachments.sortedBy { it.id }) { "Binary attachment references are incomplete" }
        attachments.forEach { it.validate() }
        require(media.size+attachments.size<=19998) { "Too many bundle files" }
        val library = Portability.encode(pack).toByteArray(Charsets.UTF_8)
        validateMedia(media, mediaIds(pack))
        val manifest = BundleManifest(version=if(attachments.isEmpty())1 else 2, librarySha256 = sha256(library), media = media.sortedBy { it.id },attachments=attachments.sortedBy { it.id })
        val metadata = Portability.json.encodeToString(manifest).toByteArray(Charsets.UTF_8)
        require(metadata.size <= MAX_MANIFEST) { "Bundle manifest is too large" }
        val wrapper = object : FilterOutputStream(output) {
            private var count = 0L
            override fun write(value: Int) { require(count < MAX_COMPRESSED) { "Compressed bundle is too large" }; output.write(value); count++ }
            override fun write(bytes: ByteArray, offset: Int, length: Int) {
                require(length <= MAX_COMPRESSED - count) { "Compressed bundle is too large" }
                output.write(bytes, offset, length); count += length
            }
            override fun close() = flush()
        }
        ZipOutputStream(wrapper).use { zip ->
            fun entry(name: String, bytes: ByteArray) { checkActive(); zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry() }
            entry("manifest.json", metadata); entry("library.json", library)
            var total = library.size.toLong() + metadata.size
            media.sortedBy { it.id }.forEach { asset ->
                checkActive()
                require(asset.bytes <= MAX_EXPANDED - total) { "Bundle is too large" }
                zip.putNextEntry(ZipEntry("media/${asset.id}"))
                val digest = MessageDigest.getInstance("SHA-256")
                var count = 0L
                openMedia(asset.id).use { input ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        checkActive()
                        val size = input.read(buffer); if (size == -1) break; if (size == 0) continue
                        require(size <= asset.bytes - count) { "Media size differs from manifest" }
                        zip.write(buffer, 0, size); digest.update(buffer, 0, size); count += size
                    }
                }
                require(count == asset.bytes && hex(digest.digest()) == asset.id) { "Media is missing or corrupt" }
                zip.closeEntry(); total += count
            }
            attachments.sortedBy { it.id }.forEach { asset ->
                checkActive();require(asset.bytes<=MAX_EXPANDED-total) { "Bundle is too large" }
                zip.putNextEntry(ZipEntry("attachments/${asset.id}"))
                val digest=MessageDigest.getInstance("SHA-256");var count=0L
                openAttachment(asset.id).use { input ->
                    val buffer=ByteArray(32768)
                    while(true) { checkActive();val n=input.read(buffer);if(n<0)break;if(n==0)continue;require(n<=asset.bytes-count) { "Attachment size differs from manifest" };zip.write(buffer,0,n);digest.update(buffer,0,n);count+=n }
                }
                require(count==asset.bytes && hex(digest.digest())==asset.id) { "Attachment is missing or corrupt" }
                zip.closeEntry();total+=count
            }
        }
    }

    fun read(input: InputStream, privateParent: File, checkActive: () -> Unit = {}): Candidate {
        val stage = SafeZip.stage(input, privateParent, checkActive = checkActive)
        try {
            val manifestFile = requireNotNull(stage.files["manifest.json"]) { "Not a Revispring bundle: manifest.json is missing" }
            require(manifestFile.length() <= MAX_MANIFEST) { "Bundle manifest is too large" }
            val manifest = Portability.json.decodeFromString<BundleManifest>(utf8(manifestFile))
            require(manifest.format == "studyapp-bundle" && manifest.version in 1..2 && (manifest.version==2 || manifest.attachments.isEmpty()) && validMediaId(manifest.librarySha256)) { "Unsupported bundle format/version" }
            val libraryFile = requireNotNull(stage.files["library.json"]) { "Bundle study data is missing" }
            require(libraryFile.length() <= Portability.MAX_BYTES) { "Bundle study data exceeds the JSON limit" }
            require(hash(libraryFile, checkActive) == manifest.librarySha256) { "Bundle study data checksum failed" }
            val pack = Portability.decode(utf8(libraryFile))
            validateMedia(manifest.media, mediaIds(pack))
            require(manifest.attachments.sortedBy { it.id }==pack.workspace.attachments.sortedBy { it.id }) { "Bundle attachment definitions differ from library" }
            require(manifest.media.size+manifest.attachments.size<=19998 && manifest.attachments.map { it.id }.distinct().size==manifest.attachments.size)
            manifest.attachments.forEach { it.validate() }
            val expected = setOf("manifest.json", "library.json") + manifest.media.map { "media/${it.id}" } + manifest.attachments.map { "attachments/${it.id}" }
            require(stage.files.keys == expected) { "Bundle contains missing or unexpected files" }
            manifest.media.forEach { asset ->
                checkActive()
                val file = stage.files.getValue("media/${asset.id}")
                require(file.length() == asset.bytes && hash(file, checkActive) == asset.id) { "Bundle media checksum failed" }
            }
            manifest.attachments.forEach { asset ->
                checkActive();val file=stage.files.getValue("attachments/${asset.id}")
                require(file.length()==asset.bytes && hash(file,checkActive)==asset.id) { "Bundle attachment checksum failed" }
            }
            checkActive()
            return Candidate(stage, pack, manifest.media,manifest.attachments)
        } catch (error: Throwable) { stage.close(); throw error }
    }

    private fun validateMedia(media: List<MediaAsset>, refs: Set<String>) {
        require(media.size <= 19_998 && media.map { it.id }.distinct().size == media.size) { "Duplicate or excessive bundle media" }
        media.forEach { it.validate() }
        require(media.map { it.id }.toSet() == refs) { "Bundle media references are incomplete or unexpected" }
    }
    private fun utf8(file: File): String = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(file.readBytes())).toString().removePrefix("\uFEFF")
    private fun hash(file: File, checkActive: () -> Unit): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(32 * 1024)
            while (true) { checkActive(); val n = input.read(buffer); if (n == -1) break; digest.update(buffer, 0, n) }
        }
        return hex(digest.digest())
    }
    private fun sha256(bytes: ByteArray) = hex(MessageDigest.getInstance("SHA-256").digest(bytes))
    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }
    private const val MAX_MANIFEST = 4 * 1024 * 1024
    private const val MAX_EXPANDED = 512 * 1024 * 1024L
    private const val MAX_COMPRESSED = 256 * 1024 * 1024L
}
