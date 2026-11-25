package com.studyapp.engine

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

data class AnkiMediaEntry(val name: String, val size: Long, val sha1: ByteArray, val legacyZipFilename: Long? = null)

/** Bounded protobuf wire adapter for Anki package metadata, without a runtime Anki dependency.
 * Field numbers follow Anki's published import_export.proto. Unknown ordinary fields are skipped.
 */
object AnkiWire {
    data class Field(val number: Int, val integer: Long? = null, val bytes: ByteArray? = null)
    const val MAX_INDEX_BYTES = 16 * 1024 * 1024
    fun fields(data: ByteArray, maxFields: Int = 100_000, includeFixedFields: Boolean = false): List<Field> {
        require(data.size <= MAX_INDEX_BYTES) { "Anki metadata exceeds size limit" }
        var pos = 0
        fun varint(): Long {
            var value = 0L
            repeat(10) { index ->
                require(pos < data.size) { "Truncated protobuf integer" }
                val byte = data[pos++].toInt() and 255
                require(index < 9 || byte <= 1) { "Protobuf integer overflow" }
                value = value or ((byte and 127).toLong() shl (index * 7))
                if (byte and 128 == 0) return value
            }
            throw IllegalArgumentException("Invalid protobuf integer")
        }
        val out = mutableListOf<Field>()
        var count = 0
        while (pos < data.size) {
            require(++count <= maxFields) { "Too many protobuf fields" }
            val key = varint()
            require(key >= 0 && key ushr 3 in 1..536_870_911) { "Invalid protobuf field number" }
            val number = (key ushr 3).toInt()
            when ((key and 7).toInt()) {
                0 -> out += Field(number, integer = varint())
                1 -> { require(data.size - pos >= 8) { "Truncated fixed64" }; pos += 8; if (includeFixedFields) out += Field(number) }
                2 -> {
                    val length = varint()
                    require(length >= 0 && length <= data.size - pos) { "Truncated protobuf bytes" }
                    val end = pos + length.toInt()
                    out += Field(number, bytes = data.copyOfRange(pos, end)); pos = end
                }
                5 -> { require(data.size - pos >= 4) { "Truncated fixed32" }; pos += 4; if (includeFixedFields) out += Field(number) }
                else -> throw IllegalArgumentException("Unsupported protobuf wire type")
            }
        }
        return out
    }
    fun packageVersion(data: ByteArray): Int {
        val versions = fields(data, 100, includeFixedFields = true).filter { it.number == 1 }
        require(versions.size == 1 && versions.single().integer in 1L..3L) { "Unsupported Anki package version" }
        return versions.single().integer!!.toInt()
    }
    fun mediaIndex(data: ByteArray): List<AnkiMediaEntry> {
        val entries = fields(data, includeFixedFields = true).filter { it.number == 1 }.map { field ->
            val fields = fields(requireNotNull(field.bytes) { "Invalid Anki media entry" }, 100, includeFixedFields = true)
            fun one(number: Int) = fields.filter { it.number == number }.also { require(it.size <= 1) { "Duplicate Anki media property" } }.singleOrNull()
            val name = one(1)?.bytes?.let(::utf8) ?: throw IllegalArgumentException("Missing Anki media name")
            val size = one(2)?.let { requireNotNull(it.integer) { "Invalid Anki media size type" } } ?: 0L
            val sha1 = one(3)?.bytes ?: byteArrayOf()
            val legacy = one(255)?.let { requireNotNull(it.integer) { "Invalid Anki media filename type" } }
            AnkiMediaEntry(name, size, sha1, legacy).also(::validate)
        }
        require(entries.size <= 50_000 && entries.map { it.name }.distinct().size == entries.size) { "Too many or duplicate Anki media files" }
        return entries
    }
    fun encodeMediaIndex(entries: List<AnkiMediaEntry>): ByteArray {
        require(entries.size <= 50_000 && entries.map { it.name }.distinct().size == entries.size)
        val out = ByteArrayOutputStream()
        entries.forEach { entry ->
            validate(entry)
            val nested = ByteArrayOutputStream()
            bytes(nested, 1, entry.name.toByteArray(Charsets.UTF_8))
            integer(nested, 2, entry.size); bytes(nested, 3, entry.sha1)
            entry.legacyZipFilename?.let { integer(nested, 255, it) }
            bytes(out, 1, nested.toByteArray())
            require(out.size() <= MAX_INDEX_BYTES) { "Anki media index exceeds size limit" }
        }
        return out.toByteArray()
    }
    private fun validate(entry: AnkiMediaEntry) {
        require(entry.name.isNotBlank() && entry.name.length <= 255 && entry.name.none { it.code < 32 || it == '/' || it == '\\' } && entry.name !in setOf(".", "..")) { "Invalid Anki media filename" }
        require(entry.size in 0..MediaAsset.MAX_MEDIA_BYTES && entry.sha1.size == 20 && (entry.legacyZipFilename == null || entry.legacyZipFilename in 0..Int.MAX_VALUE.toLong())) { "Invalid Anki media size or checksum" }
    }
    fun utf8(bytes: ByteArray): String = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
    private fun varint(out: ByteArrayOutputStream, value: Long) {
        var rest = value
        while (rest and -128L != 0L) { out.write((rest.toInt() and 127) or 128); rest = rest ushr 7 }
        out.write(rest.toInt())
    }
    private fun integer(out: ByteArrayOutputStream, number: Int, value: Long) { varint(out, number.toLong() shl 3); varint(out, value) }
    private fun bytes(out: ByteArrayOutputStream, number: Int, value: ByteArray) { varint(out, (number.toLong() shl 3) or 2); varint(out, value.size.toLong()); out.write(value) }
}
