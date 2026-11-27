package com.studyapp.android.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.annotation.RequiresApi
import com.studyapp.engine.*
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.*

data class DocumentPage(val assetId: String, val index: Int, val bitmap: Bitmap, val text: List<PdfTextRun>, val hasTextExtraction: Boolean)

/** Originals are verified before opening. All entry points are called on a worker dispatcher. */
@Singleton class DocumentRenderer @Inject constructor(private val attachments: AttachmentStorage, private val images: ImageStorage, @ApplicationContext private val context: Context) {
    private fun <T> page(asset: StudyAttachment, index: Int, block: (PdfRenderer.Page) -> T): T = attachments.stable {
        require(asset.kind == AttachmentKind.PDF && index in 0 until requireNotNull(asset.pages))
        val stored = requireNotNull(attachments.readVerified(asset.id)) { "PDF is missing or damaged. Restore its bundle." }
        require(stored.first.hasSameContent(asset)) { "PDF metadata differs from its original file" }
        ParcelFileDescriptor.open(stored.second, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor -> PdfRenderer(descriptor).use { renderer ->
            require(renderer.pageCount == asset.pages)
            renderer.openPage(index).use { page -> require(page.width in 1..100000 && page.height in 1..100000) { "This PDF page has an unsupported size" }; block(page) }
        } }
    }
    fun render(asset: StudyAttachment, index: Int, checkActive: () -> Unit = {}): DocumentPage = page(asset, index) { page ->
        checkActive()
        val scale = min(2.0, 2048.0 / max(page.width, page.height))
        val bitmap = Bitmap.createBitmap(max(1, (page.width*scale).roundToInt()), max(1, (page.height*scale).roundToInt()), Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(Color.WHITE); page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY); checkActive()
            DocumentPage(asset.id,index,bitmap, if(Build.VERSION.SDK_INT >= 35) text(page) else emptyList(), Build.VERSION.SDK_INT >= 35)
        } catch(error: Throwable) { bitmap.recycle(); throw error }
    }
    @RequiresApi(35) private fun text(page: PdfRenderer.Page): List<PdfTextRun> {
        var chars = 0
        return page.textContents.asSequence().take(2000).mapNotNull { item ->
            val text = item.text.take(min(20000, (100000-chars).coerceAtLeast(0))); chars += text.length
            if(text.isBlank()) null else {
                val bounds = item.bounds.take(500).mapNotNull { r ->
                    if(!listOf(r.left,r.top,r.right,r.bottom).all { it.isFinite() } || r.width() <= 0 || r.height() <= 0) null else {
                        val left = floor(r.left/page.width*10000).toInt().coerceIn(0,9999); val top = floor(r.top/page.height*10000).toInt().coerceIn(0,9999)
                        PdfRegion(left,top,ceil(r.right/page.width*10000).toInt().coerceIn(left+1,10000),ceil(r.bottom/page.height*10000).toInt().coerceIn(top+1,10000))
                    }
                }
                PdfTextRun(text,bounds)
            }
        }.toList()
    }
    fun selectedText(asset: StudyAttachment,index: Int,region: PdfRegion,checkActive: ()->Unit = {}): String = page(asset,index) { page ->
        region.validate();checkActive()
        val selected=if(Build.VERSION.SDK_INT>=35)selection(page,region,checkActive) else ""
        checkActive();selected.take(20000)
    }
    /** Some framework providers return a whole-page block and unresolved (-1) point
     * boundaries. Resolve bounded text lines through search geometry instead; never pass
     * that whole block off as a selected passage. This is line-level, not OCR/word selection. */
    @RequiresApi(35) private fun selection(page: PdfRenderer.Page,region: PdfRegion,checkActive: ()->Unit): String {
        val lines=page.textContents.asSequence().take(2000).flatMap { it.text.lineSequence() }
            .map(String::trim).filter {it.isNotEmpty()}.take(201).toList()
        require(lines.size<=200 && lines.sumOf {it.length}<=100000) { "This page has too much text for passage extraction. Enter an excerpt or use its image." }
        val left=region.left*page.width/10000f;val top=region.top*page.height/10000f
        val right=region.right*page.width/10000f;val bottom=region.bottom*page.height/10000f
        val result=StringBuilder()
        for(line in lines.distinct()) {
            checkActive()
            if(line.length>1000)continue // An unbounded/provider-generated block is not a reliable line.
            val matched=page.searchText(line).asSequence().take(1000).any {match->match.bounds.asSequence().take(500).any {r->
                listOf(r.left,r.top,r.right,r.bottom).all {it.isFinite()} && r.width()>0 && r.height()>0 &&
                    r.left<right && r.right>left && r.top<bottom && r.bottom>top
            }}
            if(matched) {if(result.isNotEmpty())result.append('\n');result.append(line);if(result.length>=20000)break}
        }
        return result.take(20000).toString()
    }
    fun crop(asset: StudyAttachment, index: Int, region: PdfRegion, owner: String, checkActive: () -> Unit = {}): MediaAsset {
        region.validate()
        val rendered = render(asset,index,checkActive)
        try {
            val b = rendered.bitmap
            val left = region.left*b.width/10000; val top = region.top*b.height/10000
            val right = ((region.right*b.width+9999)/10000).coerceAtMost(b.width); val bottom = ((region.bottom*b.height+9999)/10000).coerceAtMost(b.height)
            val selected = Bitmap.createBitmap(b,left,top,(right-left).coerceAtLeast(1),(bottom-top).coerceAtLeast(1))
            val staged = File.createTempFile("pdf-region-", ".png",context.cacheDir)
            try {
                staged.outputStream().use { output -> check(selected.compress(Bitmap.CompressFormat.PNG,100,output)) }
                checkActive(); return staged.inputStream().use { images.importLeased(it,"PDF page ${index+1} region.png",owner,checkActive) }
            } finally { if(selected !== b)selected.recycle(); staged.delete() }
        } finally { rendered.bitmap.recycle() }
    }
    fun exportOriginal(asset: StudyAttachment, output: java.io.OutputStream, checkActive: () -> Unit = {}) {
        require(asset.kind == AttachmentKind.PDF)
        val stored = requireNotNull(attachments.readVerified(asset.id)) { "PDF file is missing or damaged" }
        require(stored.first.hasSameContent(asset))
        stored.second.inputStream().use { input -> val buffer=ByteArray(32768);while(true){checkActive();val n=input.read(buffer);if(n<0)break;output.write(buffer,0,n)} }
    }
}
