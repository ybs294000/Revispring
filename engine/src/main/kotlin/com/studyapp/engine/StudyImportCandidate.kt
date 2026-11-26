package com.studyapp.engine

import java.io.Closeable
import java.io.File

/** A completely validated transient import; ownership transfers from parser to preview to commit. */
interface StudyImportCandidate : Closeable {
    val pack: StudyPack
    val media: List<MediaAsset>
    val attachments: List<StudyAttachment> get() = emptyList()
    fun attachment(id: String): File = error("Attachment is not present in this import")
    val warnings: List<String> get() = emptyList()
    val locations: List<MarkdownLocation> get() = emptyList()
    fun image(id: String): File
}

object NoteLinks {
    fun target(url: String): String? = url.takeIf { it.startsWith("note:") }?.removePrefix("note:")?.takeIf(::validId)
}
