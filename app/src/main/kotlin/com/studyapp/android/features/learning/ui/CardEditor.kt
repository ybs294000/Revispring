package com.studyapp.android.features.learning.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studyapp.android.core.ui.*
import com.studyapp.android.features.app.*
import com.studyapp.engine.*
import kotlinx.serialization.encodeToString

private fun NativeCardMode.label() = when(this) {
    NativeCardMode.BASIC -> "Basic"
    NativeCardMode.REVERSED -> "Forward and reverse"
    NativeCardMode.CLOZE -> "Cloze deletions"
    NativeCardMode.TEMPLATE -> "Custom template"
}

@Composable fun CardEditor(deckId: String, cardId: String, create: Boolean, state: AppState, vm: AppViewModel, back: () -> Unit) {
    val deck = state.library.study.decks.find { it.id == deckId } ?: return
    val original = deck.cards.find { it.id == cardId }
    if(!create && original == null) { EmptyState("Card unavailable", "It may have been deleted."); return }
    val expectedJson = rememberSaveable(deckId, cardId) {
        val group = original?.native?.groupId ?: cardId
        Portability.json.encodeToString(deck.cards.filter { (it.native?.groupId ?: it.id) == group })
    }
    val expected = remember(expectedJson) { Portability.json.decodeFromString<List<Flashcard>>(expectedJson) }
    val initial = rememberSaveable(deckId, cardId) { Portability.json.encodeToString(original?.native ?: NativeCardSource(cardId, NativeCardMode.BASIC, original?.front.orEmpty(), original?.back.orEmpty(), original?.hint.orEmpty(), typed = original?.typed, frontAudio = original?.frontAudio, backAudio = original?.backAudio)) }
    var encoded by rememberSaveable(deckId, cardId) { mutableStateOf(initial) }
    val source = remember(encoded) { Portability.json.decodeFromString<NativeCardSource>(encoded) }
    fun update(next: NativeCardSource) { encoded = Portability.json.encodeToString(next) }
    var typedEnabled by rememberSaveable(deckId, cardId) { mutableStateOf(source.typed != null) }
    var alternatives by rememberSaveable(deckId, cardId) { mutableStateOf(source.typed?.alternatives?.joinToString("\n").orEmpty()) }
    var caseSensitive by rememberSaveable(deckId, cardId) { mutableStateOf(source.typed?.caseSensitive ?: false) }
    fun proposed() = source.copy(typed = if(typedEnabled) TypedRecall(alternatives.lines().map { it.trim() }.filter { it.isNotBlank() }, caseSensitive) else null)
    var modeMenu by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<List<Pair<String,String>>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val busy by vm.busy.collectAsStateWithLifecycle()
    val owner = rememberSaveable(deckId, cardId) { newId() }
    val close = { vm.closeImageDraft(owner, back) }
    val focus = LocalFocusManager.current
    val changed = encoded != initial || typedEnabled != (original?.typed != null) || alternatives != original?.typed?.alternatives?.joinToString("\n").orEmpty() || caseSensitive != (original?.typed?.caseSensitive ?: false)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageTitle(if(create) "New card" else "Edit card")
        Box {
            OutlinedButton({ modeMenu = true }) { Text("Card type: ${source.mode.label()}") }
            DropdownMenu(modeMenu, { modeMenu = false }) { NativeCardMode.entries.forEach { mode ->
                DropdownMenuItem({ Text(mode.label()) }, {
                    modeMenu = false
                    update(source.copy(mode = mode, variant = 1, template = if(mode == NativeCardMode.TEMPLATE) source.template else CardTemplate(), typed = null))
                    if(mode == NativeCardMode.REVERSED) typedEnabled = false
                })
            } }
        }
        if(source.mode == NativeCardMode.CLOZE) Text("Write deletions as {{c1::answer}} or {{c1::answer::hint}}. Repeat an ordinal to hide several parts together; use c2, c3… for separate cards.")
        if(source.mode == NativeCardMode.REVERSED) Text("Saves two cards with separate review schedules. Editing either variant updates the pair.")
        OutlinedTextField(source.front, { update(source.copy(front = it.take(20_000))) }, label = { Text(if(source.mode == NativeCardMode.CLOZE) "Cloze text" else "Front") }, minLines = 3, maxLines = 8, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(source.back, { update(source.copy(back = it.take(40_000))) }, label = { Text(if(source.mode == NativeCardMode.CLOZE) "Extra explanation (optional)" else "Back") }, minLines = 3, maxLines = 8, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(source.hint, { update(source.copy(hint = it.take(10_000))) }, label = { Text("Hint (optional)") }, modifier = Modifier.fillMaxWidth())
        if(source.mode == NativeCardMode.TEMPLATE) {
            Text("Use {{front}}, {{back}} and {{hint}} in Markdown. Fields expand once; scripts and filters are not supported.")
            OutlinedTextField(source.template.front, { update(source.copy(template = source.template.copy(front = it.take(5000)))) }, label = { Text("Front template") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(source.template.back, { update(source.copy(template = source.template.copy(back = it.take(5000)))) }, label = { Text("Back template") }, modifier = Modifier.fillMaxWidth())
        }
        if(source.mode != NativeCardMode.REVERSED) {
            SwitchRow("Typed recall", typedEnabled, "Compare typed text with accepted answers; you still choose your recall rating.") { typedEnabled = it }
            if(typedEnabled) {
                OutlinedTextField(alternatives, { alternatives = it.take(20_000) }, label = { Text("Accepted typed answers (one per line)") }, minLines = 2, maxLines = 6, modifier = Modifier.fillMaxWidth())
                SwitchRow("Case-sensitive typed answers", caseSensitive) { caseSensitive = it }
            }
        }
        Text("Audio excerpts (optional)", style = MaterialTheme.typography.titleMedium)
        Text("Import or record audio in Audio notes first. Excerpts play only when you press Play. Sharing a card bundle includes the entire original recording; playback bounds do not trim or redact the file.")
        key("front-audio") { CardAudioField("Front audio", source.frontAudio, state.library.workspace, deck.subjectId) { update(source.copy(frontAudio = it)) } }
        key("back-audio") { CardAudioField("Back audio", source.backAudio, state.library.workspace, deck.subjectId) { update(source.copy(backAudio = it)) } }
        PreviewContentButton {
            runCatching { NativeCards.generate(proposed()) }.onSuccess { cards ->
                preview = cards.take(5).flatMapIndexed { index, card -> listOf("Card ${index+1} front" to card.front, "Card ${index+1} back" to card.back) } + if(cards.size > 5) listOf("More cards" to "${cards.size} variants will be saved. Preview shows the first five.") else emptyList()
                error = null
            }.onFailure { error = it.message }
        }
        AttachImageButton(listOf(ImageField("front", "Front"), ImageField("back", "Back"), ImageField("hint", "Hint")), { uri -> vm.importImage(uri, owner) }) { field, asset, description ->
            val current = Portability.json.decodeFromString<NativeCardSource>(encoded)
            update(when(field) {
                "front" -> current.copy(front = ImageMarkup.append(current.front, asset.id, description, 20_000))
                "back" -> current.copy(back = ImageMarkup.append(current.back, asset.id, description, 40_000))
                "hint" -> current.copy(hint = ImageMarkup.append(current.hint, asset.id, description, 10_000))
                else -> error("Card field unavailable")
            })
        }
        if(original?.ankiOrigin != null && source.mode != NativeCardMode.BASIC) Text("Converting this imported card creates native authoring metadata. Anki export will use rendered Basic notes; completed reviews remain unchanged.")
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        EditorActions(changed || create, busy, {
            runCatching { proposed().also { NativeCards.generate(it) } }.onSuccess { next ->
                focus.clearFocus()
                if(original?.native == null && next.mode == NativeCardMode.BASIC && !create) {
                    vm.saveCard(deckId, original!!.copy(front = next.front, back = next.back, hint = next.hint, typed = next.typed, frontAudio = next.frontAudio, backAudio = next.backAudio), expected.singleOrNull(), close)
                } else vm.saveCards(deckId, next, expected, close)
            }.onFailure { error = it.message }
        }, close)
    }
    preview?.let { RichPreviewDialog("Card preview", it) { preview = null } }
}
