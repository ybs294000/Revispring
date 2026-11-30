package com.studyapp.android.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class StorageCategory(val title:String,val bytes:Long,val files:Int,val complete:Boolean)
data class StorageUsage(val categories:List<StorageCategory>){val bytes:Long get()=categories.sumOf {it.bytes};val complete:Boolean get()=categories.all {it.complete}}

/** File sizes only: never read credentials or traverse aliases outside app-owned roots. */
@Singleton class StorageUsageRepository @Inject constructor(@ApplicationContext private val context:Context){
    fun measure():StorageUsage {
        val roots=listOf(
            "Database & study history" to context.getDatabasePath("studyapp.db").parentFile!!,
            "Images & image journals" to File(context.filesDir,"study-media"),
            "Original audio & PDFs" to File(context.filesDir,"study-attachments"),
            "Unfinished editor drafts" to File(context.noBackupFilesDir,"authoring-drafts-v1"),
            "Temporary files" to context.cacheDir,
        )
        val categories=roots.map {(name,root)->scan(name,listOf(root))}.toMutableList()
        val excludedFiles=setOf("study-media","study-attachments")
        var otherComplete=true
        fun children(directory:File):List<File> {
            if(!directory.exists())return emptyList()
            return try {directory.listFiles()?.toList() ?: emptyList<File>().also {otherComplete=false}}catch(_:Exception){otherComplete=false;emptyList()}
        }
        val other=children(context.filesDir).filter {it.name !in excludedFiles}+children(context.noBackupFilesDir).filter {it.name!="authoring-drafts-v1"}
        val extra=scan("Other private settings & work",other)
        categories+=extra.copy(complete=extra.complete && otherComplete)
        return StorageUsage(categories)
    }
    internal fun scan(title:String,roots:List<File>,limit:Int=100000):StorageCategory {
        require(limit in 1..100000)
        var bytes=0L;var files=0;var visited=0;var complete=true
        val seen=hashSetOf<String>()
        for(root in roots){
            if(!root.exists())continue
            if(java.nio.file.Files.isSymbolicLink(root.toPath())){complete=false;continue}
            val allowed=try {root.canonicalFile}catch(_:Exception){complete=false;continue}
            val pending=java.util.ArrayDeque<File>();pending.add(root)
            while(pending.isNotEmpty()){
                if(++visited>limit){complete=false;break}
                val entry=pending.removeLast()
                try{
                    if(java.nio.file.Files.isSymbolicLink(entry.toPath())){complete=false;continue}
                    val canonical=entry.canonicalFile
                    if(canonical!=allowed && !canonical.path.startsWith(allowed.path+File.separator)){complete=false;continue}
                    if(!seen.add(canonical.path))continue
                    if(entry.isDirectory){val children=entry.listFiles();if(children==null)complete=false else children.forEach(pending::add)}
                    else if(entry.isFile){bytes=Math.addExact(bytes,entry.length());files++}
                    else complete=false
                }catch(_:Exception){complete=false}
            }
            if(visited>limit)break
        }
        return StorageCategory(title,bytes,files,complete)
    }
}
