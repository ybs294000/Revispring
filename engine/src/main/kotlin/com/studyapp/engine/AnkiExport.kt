package com.studyapp.engine

import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import org.jsoup.Jsoup
import org.jsoup.nodes.TextNode

data class AnkiExportCard(val id: Long, val noteId: Long, val deckId: Long, val ordinal: Int, val type: Int, val queue: Int, val due: Long, val interval: Int, val factor: Int, val repetitions: Int, val lapses: Int)
data class AnkiExportNote(val id: Long, val guid: String, val modelId: Long, val fields: List<String>, val tags: List<String>)
data class AnkiExportModel(val id: Long, val model: AnkiModel)
data class AnkiExportPlan(val createdSeconds: Long, val modifiedMillis: Long, val models: List<AnkiExportModel>, val notes: List<AnkiExportNote>, val cards: List<AnkiExportCard>, val decks: Map<Long, String>, val media: Map<String, MediaAsset>, val warnings: List<String>)

/** Pure export mapping. Native adapters only write the validated SQLite/ZIP transport. */
object AnkiExport {
    fun sortField(html: String): String = Jsoup.parseBodyFragment(html).text()
    private fun hash(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
    fun plan(pack: StudyPack, deckIds: Set<String>, assets: Map<String, MediaAsset>, includeProgress: Boolean, now: Long, zone: ZoneId = ZoneId.systemDefault(), checkActive: () -> Unit = {}): AnkiExportPlan {
        require(validTime(now) && deckIds.isNotEmpty())
        val selected = pack.decks.filter { it.id in deckIds }
        require(selected.size == deckIds.size && selected.any { it.cards.isNotEmpty() }) { "Select existing nonempty flashcard decks" }
        val warnings = linkedSetOf<String>()
        val refs=selected.flatMap {d->listOfNotNull(ContentRef(ContentKind.SUBJECT,d.subjectId),d.chapterId?.let {ContentRef(ContentKind.UNIT,it)},ContentRef(ContentKind.DECK,d.id))+d.cards.map {ContentRef(ContentKind.CARD,it.id)}}.toSet()
        warnings+=KnowledgeTransfer.warnings(pack,refs,cardTagsIncluded=true)
        if(pack.decks.filter { it.id in deckIds }.any { d -> d.cards.any { it.native != null || it.typed != null } }) warnings += "Native cloze, reversed, templated and image-occlusion variants export as rendered Basic notes. Typed-recall guidance and native authoring metadata remain in StudyApp JSON/ZIP/CSV v2 backups, not Anki."

        if(selected.any { d -> d.cards.any { it.frontAudio != null || it.backAudio != null } }) warnings += "Audio-card excerpts are not included in Anki export. Use a StudyApp ZIP bundle to preserve playable originals and excerpt bounds."
        val media = linkedMapOf<String, MediaAsset>()
        val ids = mutableMapOf<String, Long>()
        val used = mutableSetOf<Long>(1)
        // Anki uses numeric IDs as timestamps. Keep deterministic generated IDs within real dates.
        fun identifier(key: String): Long = ids.getOrPut(key) {
            var id = 1_577_836_800_000L + (hash(key).take(12).toLong(16) % 315_576_000_000L)
            while (!used.add(id)) id++
            id
        }
        fun html(source: String): String {
            val rendered = RichText.render(source)
            warnings += rendered.notices
            val doc = Jsoup.parseBodyFragment(rendered.html); doc.outputSettings().prettyPrint(false)
            doc.select(".math-source").forEach { node ->
                val tex = node.attr("data-tex")
                node.replaceWith(TextNode(if (node.attr("data-display") == "true") "\\[$tex\\]" else "\\($tex\\)"))
            }
            doc.select("img").forEach { img ->
                val id = img.attr("data-media-id")
                val asset = requireNotNull(assets[id]) { "An image required for Anki export is unavailable" }; asset.validate()
                val extension = when (asset.mimeType) { "image/png" -> "png"; "image/jpeg" -> "jpg"; "image/gif" -> "gif"; "image/webp" -> "webp"; "image/svg+xml" -> "svg"; else -> error("Unsupported Anki image") }
                val filename = "revispring-$id.$extension"
                media[filename] = asset
                img.attr("src", filename).removeAttr("data-media-id")
            }
            doc.select("a").forEach { it.unwrap() }
            return doc.body().html()
        }
        fun originalHtml(source: String, archive: AnkiArchive): String {
            val mapping = archive.mediaNames.mapNotNull { (name, id) -> assets[id]?.let { name to it } }.toMap()
            val result = AnkiHtml.convert(source, mapping); warnings += result.warnings
            val doc = Jsoup.parseBodyFragment(html(result.source)); doc.outputSettings().prettyPrint(false)
            val children = doc.body().children()
            // CommonMark adds a newline after a raw HTML block. Return the generated
            // wrapper's contents, preserving original whitespace inside it exactly.
            return if (children.size == 1 && children[0].tagName() == "div") children[0].html() else doc.body().html()
        }
        fun safeCss(css: String): String {
            if (css.contains(Regex("[<\\\\@]|url\\s*\\(|expression\\s*\\(|image-set\\s*\\(|https?:|data:", RegexOption.IGNORE_CASE))) {
                warnings += "Unsafe or externally loaded template styles were replaced with a simple offline style."
                return ".card {font-family: sans-serif; font-size: 20px;}"
            }
            return css
        }
        val basic = AnkiModel("revispring-basic", "Revispring Basic", fields = listOf("Front", "Back"), templates = listOf(AnkiTemplate("Card", "{{Front}}", "{{FrontSide}}<hr id=answer>{{Back}}")), css = ".card {font-family: sans-serif; font-size: 20px;}")
        val models = linkedMapOf<String, AnkiExportModel>()
        fun model(key: String, value: AnkiModel): Long = models.getOrPut(key) {
            val clean = value.copy(templates = value.templates.map { template ->
                // Template expressions are text; sanitization disables executable markup.
                val blank = AnkiArchive("export", "export", "0".repeat(64), 0, emptyList(), emptyList(), emptyMap(), emptyMap())
                template.copy(front = originalHtml(template.front, blank), back = originalHtml(template.back, blank))
            }, css = safeCss(value.css))
            AnkiExportModel(identifier("model:$key"), clean)
        }.id
        val decks = linkedMapOf(1L to "Default")
        val notes = linkedMapOf<String, AnkiExportNote>()
        val cards = mutableListOf<AnkiExportCard>()
        val guids = mutableMapOf<String, String>()
        val originalTags=CardTags.index(pack);val tagOverrides=pack.workspace.knowledge.tags.associate {it.ref to it.tags}
        val states = pack.learningStates.associateBy { it.itemId }
        val recallPolicies = pack.recallPolicies.associateBy { it.scope }
        val archives = pack.ankiArchives.associateBy { it.id }
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        selected.sortedBy { it.id }.forEach { deck ->
            deck.validate(); checkActive()
            val archive = archives[deck.ankiArchiveId]
            deck.cards.forEach { card ->
                checkActive()
                val origin = card.ankiOrigin
                val raw = archive?.cards?.get(card.id)
                val original = if (origin != null && raw != null && origin.frontHash == hash(card.front) && origin.backHash == hash(card.back)) archive.notes.find { it.id == origin.noteId } else null
                val sourceModel = original?.let { note -> archive!!.models.find { it.id == note.modelId } }
                val preserve = original != null && sourceModel != null
                if (preserve) warnings += "Unchanged imported notes include all original fields, including fields not displayed on selected cards."
                val tagRef=ContentRef(ContentKind.CARD,card.id)
                val directTags=tagOverrides[tagRef] ?: if(preserve) original.tags else originalTags[tagRef].orEmpty()
                require(directTags.none {t->t.any {it.isWhitespace() || it.code<32}}){"Anki tags cannot contain whitespace or control characters. Rename the card tags, or use JSON/ZIP to preserve them."}
                val noteKey = if (preserve) "${archive!!.id}:${original.id}:${hash(directTags.joinToString("\u0000"))}" else "native:${card.id}"
                val mid = if (preserve) model("${archive!!.id}:${sourceModel.id}", sourceModel) else model("basic", basic)
                val note = notes.getOrPut(noteKey) {
                    val preferredGuid = if (preserve) original.guid else "rv-" + hash(card.id).take(24)
                    val owner = guids.putIfAbsent(preferredGuid, noteKey)
                    val guid = if (owner == null || owner == noteKey) preferredGuid else {
                        warnings += "Independent copies sharing an Anki GUID were exported with distinct identities."
                        "rv-" + hash(noteKey).take(24)
                    }
                    AnkiExportNote(identifier("note:$noteKey"), guid, mid,
                        if (preserve) original.fields.map { originalHtml(it, archive!!) } else listOf(html(card.front), html(card.back)),
                        directTags)
                }
                if (!preserve && origin != null) warnings += "Edited imported cards were exported as Basic notes; the original imported note was not overwritten."
                val path = if (preserve) archive!!.decks.getValue(raw!!.deckId) else {
                    val subject = pack.subjects.find { it.id == deck.subjectId }?.name ?: "Revispring"
                    val unit = pack.chapters.find { it.id == deck.chapterId }?.name
                    listOfNotNull(subject, unit, deck.title).joinToString("::")
                }
                require(path.isNotBlank() && path.length <= 1000)
                val parts = path.split("::")
                parts.indices.forEach { end -> val parent = parts.take(end + 1).joinToString("::"); decks[identifier("deck:$parent")] = parent }
                val target = RecallTarget(card.id, "FLASHCARD", deck.subjectId, deck.chapterId, deck.id, RecallScopeKind.DECK, RecallScopeKind.CARD, pack.subjects.find { it.id == deck.subjectId }?.archived == true)
                val policy = RecallPolicies.resolve(target, recallPolicies, Preferences())
                if (includeProgress && policy.recurrence.mode != RecallMode.ADAPTIVE) warnings += "Fixed/weekday recurrence remains native; Anki receives common adaptive review state only."
                val suspended = includeProgress && !policy.included
                val state = states[card.id].takeIf { includeProgress }
                val reviewed = state?.lastReviewedAt != null
                val due = if (reviewed) ChronoUnit.DAYS.between(today, Instant.ofEpochMilli(state.dueAt).atZone(zone).toLocalDate()).coerceAtLeast(0) else cards.size + 1L
                cards += AnkiExportCard(identifier("card:${card.id}"), note.id, identifier("deck:$path"), if (preserve) raw!!.ordinal else 0,
                    if (reviewed) 2 else 0, if (suspended) -1 else if (reviewed) 2 else 0, due,
                    if (reviewed) state.intervalDays.coerceAtLeast(1) else 0, if (reviewed) state.easePermille else 0,
                    if (reviewed) state.repetitions else 0, if (reviewed) state.lapses else 0)
            }
        }
        require(notes.size <= 50_000 && cards.size <= 100_000 && models.size <= 1000) { "Anki export exceeds the collection limit" }
        require(notes.values.sumOf { n -> n.fields.sumOf { it.length.toLong() } } <= 32 * 1024 * 1024L) { "Anki export text exceeds 32 MiB" }
        require(notes.values.all { n -> n.fields.all { '\u001f' !in it && '\u0000' !in it } }) { "Anki fields cannot contain NUL or the reserved field separator" }
        require(cards.map { it.noteId to it.ordinal }.distinct().size == cards.size) { "Duplicate Anki note/template cards; export the copies separately" }
        if (includeProgress) warnings += "Native progress is mapped to common Anki review fields. FSRS parameters and review logs are not exported."
        return AnkiExportPlan(today.atStartOfDay(zone).toEpochSecond(), now, models.values.toList(), notes.values.toList(), cards, decks, media, warnings.toList())
    }
}
