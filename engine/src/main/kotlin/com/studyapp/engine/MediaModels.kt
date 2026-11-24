package com.studyapp.engine

import kotlinx.serialization.Serializable

fun validMediaId(value: String): Boolean = value.length == 64 && value.all { it in '0'..'9' || it in 'a'..'f' }

/** The id is the SHA256 of the exact stored bytes. name is display metadata, never a filesystem path. */
@Serializable data class MediaAsset(
    val id: String, val name: String, val mimeType: String, val bytes: Long,
    val width: Int = 0, val height: Int = 0, val durationMillis: Long = 0,
) {
    fun validate() {
        require(validMediaId(id) && name.isNotBlank() && name.length <= 255 && name.none { it.code < 32 }) { "Invalid media identity or name" }
        require(mimeType in SUPPORTED_MEDIA_TYPES && bytes in 1..MAX_MEDIA_BYTES) { "Unsupported or oversized media file" }
        if (mimeType.startsWith("image/")) {
            require(bytes <= 20 * 1024 * 1024) { "Image file exceeds 20 MiB" }
            require(width in 1..12000 && height in 1..12000 && width.toLong() * height <= 40_000_000) { "Image dimensions are too large" }
            if (mimeType == "image/svg+xml") require(bytes <= 2 * 1024 * 1024) { "SVG file exceeds 2 MiB" }
        } else require(width in 0..12000 && height in 0..12000)
        require(durationMillis in 0..24 * 60 * 60_000L)
    }
    companion object {
        const val MAX_MEDIA_BYTES = 100 * 1024 * 1024L
        val SUPPORTED_MEDIA_TYPES = setOf("image/png", "image/jpeg", "image/webp", "image/gif", "image/svg+xml", "audio/mpeg", "audio/ogg", "audio/wav", "audio/mp4", "video/mp4", "video/webm")
    }
}

@Serializable data class AnkiTemplate(val name: String, val front: String, val back: String)
@Serializable data class AnkiModel(
    val id: String, val name: String, val cloze: Boolean = false, val fields: List<String>,
    val templates: List<AnkiTemplate>, val css: String = "",
) {
    fun validate() {
        require(validId(id) && name.isNotBlank() && name.length <= 300)
        require(fields.size in 1..200 && fields.distinct().size == fields.size && fields.all { it.isNotBlank() && it.length <= 100 }) { "Invalid Anki fields" }
        require(templates.size in 1..100 && templates.all { it.name.isNotBlank() && it.name.length <= 300 && it.front.length <= 100000 && it.back.length <= 100000 })
        require(css.length <= 100000)
    }
}
@Serializable data class AnkiNote(
    val id: String, val modelId: String, val guid: String, val fields: List<String>, val tags: List<String> = emptyList(),
) {
    fun validate() {
        require(validId(id) && validId(modelId) && guid.isNotBlank() && guid.length <= 128)
        require(fields.size in 1..200 && fields.all { it.length <= 100000 } && fields.sumOf { it.length.toLong() } <= 2_000_000)
        require(tags.size <= 1000 && tags.all { it.length in 1..300 })
    }
}
@Serializable data class AnkiCardOrigin(
    val noteId: String, val templateOrdinal: Int, val clozeOrdinal: Int? = null,
    val frontHash: String, val backHash: String,
) {
    fun validate() {
        require(validId(noteId) && templateOrdinal in 0..99 && (clozeOrdinal == null || clozeOrdinal in 1..1000))
        require(validMediaId(frontHash) && validMediaId(backHash))
    }
}
