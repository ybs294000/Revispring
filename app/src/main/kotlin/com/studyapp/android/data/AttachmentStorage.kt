package com.studyapp.android.data

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.ParcelFileDescriptor
import com.studyapp.engine.*
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.*
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.encodeToString

/** Immutable private audio/PDF files; display names never become filesystem paths. */
@Singleton class AttachmentStorage @Inject constructor(@ApplicationContext context: Context) {
    private val root=File(context.filesDir,"study-attachments")
    fun <T> stable(block: ()->T): T = synchronized(lock,block)
    fun import(input: InputStream,name: String,kind: AttachmentKind,check: ()->Unit = {}): StudyAttachment {
        require(name.isNotBlank() && name.length<=255 && name.none { it.code<32 })
        stable { require(root.isDirectory || root.mkdirs()) }
        val stage=File(root,".stage-${UUID.randomUUID()}");require(stage.mkdir())
        try {
            val file=File(stage,"content");var count=0L
            file.outputStream().use { output -> val bytes=ByteArray(32768)
                while(true) { check();val n=input.read(bytes);if(n<0)break;if(n==0)continue;count+=n;require(count<=MAX_BYTES) { "Attachment exceeds 128 MiB" };output.write(bytes,0,n) };output.fd.sync()
            }
            val inspected=inspect(file,name,kind,check)
            // A repaired immutable object retains its original display metadata, so saved
            // database descriptors and other tracks sharing the asset remain valid.
            val asset=stable {descriptor(inspected.id)?.takeIf {it.copy(name=inspected.name)==inspected}} ?: inspected
            File(stage,"metadata.json").outputStream().use { output -> output.write(Portability.json.encodeToString(asset).toByteArray(Charsets.UTF_8));output.fd.sync() }
            check()
            return stable {
                val target=File(root,asset.id);val old=readVerified(asset.id)
                if(old!=null) old.first
                else {
                    if(target.exists()) {
                        require(target.isDirectory && target.canonicalFile.parentFile==root.canonicalFile)
                        require(file.renameTo(File(target,"content"))) { "Could not repair attachment" }
                        require(File(stage,"metadata.json").renameTo(File(target,"metadata.json")))
                    } else require(stage.renameTo(target)) { "Could not publish attachment" }
                    asset
                }
            }
        } finally { require(stage.canonicalFile.parentFile==root.canonicalFile);stage.deleteRecursively() }
    }
    fun inspect(file: File,name: String,kind: AttachmentKind,check: ()->Unit = {}): StudyAttachment {
        require(file.isFile && file.length() in 1..MAX_BYTES) { "Attachment is empty or exceeds 128 MiB" }
        val id=hash(file,check)
        return when(kind) {
            AttachmentKind.PDF -> {
                val header=file.inputStream().use { input -> ByteArray(5).also { require(input.read(it)==5) } }
                require(header.contentEquals("%PDF-".toByteArray())) { "Not a PDF document" }
                val count=ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor -> PdfRenderer(descriptor).use { it.pageCount } }
                StudyAttachment(id,name,"application/pdf",file.length(),kind,pages=count)
            }
            AttachmentKind.AUDIO -> {
                val prefix=file.inputStream().use { input -> ByteArray(16).let { bytes -> val n=input.read(bytes);bytes.copyOf(maxOf(n,0)) } }
                fun starts(text: String,offset: Int=0)=prefix.size>=offset+text.length && prefix.copyOfRange(offset,offset+text.length).contentEquals(text.toByteArray(Charsets.US_ASCII))
                val mime=when {
                    starts("RIFF") && starts("WAVE",8) -> "audio/wav"
                    starts("fLaC") -> "audio/flac"
                    starts("OggS") -> "audio/ogg"
                    starts("ftyp",4) -> "audio/mp4"
                    prefix.size>=4 && prefix.take(4).map { it.toInt() and 255 }==listOf(0x1a,0x45,0xdf,0xa3) -> "audio/webm"
                    starts("ID3") -> "audio/mpeg"
                    prefix.size>=2 && (prefix[0].toInt() and 255)==255 && (prefix[1].toInt() and 0xf6)==0xf0 -> "audio/aac"
                    prefix.size>=2 && (prefix[0].toInt() and 255)==255 && (prefix[1].toInt() and 0xe0)==0xe0 -> "audio/mpeg"
                    else -> error("Unsupported audio container; use MP3, M4A, AAC, Ogg, WAV, FLAC or WebM audio")
                }
                val extractor=MediaExtractor()
                try {
                    extractor.setDataSource(file.path);var duration=0L;var audio=false
                    for(index in 0 until extractor.trackCount) {
                        check();val format=extractor.getTrackFormat(index);val trackMime=format.getString(MediaFormat.KEY_MIME).orEmpty()
                        require(!trackMime.startsWith("video/")) { "Choose an audio-only file" }
                        if(trackMime.startsWith("audio/")) { audio=true;if(format.containsKey(MediaFormat.KEY_DURATION)) duration=maxOf(duration,format.getLong(MediaFormat.KEY_DURATION)/1000) }
                    }
                    require(audio && duration>0) { "Audio duration could not be read" }
                    StudyAttachment(id,name,mime,file.length(),kind,durationMs=duration)
                } finally { extractor.release() }
            }
        }.also { it.validate() }
    }
    private fun descriptor(id: String): StudyAttachment? {
        if(!validMediaId(id))return null
        val meta=File(File(root,id),"metadata.json")
        if(!meta.isFile || meta.length() !in 1..4096)return null
        return runCatching {Portability.json.decodeFromString<StudyAttachment>(meta.readText(Charsets.UTF_8)).also {it.validate();require(it.id==id)}}.getOrNull()
    }
    fun readVerified(id: String): Pair<StudyAttachment,File>? {
        val asset=descriptor(id) ?: return null;val content=File(File(root,id),"content")
        if(!content.isFile || content.length()!=asset.bytes)return null
        return runCatching {require(hash(content,{})==id);asset to content}.getOrNull()
    }
    private fun hash(file: File,check: ()->Unit): String {
        val digest=MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input -> val bytes=ByteArray(32768);while(true) {check();val n=input.read(bytes);if(n<0)break;if(n>0)digest.update(bytes,0,n)} }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
    companion object { private val lock=Any();private const val MAX_BYTES=128*1024*1024L }
}
