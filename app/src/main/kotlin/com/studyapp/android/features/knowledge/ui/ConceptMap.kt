package com.studyapp.android.features.knowledge.ui

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.studyapp.engine.*
import kotlin.math.*

/** Optional bounded view; the normal connected-item list remains the accessible equivalent. */
@Composable internal fun ConceptMap(graph:ContentGraph,open:(ContentRef)->Unit) {
    if(graph.nodes.isEmpty())return
    if(LocalDensity.current.fontScale>=1.5f){Text("Connected items are listed below at this text size.");return}
    val colors=MaterialTheme.colorScheme;val density=LocalDensity.current
    val currentOpen by rememberUpdatedState(open)
    fun positions(width:Float,height:Float):List<Offset> {
        val center=Offset(width/2,height/2);val radius=(min(width,height)/2-44*density.density).coerceAtLeast(0f)
        return graph.nodes.mapIndexed {i,_->if(i==0)center else {val angle=2*PI*(i-1)/max(1,graph.nodes.size-1)-PI/2;center+Offset(cos(angle).toFloat()*radius,sin(angle).toFloat()*radius)}}
    }
    Column(verticalArrangement=Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.fillMaxWidth().height(360.dp).semantics {contentDescription="Concept map. All connected items have labelled controls below."}.pointerInput(graph){detectTapGestures {point->val points=positions(size.width.toFloat(),size.height.toFloat());val hit=points.indices.minByOrNull {(point-points[it]).getDistanceSquared()};if(hit!=null && (point-points[hit]).getDistance()<=32*density.density)currentOpen(graph.nodes[hit].ref)}}) {
            val points=positions(size.width,size.height);val lookup=graph.nodes.mapIndexed {i,e->e.ref to i}.toMap()
            graph.edges.forEach {edge->val a=lookup[edge.from];val b=lookup[edge.to];if(a!=null && b!=null)drawLine(colors.outlineVariant,points[a],points[b],2*density.density)}
            points.forEachIndexed {i,point->drawCircle(if(i==0)colors.primaryContainer else colors.secondaryContainer,24*density.density,point)}
            drawIntoCanvas {canvas->val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply {color=colors.onSurface.toArgb();textSize=11*density.density*density.fontScale;textAlign=Paint.Align.CENTER}
                points.forEachIndexed {i,point->val title=graph.nodes[i].title;canvas.nativeCanvas.drawText(if(title.length>15)title.take(14)+"…" else title,point.x,point.y+39*density.density,paint)}
            }
        }
        Text("${graph.nodes.size} items shown"+(if(graph.omitted>0)" · ${graph.omitted} other connections in the list/search" else ""),style=MaterialTheme.typography.bodySmall)
    }
}
