package com.studyapp.engine

import java.security.MessageDigest
import kotlinx.serialization.Serializable

/** Exact reversible UTF-16 edit; boundaries always retain complete Unicode code points. */
@Serializable data class TextPatch(val offset:Int,val removed:String,val inserted:String,val before:String,val after:String) {
    val bytes:Int get()=removed.toByteArray(Charsets.UTF_8).size+inserted.toByteArray(Charsets.UTF_8).size+160
    fun validate(){require(offset>=0 && validMediaId(before) && validMediaId(after) && before!=after);TextEdits.checkText(removed);TextEdits.checkText(inserted);require(removed!=inserted)}
    fun forward(text:String):String=replace(text,removed,inserted,before,after)
    fun backward(text:String):String=replace(text,inserted,removed,after,before)
    private fun replace(text:String,expected:String,value:String,from:String,to:String):String {
        validate()
        require(TextEdits.digest(text)==from){"Undo source changed"}
        require(offset<=text.length && expected.length<=text.length-offset && text.regionMatches(offset,expected,0,expected.length)){"Undo span changed"}
        return text.replaceRange(offset,offset+expected.length,value).also {TextEdits.checkText(it);require(TextEdits.digest(it)==to){"Undo result is damaged"}}
    }
}

@Serializable data class TextJournal(
    val current:String,val digest:String,val revision:Long=0,val undo:List<TextPatch> = emptyList(),val redo:List<TextPatch> = emptyList(),
    val editedAt:Long=0,val group:String?=null,val dropped:Long=0,val version:Int=1,
) {
    fun validate(){
        TextEdits.checkHead(this)
        var text=current;undo.asReversed().forEach {text=it.backward(text)}
        text=current;redo.asReversed().forEach {text=it.forward(text)}
    }
}

/** UI-independent journals. Storage adapters validate complete chains before publishing files. */
object TextEdits {
    const val MAX_DOCUMENT_BYTES=2*1024*1024
    const val MAX_PATCH_BYTES=2*1024*1024
    const val MAX_STEPS=100
    const val COALESCE_MS=750L
    fun checkText(text:String){
        require(text.length<=MAX_DOCUMENT_BYTES){"Draft exceeds its text budget"}
        var i=0
        while(i<text.length){val char=text[i];when {Character.isHighSurrogate(char)->{require(i+1<text.length && Character.isLowSurrogate(text[i+1])){"Draft contains incomplete Unicode"};i+=2};Character.isLowSurrogate(char)->throw IllegalArgumentException("Draft contains incomplete Unicode");else->i++}}
        require(text.toByteArray(Charsets.UTF_8).size<=MAX_DOCUMENT_BYTES){"Draft exceeds its UTF-8 budget"}
    }
    fun digest(text:String):String {checkText(text);return MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it)}}
    fun fresh(text:String,at:Long=0):TextJournal {require(validTime(at));return TextJournal(text,digest(text),editedAt=at)}
    internal fun checkHead(journal:TextJournal){
        require(journal.version==1 && journal.revision>=0 && journal.dropped>=0 && validTime(journal.editedAt))
        checkGroup(journal.group)
        require(journal.digest==digest(journal.current)){"Draft text is damaged"}
        require(journal.undo.size+journal.redo.size<=MAX_STEPS)
        var bytes=0L;(journal.undo+journal.redo).forEach {it.validate();bytes+=it.bytes};require(bytes<=MAX_PATCH_BYTES){"Undo history exceeds its budget"}
    }
    private fun checkGroup(group:String?){if(group!=null){require(group.isNotBlank() && group.length<=100);checkText(group)}}
    fun patch(before:String,after:String):TextPatch? {
        checkText(before);checkText(after);if(before==after)return null
        var prefix=0;val max=minOf(before.length,after.length)
        while(prefix<max && before[prefix]==after[prefix])prefix++
        if(prefix>0 && prefix<before.length && Character.isHighSurrogate(before[prefix-1]) && Character.isLowSurrogate(before[prefix]))prefix--
        var suffix=0
        while(suffix<before.length-prefix && suffix<after.length-prefix && before[before.lastIndex-suffix]==after[after.lastIndex-suffix])suffix++
        // The common suffix may start at the low half of a pair with different high halves.
        if(suffix>0){val start=before.length-suffix;if(start>0 && Character.isHighSurrogate(before[start-1]) && Character.isLowSurrogate(before[start]))suffix--}
        return TextPatch(prefix,before.substring(prefix,before.length-suffix),after.substring(prefix,after.length-suffix),digest(before),digest(after))
    }
    private fun revision(journal:TextJournal):Long {require(journal.revision<Long.MAX_VALUE){"Draft revision limit reached"};return journal.revision+1}
    fun change(journal:TextJournal,text:String,at:Long,group:String?=null):TextJournal {
        checkHead(journal);checkText(text);require(validTime(at));checkGroup(group)
        if(text==journal.current)return journal
        val coalesce=group!=null && group==journal.group && at>=journal.editedAt && at-journal.editedAt<=COALESCE_MS && journal.redo.isEmpty() && journal.undo.isNotEmpty()
        val base=if(coalesce)journal.undo.last().backward(journal.current) else journal.current
        val changed=patch(base,text)
        val history=(if(coalesce)journal.undo.dropLast(1) else journal.undo).toMutableList();changed?.let(history::add)
        var bytes=history.sumOf {it.bytes.toLong()};var dropped=journal.dropped
        while(history.size>MAX_STEPS || bytes>MAX_PATCH_BYTES){bytes-=history.removeAt(0).bytes;require(dropped<Long.MAX_VALUE);dropped++}
        return journal.copy(current=text,digest=digest(text),revision=revision(journal),undo=history,redo=emptyList(),editedAt=at,group=if(changed==null)null else group,dropped=dropped)
    }
    fun undo(journal:TextJournal,at:Long):TextJournal {
        checkHead(journal);require(validTime(at));val last=journal.undo.lastOrNull() ?: return journal
        val text=last.backward(journal.current)
        return journal.copy(current=text,digest=last.before,revision=revision(journal),undo=journal.undo.dropLast(1),redo=journal.redo+last,editedAt=at,group=null)
    }
    fun redo(journal:TextJournal,at:Long):TextJournal {
        checkHead(journal);require(validTime(at));val last=journal.redo.lastOrNull() ?: return journal
        val text=last.forward(journal.current)
        return journal.copy(current=text,digest=last.after,revision=revision(journal),undo=journal.undo+last,redo=journal.redo.dropLast(1),editedAt=at,group=null)
    }
}
