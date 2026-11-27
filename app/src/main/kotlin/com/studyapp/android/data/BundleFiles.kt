package com.studyapp.android.data

import android.content.Context
import com.studyapp.engine.StudyBundle
import com.studyapp.engine.StudyPack
import com.studyapp.engine.*
import java.nio.ByteBuffer
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.*

/** Blocking I/O adapter. The ViewModel dispatches import/export work off the main thread. */
@Singleton class BundleFiles @Inject constructor(@ApplicationContext private val context: Context, private val images: ImageStorage, private val attachments: AttachmentStorage = AttachmentStorage(context)) {
    private val cleanup = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun previewMarkdown(input: InputStream, subject: Subject, units: List<Chapter>, selectedUnit: String?, checkActive: () -> Unit = {}): StudyImportCandidate {
        val staging = SafeZip.stage(input, context.cacheDir, checkActive = checkActive)
        try {
            val markdown = linkedMapOf<String, String>()
            val media = linkedMapOf<String, MediaAsset>()
            val warnings = mutableListOf<String>()
            var textBytes = 0L
            staging.files.toSortedMap().forEach { (path, file) ->
                checkActive()
                if (path.split('/').any { it in setOf(".obsidian", ".trash", "__MACOSX") }) {
                    warnings += "$path: Application metadata not imported"
                    return@forEach
                }
                when (path.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT)) {
                    "md", "markdown" -> {
                        require(file.length() <= 320_000) { "Markdown file is too large: $path" }
                        textBytes += file.length()
                        require(textBytes <= Portability.MAX_BYTES) { "Markdown bundle text exceeds 20 MiB" }
                        markdown[path] = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(file.readBytes())).toString()
                    }
                    "png", "jpg", "jpeg", "webp", "gif", "svg" -> try {
                        media[path] = images.inspect(file, path.substringAfterLast('/'), checkActive)
                    } catch (error: IllegalArgumentException) { warnings += "$path: ${error.message ?: "Unsupported image"}" }
                    else -> warnings += "$path: File type not imported"
                }
            }
            val plan = MarkdownImport.plan(subject, markdown, media, units, selectedUnit, checkActive)
            val mediaPaths = media.entries.associate { it.value.id to it.key }
            return object : StudyImportCandidate {
                override val pack = plan.pack
                override val media = plan.media
                override val warnings = warnings + plan.warnings
                override val locations = plan.locations
                override fun image(id: String): File = staging.files.getValue(mediaPaths.getValue(id))
                override fun close() = staging.close()
            }
        } catch (error: Throwable) { staging.close(); throw error }
    }

    fun preview(input: InputStream, checkActive: () -> Unit = {}): StudyBundle.Candidate {
        val candidate = StudyBundle.read(input, context.cacheDir, checkActive)
        try {
            candidate.media.forEach { asset ->
                checkActive()
                require(images.inspect(candidate.image(asset.id), asset.name, checkActive) == asset) { "Image metadata does not match its bytes" }
            }
            candidate.attachments.forEach { asset ->
                checkActive();require(attachments.inspect(candidate.attachment(asset.id),asset.name,asset.kind,checkActive)==asset) { "Attachment metadata does not match its bytes" }
            }
            return candidate
        } catch (error: Throwable) { candidate.close(); throw error }
    }

    fun export(pack: StudyPack, checkActive: () -> Unit = {}): File = images.withStableImages {
        val media = StudyBundle.mediaIds(pack).map { id ->
            checkActive(); requireNotNull(images.readVerified(id)) { "An image is missing or damaged; export was not written" }.asset
        }
        val file = File.createTempFile("study-export-", ".zip", context.cacheDir)
        try {
            file.outputStream().use { output ->
                attachments.stable {
                    StudyBundle.writeWithAttachments(pack,media,{ id -> requireNotNull(images.readVerified(id)) { "Image is missing or damaged" }.open() },pack.workspace.attachments,{ id -> requireNotNull(attachments.readVerified(id)) { "Audio or PDF attachment is missing or damaged" }.second.inputStream() },output,checkActive)
                }
                output.fd.sync()
            }
            return@withStableImages file
        } catch (error: Throwable) { file.delete(); throw error }
    }

    /** Publish immutable media before the DB transaction; failed imports can leave unreferenced
     * objects, but never records pointing at absent media. Reclamation must account for history.
     */
    fun publishImages(candidate: StudyImportCandidate, leaseOwner: String = "legacy", checkActive: () -> Unit = {}) {
        candidate.media.forEach { asset ->
            checkActive()
            val actual = candidate.image(asset.id).inputStream().use { images.importLeased(it, asset.name, leaseOwner, checkActive) }
            require(actual == asset) { "Image changed after preview" }
        }
        candidate.attachments.forEach { asset ->
            checkActive();val actual=candidate.attachment(asset.id).inputStream().use { attachments.import(it,asset.name,asset.kind,checkActive) }
            require(actual.hasSameContent(asset)) { "Attachment changed after preview" }
        }
    }

    /** Text-only imports keep references, with explicit warnings when their bytes are absent. */
    fun referenceWarnings(pack: StudyPack): List<String> {
        val imageCount=images.withStableImages {StudyBundle.mediaIds(pack).count {images.readVerified(it)==null}}
        val attachmentCount=attachments.stable {pack.workspace.attachments.count {attachments.readVerified(it.id)?.first?.hasSameContent(it)!=true}}
        return buildList {
            if(imageCount>0)add("$imageCount referenced images are missing locally. JSON does not contain their bytes; restore a portable ZIP bundle.")
            if(attachmentCount>0)add("$attachmentCount referenced audio/PDF files are missing locally. JSON does not contain their bytes; restore a portable ZIP bundle.")
        }
    }

    fun discard(candidate: StudyImportCandidate) { cleanup.launch { candidate.close() } }
}
