package com.studyapp.android.data

import android.content.Context
import android.util.AtomicFile
import com.studyapp.engine.*
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

data class StoredDraft(val draft:EditorDraft,val token:String)
data class DraftProblem(val id:String,val message:String)
data class DraftListing(val drafts:List<StoredDraft>,val problems:List<DraftProblem>)

/** Blocking IO: callers use Dispatchers.IO. CAS tokens prevent late writers resurrecting a discarded draft. */
@Singleton class DraftStore @Inject constructor(@ApplicationContext context:Context) {
    private val root=File(context.noBackupFilesDir,"authoring-drafts-v1")
    companion object {private val lock=Any();const val MAX_DRAFTS=20;const val MAX_TOTAL_BYTES=32L*1024*1024}
    private fun file(id:String):AtomicFile {
        require(id.matches(Regex("[A-Za-z0-9_-]{1,100}")) && validId(id))
        val base=File(root,"$id.json");require(base.canonicalFile.parentFile==root.canonicalFile){"Invalid draft path"};return AtomicFile(base)
    }
    private fun ids():Set<String> {
        if(!root.exists())return emptySet()
        require(root.isDirectory){"Draft storage is unavailable"}
        val files=root.listFiles() ?: throw IOException("Draft storage cannot be listed")
        require(files.size<=MAX_DRAFTS*3){"Draft folder exceeds its file budget"}
        return files.map {entry->
            require(entry.isFile && entry.canonicalFile.parentFile==root.canonicalFile){"Invalid draft storage entry"}
            val match=Regex("([A-Za-z0-9_-]{1,100})\\.json(?:\\.bak|\\.new)?").matchEntire(entry.name)
            requireNotNull(match){"Unknown file in private draft storage"}.groupValues[1]
        }.toSet().also {require(it.size<=MAX_DRAFTS){"Draft count exceeds its budget"}}
    }
    private fun checksum(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
    private fun readInternal(id:String):StoredDraft? {
        val atomic=file(id)
        if(!atomic.baseFile.exists() && !File(atomic.baseFile.path+".bak").exists()){
            require(!File(atomic.baseFile.path+".new").exists()){"An interrupted initial draft has been kept for recovery"};return null
        }
        val bytes=atomic.openRead().use {input->
            val output=java.io.ByteArrayOutputStream();val buffer=ByteArray(8192)
            while(true){val count=input.read(buffer);if(count<0)break;require(output.size().toLong()+count<=DraftFormat.MAX_FILE_BYTES){"Draft exceeds its read budget"};output.write(buffer,0,count)}
            output.toByteArray()
        }
        val draft=DraftFormat.decode(bytes);require(draft.id==id){"Draft identity does not match its file"};return StoredDraft(draft,checksum(bytes))
    }
    fun read(id:String):StoredDraft?=synchronized(lock){readInternal(id)}
    fun list():DraftListing=synchronized(lock){
        val drafts=mutableListOf<StoredDraft>();val problems=mutableListOf<DraftProblem>()
        ids().forEach {id->try {readInternal(id)?.let(drafts::add)}catch(_:Exception){problems+=DraftProblem(id,"This draft could not be read and has been kept. No saved library content was changed.")}}
        DraftListing(drafts.sortedByDescending {it.draft.text.editedAt},problems)
    }
    fun write(next:EditorDraft,expectedToken:String?,checkActive:()->Unit={}):StoredDraft=synchronized(lock){
        checkActive();require(expectedToken==null || validMediaId(expectedToken));val bytes=DraftFormat.encode(next)
        val old=readInternal(next.id);val token=checksum(bytes)
        if(old?.draft==next)return@synchronized old
        require(old?.token==expectedToken){"A newer draft is saved, or this draft was discarded. Reopen it before writing."}
        if(old!=null){require(next.sameIdentity(old.draft) && next.text.revision>old.draft.text.revision){"Draft identity or revision changed"}}
        val existing=ids()
        if(old==null){require(existing.size<MAX_DRAFTS){"There are 20 saved drafts. Resume or discard one before creating another."}
            // Fail closed if any existing record is unreadable; never silently replace it.
            require(existing.asSequence().mapNotNull(::readInternal).none {it.draft.sameEditor(next)}){"This editor already has a saved draft"}
        }
        val currentBytes=existing.filterNot {it==next.id}.sumOf {id->val f=file(id).baseFile;maxOf(f.length(),File(f.path+".bak").length(),File(f.path+".new").length())}
        require(currentBytes+bytes.size<=MAX_TOTAL_BYTES){"Private drafts exceed the 32 MiB storage budget. Existing drafts have been kept."}
        require(root.isDirectory || root.mkdirs()){"Cannot create private draft storage"}
        val atomic=file(next.id);val stream=atomic.startWrite()
        try {var offset=0;while(offset<bytes.size){checkActive();val count=minOf(8192,bytes.size-offset);stream.write(bytes,offset,count);offset+=count};checkActive();atomic.finishWrite(stream)}
        catch(error:Throwable){runCatching {atomic.failWrite(stream)}.exceptionOrNull()?.let(error::addSuppressed);throw error}
        StoredDraft(next,token)
    }
    fun remove(id:String,expectedToken:String)=synchronized(lock){
        require(validMediaId(expectedToken));val old=requireNotNull(readInternal(id)){"Draft is unavailable"}
        require(old.token==expectedToken){"This draft changed. Review it before discarding."};deleteFile(id)
    }
    /** Only an explicitly reviewed unreadable file; a repaired readable draft cannot be removed here. */
    fun removeUnreadable(id:String)=synchronized(lock){
        require(id in ids()){"Draft is unavailable"}
        require(runCatching {readInternal(id)}.isFailure){"This draft is readable again. Review it before discarding."}
        deleteFile(id)
    }
    private fun deleteFile(id:String){
        val atomic=file(id);atomic.delete()
        require(listOf(atomic.baseFile,File(atomic.baseFile.path+".bak"),File(atomic.baseFile.path+".new")).none {it.exists()}){"Could not discard the draft. Its image pins must stay protected."}
    }

}
