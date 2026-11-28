package com.studyapp.android.data

import android.content.Context
import android.graphics.BitmapFactory
import com.studyapp.engine.MediaAsset
import com.studyapp.engine.Portability
import com.studyapp.engine.SafeSvg
import com.studyapp.engine.validId
import com.studyapp.engine.validMediaId
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.encodeToString

/** Blocking private-file adapter; callers use Dispatchers.IO. Imported names never become paths.
 * Immutable objects are reclaimed only by coherent maintenance with persistent draft/import pins.
 */
@Singleton class ImageStorage @Inject constructor(@ApplicationContext context: Context) {
    private val root = File(context.filesDir, "study-media")
    private val lock get() = storageLock
    private val leases = MediaLeases(context.filesDir)

    /** The caller owns [input]. Cancellation checks run between bounded reads and before publication. */
    fun import(input: InputStream, name: String, checkActive: () -> Unit = {}): MediaAsset = importLeased(input, name, "legacy", checkActive)

    fun importLeased(input: InputStream, name: String, owner: String, checkActive: () -> Unit = {}): MediaAsset {
        require(name.isNotBlank() && name.length <= 255 && name.none { it.code < 32 }) { "Invalid image name" }
        synchronized(lock) { require(root.isDirectory || root.mkdirs()) { "Cannot create private media storage" } }
        val stage = File(root, ".stage-${UUID.randomUUID()}")
        require(stage.mkdir()) { "Cannot stage image" }
        try {
            val bytes = File(stage, "content")
            val digest = MessageDigest.getInstance("SHA-256")
            var count = 0L
            bytes.outputStream().use { output ->
                val buffer = ByteArray(32 * 1024)
                while (true) {
                    checkActive()
                    val read = input.read(buffer)
                    if (read == -1) break
                    if (read == 0) continue
                    count += read
                    require(count <= MAX_BYTES) { "Image exceeds 20 MiB" }
                    output.write(buffer, 0, read); digest.update(buffer, 0, read)
                }
                output.fd.sync()
            }
            require(count > 0) { "Empty image" }
            val id = digest.digest().joinToString("") { "%02x".format(it) }
            val asset = validateImage(bytes, id, count, name)
            File(stage, "metadata.json").outputStream().use { output ->
                output.write(Portability.json.encodeToString(asset).toByteArray(Charsets.UTF_8)); output.fd.sync()
            }
            checkActive()
            synchronized(lock) {
                val target = File(root, id)
                if (target.exists() && id !in leases.read().managed) leases.acquire("legacy", id)
                leases.acquire(owner, id) // Journal before publication; survives process death and GC races.
                if (target.exists()) {
                    // Good objects remain immutable. Validated bytes with this exact SHA can
                    // repair a damaged/missing file or sidecar without changing any references.
                    if (readVerified(id) == null) {
                        require(target.isDirectory) { "Image storage is damaged" }
                        require(File(stage, "metadata.json").renameTo(File(target, "metadata.json"))) { "Could not repair image metadata" }
                        require(bytes.renameTo(File(target, "content"))) { "Could not repair image bytes" }
                        require(readVerified(id) != null) { "Image repair verification failed" }
                    }
                } else require(stage.renameTo(target)) { "Cannot save image" }
            }
            return asset
        } finally {
            // Only this adapter's generated staging directory, never any caller-provided path.
            stage.deleteRecursively()
        }
    }

    /** Validate staged bytes without publishing an object during an import preview. */
    fun inspect(file: File, name: String, checkActive: () -> Unit = {}): MediaAsset {
        require(file.isFile && file.length() in 1..MAX_BYTES) { "Image is missing or too large" }
        val digest = MessageDigest.getInstance("SHA-256")
        var count = 0L
        file.inputStream().use { input ->
            val buffer = ByteArray(32 * 1024)
            while (true) {
                checkActive()
                val read = input.read(buffer); if (read == -1) break; if (read == 0) continue
                count += read; require(count <= MAX_BYTES) { "Image exceeds 20 MiB" }; digest.update(buffer, 0, read)
            }
        }
        return validateImage(file, digest.digest().joinToString("") { "%02x".format(it) }, count, name)
    }

    private fun validateImage(file: File, id: String, count: Long, name: String): MediaAsset {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        val mime = bounds.outMimeType
        if (mime !in RASTER_TYPES) {
            val prefix = file.inputStream().use { input -> val buffer = ByteArray(512); val read = input.read(buffer); if (read > 0) String(buffer, 0, read, Charsets.UTF_8) else "" }
            require(count <= 2 * 1024 * 1024 && prefix.trimStart('\uFEFF', ' ', '\t', '\r', '\n').startsWith('<')) { "Unsupported image; use PNG, JPEG, WebP, GIF or a plain SVG up to 2 MiB" }
            val size = SafeSvg.inspect(file.readBytes())
            return MediaAsset(id, name, "image/svg+xml", count, size.width, size.height).also { it.validate() }
        }
        val asset = MediaAsset(id, name, mime, count, bounds.outWidth, bounds.outHeight)
        asset.validate()
        // Bounds alone accept corrupt/truncated inputs. Require an actual bounded decode too.
        val sample = BitmapFactory.Options().apply {
            inSampleSize = 1
            while (bounds.outWidth / inSampleSize > 1024 || bounds.outHeight / inSampleSize > 1024) inSampleSize *= 2
        }
        val bitmap = BitmapFactory.decodeFile(file.path, sample)
        require(bitmap != null) { "Image data could not be decoded" }
        bitmap.recycle()
        return asset
    }

