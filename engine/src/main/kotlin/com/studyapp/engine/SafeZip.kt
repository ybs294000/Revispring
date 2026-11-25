package com.studyapp.engine

import java.io.Closeable
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.text.Normalizer
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.ZipFile

data class ArchiveLimits(
    val compressedBytes: Long = 256 * 1024 * 1024L,
    val expandedBytes: Long = 512 * 1024 * 1024L,
    val entryBytes: Long = 128 * 1024 * 1024L,
    val entries: Int = 20_000,
    val expansionRatio: Long = 2000,
) {
    init { require(compressedBytes > 0 && expandedBytes > 0 && entryBytes > 0 && entries > 0 && expansionRatio > 0) }
}

/** Extracts into a generated private staging directory, never the live library. No member is
 * available until every entry has passed path, size, ratio and CRC validation. The caller owns
 * the input; cancellation propagates and cleans up staging. Call close after preview/import.
 */
object SafeZip {
    class Staged internal constructor(private val root: File, val files: Map<String, File>, val expandedBytes: Long) : Closeable {
        override fun close() { root.deleteRecursively() }
    }

    fun stage(input: InputStream, privateParent: File, limits: ArchiveLimits = ArchiveLimits(), checkActive: () -> Unit = {}): Staged {
        require(privateParent.isDirectory) { "Archive staging directory is unavailable" }
        val root = Files.createTempDirectory(privateParent.toPath(), "study-import-").toFile()
        try {
            val archive = File(root, "archive.zip")
            archive.outputStream().use { output ->
                copyBounded(input, limits.compressedBytes, checkActive) { buffer, size -> output.write(buffer, 0, size) }
            }
            val data = File(root, "data").apply { require(mkdir()) }
            val files = linkedMapOf<String, File>()
            val identities = mutableSetOf<String>()
            val pathSpellings = mutableMapOf<String, String>()
            var count = 0
            var total = 0L
            ZipFile(archive).use { zip ->
                val members = zip.entries()
                while (members.hasMoreElements()) {
                    checkActive()
                    val entry = members.nextElement()
                    require(++count <= limits.entries) { "Archive has too many entries" }
                    val name = safeName(entry.name, entry.isDirectory)
                    val identity = Normalizer.normalize(name, Normalizer.Form.NFC).lowercase(Locale.ROOT)
                    require(identities.add(identity)) { "Archive contains duplicate or ambiguous paths" }
                    // Implicit parent directories also participate: A/one and a/two must not
                    // silently merge on one filesystem while becoming separate folders on another.
                    val segments = name.split('/')
                    for (end in 1..segments.size) {
                        val prefix = segments.take(end).joinToString("/")
                        val key = Normalizer.normalize(prefix, Normalizer.Form.NFC).lowercase(Locale.ROOT)
                        val prior = pathSpellings.putIfAbsent(key, prefix)
                        require(prior == null || prior == prefix) { "Archive contains ambiguous folder names" }
                    }
                    val target = File(data, name)
                    require(target.canonicalFile.toPath().startsWith(data.canonicalFile.toPath())) { "Unsafe archive path" }
                    if (entry.isDirectory) {
                        require(entry.size == 0L && (target.isDirectory || target.mkdirs())) { "Invalid archive directory" }
                        continue
                    }
                    require(entry.size in 0..limits.entryBytes && entry.size <= limits.expandedBytes - total) { "Archive entry is too large" }
                    require(entry.compressedSize >= 0 && (entry.size == 0L || entry.compressedSize > 0)) { "Invalid compressed entry size" }
                    require(entry.size == 0L || (entry.size - 1) / entry.compressedSize.coerceAtLeast(1) + 1 <= limits.expansionRatio) { "Archive expansion ratio is too large" }
                    require(target.parentFile.isDirectory || target.parentFile.mkdirs()) { "Conflicting archive paths" }
                    require(target.createNewFile()) { "Conflicting archive paths" }
                    val crc = CRC32()
                    val actual = zip.getInputStream(entry).use { source -> target.outputStream().use { output ->
                        copyBounded(source, minOf(limits.entryBytes, limits.expandedBytes - total), checkActive) { buffer, size ->
                            output.write(buffer, 0, size); crc.update(buffer, 0, size)
                        }
                    } }
                    require(actual == entry.size && crc.value == entry.crc) { "Archive entry is corrupt or truncated" }
                    total += actual
                    files[name] = target
                }
            }
            require(files.isNotEmpty()) { "Archive contains no files" }
            checkActive()
            require(archive.delete()) { "Cannot finish archive staging" }
            return Staged(root, files.toMap(), total)
        } catch (error: Throwable) {
            root.deleteRecursively()
            throw error
        }
    }

    private fun safeName(raw: String, directory: Boolean): String {
        require(raw.isNotEmpty() && raw.length <= 1024 && raw.none { it.code < 32 || it.code == 127 || it == '\\' || it == ':' }) { "Unsafe archive path" }
        val name = if (directory) raw.removeSuffix("/") else raw
        val segments = name.split('/')
        require(segments.size <= 100 && segments.all { it.isNotEmpty() && it != "." && it != ".." && it.length <= 255 }) { "Unsafe archive path" }
        return name
    }

    private inline fun copyBounded(input: InputStream, limit: Long, checkActive: () -> Unit, consume: (ByteArray, Int) -> Unit): Long {
        val buffer = ByteArray(32 * 1024)
        var total = 0L
        while (true) {
            checkActive()
            val size = input.read(buffer)
            if (size == -1) return total
            if (size == 0) continue
            require(size <= limit - total) { "Archive exceeds size limit" }
            consume(buffer, size); total += size
        }
    }
}
