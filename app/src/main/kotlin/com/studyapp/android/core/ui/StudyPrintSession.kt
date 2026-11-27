package com.studyapp.android.core.ui

import android.content.Context
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.*
import android.webkit.WebView
import androidx.compose.runtime.*
import com.studyapp.android.data.ImageStorage
import com.studyapp.engine.*
import kotlinx.coroutines.*
import java.util.concurrent.atomic.AtomicBoolean

/** No activity is retained here. Pins survive activity disposal until the adapter finishes. */
internal class StudyPrintMaterial private constructor(val title: String,val html: String,val warnings: List<String>,private val images: ImageStorage,private val owner: String): AutoCloseable {
    private val closed=AtomicBoolean()
    override fun close(){if(closed.compareAndSet(false,true))cleanup.launch {runCatching {images.releaseLease(owner)}}}
    companion object {
        private val cleanup=CoroutineScope(SupervisorJob()+Dispatchers.IO)
        fun prepare(context: Context,content: StudyPrintContent): StudyPrintMaterial {
            val images=ImageStorage(context.applicationContext);val owner="print-${newId()}"
            try {
                val formatted=StudyPrinting.format(content,owner)
                images.pinForPrint(owner,formatted.images.keys)
                return StudyPrintMaterial(StudyPrinting.documentName(content.title),formatted.html,content.warnings,images,owner)
            } catch(error: Throwable){images.releaseLease(owner);throw error}
        }
    }
}

internal enum class StudyPrintStatus { LOADING,READY,PRINTING,FINISHED,ERROR }
internal class StudyPrintSession(context: Context,private val material: StudyPrintMaterial) {
    var status by mutableStateOf(StudyPrintStatus.LOADING);private set
    var rendererWarnings by mutableIntStateOf(0);private set
    private var detached=false;private var closed=false;private var waiting=false
    private var activeAdapter:PrintDocumentAdapter?=null
    private var layoutSignal:CancellationSignal?=null
    private var writeSignal:CancellationSignal?=null
    private val began=android.os.SystemClock.uptimeMillis()
    val view=RichWebView(context.applicationContext,ready={_,_,errors -> rendererWarnings=errors;awaitReady()},failed={status=StudyPrintStatus.ERROR})
    init {view.showDocument(material.html,1f)}
    private fun awaitReady() {
        if(closed || waiting || status!=StudyPrintStatus.LOADING)return
        waiting=true
        fun poll() {
            if(closed || status!=StudyPrintStatus.LOADING)return
            if(android.os.SystemClock.uptimeMillis()-began>30000){status=StudyPrintStatus.ERROR;return}
            view.evaluateJavascript("document.readyState==='complete' && document.body.getAttribute('data-render-ready')==='true' && (!document.fonts || document.fonts.status==='loaded') && Array.from(document.images).every(function(i){return i.complete && i.naturalWidth>0})") {value->
                if(closed || status!=StudyPrintStatus.LOADING)return@evaluateJavascript
                if(value=="true")view.postVisualStateCallback(0,object:WebView.VisualStateCallback(){override fun onComplete(requestId: Long){if(!closed && status==StudyPrintStatus.LOADING)status=StudyPrintStatus.READY}})
                else view.postDelayed({poll()},100)
            }
        }
        poll()
    }
    fun adapter(): PrintDocumentAdapter {
        check(!closed && status==StudyPrintStatus.READY)
        val delegate=view.createPrintDocumentAdapter(material.title)
        status=StudyPrintStatus.PRINTING
        return object:PrintDocumentAdapter() {
            private var finished=false
            override fun onStart(){if(!closed && !detached)delegate.onStart()}
            override fun onLayout(old: PrintAttributes?,new: PrintAttributes,signal: CancellationSignal,callback: LayoutResultCallback,extras: Bundle?) {
                if(closed || detached){callback.onLayoutCancelled();return}
                layoutSignal=signal;delegate.onLayout(old,new,signal,callback,extras)
            }
            override fun onWrite(pages: Array<out PageRange>,destination: ParcelFileDescriptor,signal: CancellationSignal,callback: WriteResultCallback) {
                if(closed || detached){callback.onWriteCancelled();return}
                writeSignal=signal;delegate.onWrite(pages,destination,signal,callback)
            }
            override fun onFinish(){if(finished)return;finished=true;try{delegate.onFinish()}finally{activeAdapter=null;layoutSignal=null;writeSignal=null;status=StudyPrintStatus.FINISHED;if(detached)close()}}
        }.also {activeAdapter=it}
    }
    fun detach(){
        if(closed)return
        detached=true
        if(status==StudyPrintStatus.PRINTING) {
            // An activity-bound framework adapter may be abandoned without onFinish when its
            // owner is destroyed. Cancel native work before destroying the rendering view.
            runCatching {layoutSignal?.cancel()};runCatching {writeSignal?.cancel()}
            runCatching {activeAdapter?.onFinish()}
        }
        close()
    }
    private fun close(){if(closed)return;closed=true;view.dispose();material.close()}
}
