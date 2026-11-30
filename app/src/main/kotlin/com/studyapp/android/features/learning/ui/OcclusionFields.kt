package com.studyapp.android.features.learning.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.studyapp.android.core.ui.*
import com.studyapp.android.features.app.AppViewModel
import com.studyapp.engine.*
import kotlinx.coroutines.CancellationException
import java.math.BigDecimal
import kotlin.math.*

@Composable fun OcclusionFields(plan: ImageOcclusion?, owner: String, vm: AppViewModel, rawBounds:Map<Int,CardRegionBounds> = emptyMap(), updateBounds:((Int,(CardRegionBounds)->CardRegionBounds)->Unit)?=null, discardBounds:((Int)->Unit)?=null, change: (ImageOcclusion) -> Unit) {
    var selected by rememberSaveable(plan?.imageId) { mutableIntStateOf(plan?.regions?.firstOrNull()?.ordinal ?: 1) }
    var imageRevision by rememberSaveable { mutableIntStateOf(0) }
    val currentImage by rememberUpdatedState(plan)
    var adjusting by rememberSaveable { mutableStateOf(false) }
    var loadError by remember(plan?.imageId) { mutableStateOf<String?>(null) }
    val bitmap by produceState<Bitmap?>(null, plan?.imageId, imageRevision) {
        value = null; loadError = null
        plan?.imageId?.let { id -> try { value = vm.diagramBitmap(id) } catch(cancelled: CancellationException) { throw cancelled } catch(error: Exception) { loadError = error.message } }
    }
    Text("Long-press and drag a covered region, or use Adjust region. Add an answer description for each part. One card is created per region; animated images use their first frame.")
    AttachImageButton(listOf(ImageField("diagram", "Diagram")), { uri -> vm.importImage(uri, owner) }, label = "Choose occlusion image") { _, asset, description ->
        val existing=currentImage
        change(existing?.copy(imageId=asset.id,description=description,originalImage=ImageMarkup.append("",asset.id,description,2000)) ?: ImageOcclusion(asset.id, listOf(OcclusionRegion(1, 2500, 2500, 7500, 7500, "")),description=description))
        imageRevision++
    }
    loadError?.let { Text(it, color = MaterialTheme.colorScheme.error); TextButton({imageRevision++}){Text("Retry diagram preview")} }
    if(plan == null) { Text("No diagram selected."); return }
    fun replace(region: OcclusionRegion) { change(plan.copy(regions = plan.regions.map { if(it.ordinal == region.ordinal) region else it })) }
    val active = plan.regions.find { it.ordinal == selected } ?: plan.regions.firstOrNull() ?: return
    val latestPlan by rememberUpdatedState(plan)
    val latestChange by rememberUpdatedState(change)
    bitmap?.let { image ->
        Box(Modifier.heightIn(max = 500.dp).aspectRatio(image.width.toFloat() / image.height)) {
            Image(image.asImageBitmap(), "Original diagram for positioning covered regions", Modifier.matchParentSize(), contentScale = ContentScale.FillBounds)
            Canvas(Modifier.matchParentSize().semantics { contentDescription = "Region ${active.ordinal} image mask; use Adjust region for accessible numeric controls" }.pointerInput(plan.imageId, active.ordinal) {
                var origin = Offset.Zero
                detectDragGesturesAfterLongPress(onDragStart = { origin = it }) { event, _ ->
                    event.consume()
                    fun x(value: Float) = (value / size.width.coerceAtLeast(1) * 10000).roundToInt().coerceIn(0, 10000)
                    fun y(value: Float) = (value / size.height.coerceAtLeast(1) * 10000).roundToInt().coerceIn(0, 10000)
                    val left = min(x(origin.x), x(event.position.x)).coerceAtMost(9999)
                    val top = min(y(origin.y), y(event.position.y)).coerceAtMost(9999)
                    val current = latestPlan
                    latestChange(current.copy(regions = current.regions.map { if(it.ordinal == active.ordinal) it.copy(left = left, top = top, right = max(x(origin.x), x(event.position.x)).coerceAtLeast(left+1), bottom = max(y(origin.y), y(event.position.y)).coerceAtLeast(top+1)) else it }))
                }
            }) {
                val r = active
                drawRect(Color(0xFF263244), Offset(r.left * size.width / 10000, r.top * size.height / 10000), Size((r.right-r.left) * size.width / 10000, (r.bottom-r.top) * size.height / 10000))
            }
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { plan.regions.forEach { region -> FilterChip(region.ordinal == active.ordinal, { selected = region.ordinal }, label = { Text("Region ${region.ordinal}") }) } }
    Text("Region ${active.ordinal}: left ${percent(active.left)}%, top ${percent(active.top)}%, right ${percent(active.right)}%, bottom ${percent(active.bottom)}%")
    OutlinedTextField(active.answer, { replace(active.copy(answer = it)) }, label = { Text("Answer for region ${active.ordinal}") }, minLines = 2, maxLines = 5, modifier = Modifier.fillMaxWidth())
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton({ adjusting = true }) { Text("Adjust region ${active.ordinal}") }
        OutlinedButton({
            val ordinal = (plan.regions.maxOfOrNull { it.ordinal } ?: 0) + 1
            change(plan.copy(regions = plan.regions + OcclusionRegion(ordinal, 2500, 2500, 7500, 7500, ""))); selected = ordinal
        }, enabled = plan.regions.size < 20 && plan.regions.maxOf { it.ordinal } < 1000) { Text("Add covered region") }
        TextButton({ change(plan.copy(regions = plan.regions.filter { it.ordinal != active.ordinal })); selected = plan.regions.first { it.ordinal != active.ordinal }.ordinal }, enabled = plan.regions.size > 1) { Text("Remove region ${active.ordinal}") }
    }
    Text("Saving makes one static covered image per region; the original stays unchanged. ZIP preserves images and native authoring; JSON retains definitions and references only. Anki receives rendered Basic image cards.", style = MaterialTheme.typography.bodySmall)
    if(adjusting) RegionBoundsDialog(active,rawBounds[active.ordinal],if(updateBounds==null)null else {transform->updateBounds(active.ordinal,transform)}, {discardBounds?.invoke(active.ordinal);adjusting=false}) { replace(it); adjusting = false }
}

private fun percent(units: Int) = BigDecimal(units).movePointLeft(2).stripTrailingZeros().toPlainString()
private fun units(text: String): Int? = if(!Regex("[0-9]{1,3}(\\.[0-9]{1,2})?").matches(text)) null else runCatching { text.toBigDecimal().movePointRight(2).intValueExact() }.getOrNull()

@Composable private fun RegionBoundsDialog(region: OcclusionRegion,raw:CardRegionBounds?,editRaw:(((CardRegionBounds)->CardRegionBounds)->Unit)?, dismiss: () -> Unit, save: (OcclusionRegion) -> Unit) {
    var localLeft by rememberSaveable(region.ordinal) { mutableStateOf(percent(region.left)) }
    var localTop by rememberSaveable(region.ordinal) { mutableStateOf(percent(region.top)) }
    var localRight by rememberSaveable(region.ordinal) { mutableStateOf(percent(region.right)) }
    var localBottom by rememberSaveable(region.ordinal) { mutableStateOf(percent(region.bottom)) }
    val left=raw?.left ?: localLeft;val top=raw?.top ?: localTop;val right=raw?.right ?: localRight;val bottom=raw?.bottom ?: localBottom
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(onDismissRequest = dismiss, title = { Text("Adjust region ${region.ordinal}") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Percentages from the top-left of the image, 0–100 with up to two decimal places.")
            OutlinedTextField(left, { value->if(editRaw!=null)editRaw {it.copy(left=value)} else if(value.length<=8)localLeft=value else error="Use at most eight characters per percentage" }, label = { Text("Left percent") })
            OutlinedTextField(top, { value->if(editRaw!=null)editRaw {it.copy(top=value)} else if(value.length<=8)localTop=value else error="Use at most eight characters per percentage" }, label = { Text("Top percent") })
            OutlinedTextField(right, { value->if(editRaw!=null)editRaw {it.copy(right=value)} else if(value.length<=8)localRight=value else error="Use at most eight characters per percentage" }, label = { Text("Right percent") })
            OutlinedTextField(bottom, { value->if(editRaw!=null)editRaw {it.copy(bottom=value)} else if(value.length<=8)localBottom=value else error="Use at most eight characters per percentage" }, label = { Text("Bottom percent") })
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = { TextButton({
        runCatching { region.copy(left = requireNotNull(units(left)) { "Enter valid left percent" }, top = requireNotNull(units(top)) { "Enter valid top percent" }, right = requireNotNull(units(right)) { "Enter valid right percent" }, bottom = requireNotNull(units(bottom)) { "Enter valid bottom percent" }).also { it.validateGeometry() } }
            .onSuccess(save).onFailure { error = it.message }
    }) { Text("Apply region") } }, dismissButton = { TextButton(dismiss) { Text("Cancel") } })
}