    data class VerifiedImage(val asset: MediaAsset, val file: File) {
        fun open(): InputStream = FileInputStream(file)
    }

    /** Verify bytes before serving/exporting; a missing or corrupt image is never a successful read. */
    fun readVerified(id: String): VerifiedImage? {
        if (!validMediaId(id)) return null
        val folder = File(root, id)
        val metadata = File(folder, "metadata.json")
        val content = File(folder, "content")
        if (!metadata.isFile || metadata.length() !in 1..4096 || !content.isFile || content.length() !in 1..MAX_BYTES) return null
        return try {
            val asset = Portability.json.decodeFromString<MediaAsset>(metadata.readText(Charsets.UTF_8))
            asset.validate()
            if (asset.id != id || asset.mimeType !in RASTER_TYPES + "image/svg+xml" || asset.bytes != content.length()) return null
            val digest = MessageDigest.getInstance("SHA-256")
            content.inputStream().use { input ->
                val buffer = ByteArray(32 * 1024)
                while (true) { val read = input.read(buffer); if (read == -1) break; digest.update(buffer, 0, read) }
            }
            if (digest.digest().joinToString("") { "%02x".format(it) } != id) return null
            if (asset.mimeType == "image/svg+xml") {
                val size = SafeSvg.inspect(content.readBytes())
                return if (size.width == asset.width && size.height == asset.height) VerifiedImage(asset, content) else null
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(content.path, bounds)
            if (bounds.outMimeType != asset.mimeType || bounds.outWidth != asset.width || bounds.outHeight != asset.height) null else VerifiedImage(asset, content)
        } catch (_: IllegalArgumentException) { null } catch (_: java.io.IOException) { null }
    }

    fun export(id: String, output: OutputStream) {
        val image = requireNotNull(readVerified(id)) { "Image is missing or damaged" }
        image.open().use { it.copyTo(output) }
    }

    /** Persistent draft/undo ownership; missing IDs stay pinned for a later exact-byte repair. */
    fun pinForDraft(owner:String,ids:Set<String>) = synchronized(lock){
        require(validId(owner) && ids.size<=10000 && ids.all(::validMediaId))
        if(ids.isEmpty())return@synchronized
        val before=leases.read();val managed=before.managed+ids;val owned=before.owners[owner].orEmpty()+ids
        require(managed.size<=100000 && (owner in before.owners || before.owners.size<10000))
        leases.write(before.copy(managed=managed,owners=before.owners+(owner to owned)))
    }
    /** Protect a bounded verified print snapshot from concurrent cleanup. Publish no partial pin. */
    fun pinForPrint(owner: String, ids: Set<String>) = synchronized(lock) {
        require(validId(owner) && ids.size <= 200) { "Print at most 200 images at once" }
        var bytes=0L;var pixels=0L
        ids.forEach {id ->
            val image=requireNotNull(readVerified(id)) { "A worksheet image is missing or damaged. Restore its bundle before printing." }
            bytes+=image.asset.bytes;pixels+=image.asset.width.toLong()*image.asset.height
            require(bytes<=64L*1024*1024 && pixels<=50_000_000) { "This worksheet contains too many image bytes/pixels. Print fewer items." }
        }
        recoverInterruptedPrintPins()
        try {ids.forEach {leases.acquire(owner,it)};activePrintOwners.add(owner)}catch(error: Exception){leases.release(owner);throw error}
    }
    /** Only print-job pins from a dead process are expendable; drafts/imports stay protected. */
    fun recoverInterruptedPrintPins() = synchronized(lock) {
        val before=leases.read()
        val stale=before.owners.keys.filter {printOwner.matches(it) && it !in activePrintOwners}.toSet()
        if(stale.isNotEmpty())leases.write(before.copy(owners=before.owners-stale))
    }
    fun releaseLease(owner: String) = synchronized(lock) { leases.release(owner);activePrintOwners.remove(owner);Unit }
    fun <T> withStableImages(block: () -> T): T = synchronized(lock, block)
    /** Delete only journalled, released objects; preserve unknown old files and all active pins. */
    fun reclaim(references: Set<String>): MediaCleanup = synchronized(lock) {
        require(references.all(::validMediaId))
        val before = leases.read()
        val pinned = before.owners.values.flatten().toSet()
        val candidates = before.managed - references - pinned
        var removed = 0; var bytes = 0L
        val gone = mutableSetOf<String>()
        candidates.forEach { id ->
            val folder = File(root,id)
            require(folder.canonicalFile.parentFile == root.canonicalFile) { "Invalid media storage path" }
            if (!folder.exists()) { gone += id; return@forEach }
            val content = File(folder,"content"); val metadata = File(folder,"metadata.json")
            val size = content.length()
            if ((!content.exists() || content.delete()) && (!metadata.exists() || metadata.delete()) && folder.delete()) {
                gone += id; removed++; bytes += size
            }
        }
        if (gone.isNotEmpty()) leases.write(before.copy(managed = before.managed - gone))
        val protected = root.listFiles().orEmpty().count { validMediaId(it.name) && (it.name in pinned || it.name !in before.managed) }
        MediaCleanup(removed,bytes,protected)
    }

    companion object {
        // Instances created by previews, workers and tests must coordinate with each other.
        private val storageLock = Any()
        private val activePrintOwners=mutableSetOf<String>()
        private val printOwner=Regex("print-[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")
        private const val MAX_BYTES = 20 * 1024 * 1024L
        private val RASTER_TYPES = setOf("image/png", "image/jpeg", "image/webp", "image/gif")
    }
}
