package com.studyapp.android.core.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.studyapp.engine.*
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DateFormat
import java.util.Date

fun points(value: Long): String = BigDecimal.valueOf(value, 3).stripTrailingZeros().toPlainString()
fun parsePoints(value: String): Long = value.toBigDecimal().setScale(3, RoundingMode.UNNECESSARY).movePointRight(3).longValueExact()
fun date(value: Long): String = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(value))
fun seconds(value: Long): String { val s = (value.coerceAtLeast(0) + 999) / 1000; return "%d:%02d".format(s / 60, s % 60) }

@Composable fun PageTitle(title: String, subtitle: String? = null) {
    Text(title, style = MaterialTheme.typography.headlineMedium)
    if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
@Composable fun EmptyState(title: String, body: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (action != null) Button(onClick = onAction) { Text(action) }
    }
}
@Composable fun SwitchRow(title: String, checked: Boolean, detail: String? = null, onChecked: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.bodyLarge); if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Switch(checked = checked, onCheckedChange = onChecked, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).semantics { contentDescription = title })
    }
}
@Composable fun NameDialog(title: String, initial: String = "", onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var value by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = {
        BoundedTextField(value, { value = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth(),maxCharacters=300)
    }, confirmButton = { TextButton(enabled = value.isNotBlank(), onClick = { onSave(value.trim()); onDismiss() }) { Text("Save") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}
@Composable fun ConfirmDialog(title: String, message: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = { Text(message) },
        confirmButton = { TextButton(onClick = { onConfirm(); onDismiss() }) { Text("Confirm") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}
@Composable fun NumberField(label: String, value: String, onValue: (String) -> Unit, modifier: Modifier = Modifier,maxCharacters:Int=128) {
    BoundedTextField(value, onValue,maxCharacters=maxCharacters, label = { Text(label) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = if (label.startsWith("Wrong")) KeyboardType.Text else KeyboardType.Decimal), modifier = modifier.fillMaxWidth())
}
@Composable fun ConfigEditor(initial: QuizConfig, title: String = "Quiz configuration", onDismiss: () -> Unit, onSave: (QuizConfig) -> Unit) {
    var correct by rememberSaveable { mutableStateOf(points(initial.marking.correct)) }
    var wrong by rememberSaveable { mutableStateOf(points(initial.marking.wrong)) }
    var hint by rememberSaveable { mutableStateOf(points(initial.marking.hintPenalty)) }
    var total by rememberSaveable { mutableStateOf(initial.totalSeconds.toString()) }
    var perQuestion by rememberSaveable { mutableStateOf(initial.questionSeconds.toString()) }
    var pass by rememberSaveable { mutableStateOf(initial.passPercent.toString()) }
    var config by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField("Correct answer points", correct, { correct = it })
            NumberField("Wrong answer points (0 or negative)", wrong, { wrong = it })
            NumberField("Hint penalty", hint, { hint = it })
            NumberField("Exam timer seconds (0 = off)", total, { total = it })
            NumberField("Question timer seconds (0 = off)", perQuestion, { perQuestion = it })
            NumberField("Passing percentage", pass, { pass = it })
            SwitchRow("Partial credit", config.partialCredit, "Partial credit for multiple-choice, blanks, matching and ordering. Incorrect multiple-choice selections reduce credit.") { config = config.copy(partialCredit = it) }
            SwitchRow("Allow negative final score", config.allowNegativeTotal) { config = config.copy(allowNegativeTotal = it) }
            SwitchRow("Allow hints", config.hints) { config = config.copy(hints = it) }
            SwitchRow("Shuffle questions", config.shuffleQuestions) { config = config.copy(shuffleQuestions = it) }
            SwitchRow("Shuffle answer options", config.shuffleOptions) { config = config.copy(shuffleOptions = it) }
            SwitchRow("Immediate feedback", config.immediateFeedback, "Check locks an answer; otherwise review follows submission.") { config = config.copy(immediateFeedback = it) }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = { TextButton(onClick = {
        runCatching {
            config.copy(marking = Marking(parsePoints(correct), parsePoints(wrong), parsePoints(hint)), totalSeconds = total.toInt(), questionSeconds = perQuestion.toInt(), passPercent = pass.toInt()).also { it.validate() }
        }.onSuccess { onSave(it); onDismiss() }.onFailure { error = it.message ?: "Check numeric values (up to three decimals)." }
    }) { Text("Save") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}


@Composable fun MarkingEditor(initial: Marking, onDismiss: () -> Unit, onSave: (Marking) -> Unit) {
    var correct by rememberSaveable { mutableStateOf(points(initial.correct)) }
    var wrong by rememberSaveable { mutableStateOf(points(initial.wrong)) }
    var hint by rememberSaveable { mutableStateOf(points(initial.hintPenalty)) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Question marking") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField("Correct answer points", correct, { correct = it })
            NumberField("Wrong answer points (0 or negative)", wrong, { wrong = it })
            NumberField("Hint penalty", hint, { hint = it })
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = { TextButton({
        runCatching { Marking(parsePoints(correct), parsePoints(wrong), parsePoints(hint)).also { it.validate() } }
            .onSuccess { onSave(it); onDismiss() }.onFailure { error = it.message ?: "Check the marking values." }
    }) { Text("Save") } }, dismissButton = { TextButton(onDismiss) { Text("Cancel") } })
}
