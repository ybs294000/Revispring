package com.studyapp.android.features.documents.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.studyapp.engine.*
import kotlin.math.*

internal fun HighlightColor.paint() = when(this) {HighlightColor.YELLOW->Color(0xFFFFD600);HighlightColor.BLUE->Color(0xFF42A5F5);HighlightColor.GREEN->Color(0xFF66BB6A);HighlightColor.PINK->Color(0xFFEC407A)}

@Composable internal fun PdfViewport(bitmap: Bitmap,page: Int,zoom: Float,selection: PdfRegion?,annotations: List<PdfAnnotation>,change: (PdfRegion)->Unit) {
    val currentChange by rememberUpdatedState(change)
    key(page) {
        val horizontal=rememberScrollState();val vertical=rememberScrollState()
        BoxWithConstraints(Modifier.fillMaxWidth().heightIn(min=180.dp,max=550.dp)) {
            val width=maxWidth*zoom
            val height=width*(bitmap.height.toFloat()/bitmap.width)
            val viewport=minOf(height,550.dp)
            Box(Modifier.fillMaxWidth().height(viewport).clipToBounds().horizontalScroll(horizontal).verticalScroll(vertical)) {
                Box(Modifier.requiredSize(width,height)) {
                    Image(bitmap.asImageBitmap(),"PDF page ${page+1}",Modifier.matchParentSize(),contentScale=ContentScale.FillBounds)
                    Canvas(Modifier.matchParentSize().semantics {contentDescription="Select PDF page area by long-press and drag; exact bounds are available in selection tools"}.pointerInput(page,bitmap) {
                        var origin=Offset.Zero
                        detectDragGesturesAfterLongPress(onDragStart={origin=it}) {event,_->
                            event.consume()
                            fun x(v: Float)=(v/size.width.coerceAtLeast(1)*10000).roundToInt().coerceIn(0,10000)
                            fun y(v: Float)=(v/size.height.coerceAtLeast(1)*10000).roundToInt().coerceIn(0,10000)
                            val left=min(x(origin.x),x(event.position.x)).coerceAtMost(9999);val top=min(y(origin.y),y(event.position.y)).coerceAtMost(9999)
                            currentChange(PdfRegion(left,top,max(x(origin.x),x(event.position.x)).coerceAtLeast(left+1),max(y(origin.y),y(event.position.y)).coerceAtLeast(top+1)))
                        }
                    }) {
                        fun bounds(region: PdfRegion)=Offset(region.left*size.width/10000,region.top*size.height/10000) to Size((region.right-region.left)*size.width/10000,(region.bottom-region.top)*size.height/10000)
                        annotations.forEach {annotation->annotation.region?.let {region->val (offset,extent)=bounds(region);drawRect(annotation.color.paint().copy(alpha=.3f),offset,extent)}}
                        selection?.let {region->val (offset,extent)=bounds(region);drawRect(Color(0xFF1565C0).copy(alpha=.16f),offset,extent);drawRect(Color(0xFF1565C0),offset,extent,style=Stroke(3f))}
                    }
                }
            }
        }
    }
}
