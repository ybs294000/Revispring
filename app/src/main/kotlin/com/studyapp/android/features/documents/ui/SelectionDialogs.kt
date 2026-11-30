package com.studyapp.android.features.documents.ui

import com.studyapp.android.core.ui.BoundedTextField
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.studyapp.engine.PdfRegion
import java.math.BigDecimal

@Composable internal fun PageDialog(current: Int,pages: Int,dismiss: ()->Unit,save: (Int)->Unit) {
    var value by rememberSaveable {mutableStateOf((current+1).toString())}
    AlertDialog(onDismissRequest=dismiss,title={Text("Go to PDF page")},text={BoundedTextField(value,{value=it},label={Text("Page number (1–$pages)")},maxCharacters=5)},confirmButton={TextButton({value.toIntOrNull()?.let {save(it-1)}},enabled=value.toIntOrNull()?.let {it in 1..pages}==true){Text("Go to page")}},dismissButton={TextButton(dismiss){Text("Cancel")}})
}
private fun percent(units: Int)=BigDecimal(units).movePointLeft(2).stripTrailingZeros().toPlainString()
private fun units(text: String): Int?=if(!Regex("[0-9]{1,3}(\\.[0-9]{1,2})?").matches(text))null else runCatching {text.toBigDecimal().movePointRight(2).intValueExact()}.getOrNull()
@Composable internal fun SelectionDialog(region: PdfRegion,dismiss: ()->Unit,save: (PdfRegion)->Unit) {
    var left by rememberSaveable {mutableStateOf(percent(region.left))};var top by rememberSaveable {mutableStateOf(percent(region.top))}
    var right by rememberSaveable {mutableStateOf(percent(region.right))};var bottom by rememberSaveable {mutableStateOf(percent(region.bottom))}
    var error by remember {mutableStateOf<String?>(null)}
    AlertDialog(onDismissRequest=dismiss,title={Text("PDF selection bounds")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text("Percentages from the top-left of the page, 0–100 with at most two decimal places.")
        BoundedTextField(left,{left=it},label={Text("Selection left percent")},maxCharacters=8)
        BoundedTextField(top,{top=it},label={Text("Selection top percent")},maxCharacters=8)
        BoundedTextField(right,{right=it},label={Text("Selection right percent")},maxCharacters=8)
        BoundedTextField(bottom,{bottom=it},label={Text("Selection bottom percent")},maxCharacters=8)
        error?.let {Text(it,color=MaterialTheme.colorScheme.error)}
    }},confirmButton={TextButton({runCatching {PdfRegion(requireNotNull(units(left)){"Enter valid left percent"},requireNotNull(units(top)){"Enter valid top percent"},requireNotNull(units(right)){"Enter valid right percent"},requireNotNull(units(bottom)){"Enter valid bottom percent"}).also {it.validate()}}.onSuccess(save).onFailure {error=it.message}}){Text("Apply selection")}},dismissButton={TextButton(dismiss){Text("Cancel")}})
}
