package com.studyapp.engine

import org.jsoup.Jsoup

data class AnkiRenderedCard(val front: String, val back: String, val notices: List<String>)

/** Anki's declarative template subset. Output must still pass through RichText before display. */
object AnkiTemplates {
    private const val MAX_OUTPUT = 200_000
    private data class Token(val start: Int, val end: Int, val value: String)
    private data class Cloze(val start: Int, val end: Int, val ordinal: Int, val text: String, val hint: String?)
    private val clozeStart = Regex("\\{\\{c([0-9]+)::")
    // At most 16 small source texts; plain child fields never compile or enter a regex cache.
    private val clozeCache = java.util.LinkedHashMap<String,List<Cloze>>(16,.75f,true)


    fun clozeOrdinals(source: String): Set<Int> {
        require(source.length <= MAX_OUTPUT)
        fun collect(value: String, depth: Int): Set<Int> {
            require(depth <= 32) { "Cloze nesting exceeds 32 levels" }
            return clozes(value).flatMap { listOf(it.ordinal) + collect(it.text, depth + 1) }.toSortedSet()
        }
        return collect(source, 0)
    }

    fun render(model: AnkiModel, note: AnkiNote, templateOrdinal: Int, clozeOrdinal: Int? = null, deck: String = ""): AnkiRenderedCard {
        model.validate(); note.validate()
        require(note.modelId == model.id && note.fields.size == model.fields.size) { "Anki note fields do not match model" }
        require(templateOrdinal in model.templates.indices && (clozeOrdinal == null || clozeOrdinal in 1..1000))
        require(!model.cloze || clozeOrdinal != null) { "Cloze card requires an ordinal" }
        val template = model.templates[templateOrdinal]
        val fields = model.fields.zip(note.fields).toMap() + mapOf(
            "Tags" to note.tags.joinToString(" "), "Type" to model.name, "Deck" to deck,
            "Subdeck" to deck.substringAfterLast("::"), "Card" to template.name,
        )
        val notices = linkedSetOf<String>()
        if (model.css.isNotBlank()) notices += "Custom Anki styling is retained for export; Revispring uses its accessible theme."
        fun expand(source: String, answer: Boolean, front: String = "", depth: Int = 0): String {
            require(depth <= 32) { "Template nesting exceeds 32 levels" }
            val out = StringBuilder()
            var pos = 0
            while (pos < source.length) {
                val token = token(source, pos)
                if (token == null) { out.append(source, pos, source.length); break }
                out.append(source, pos, token.start)
                val key = token.value
                if (key.startsWith('#') || key.startsWith('^')) {
                    val name = key.drop(1)
                    var scan = token.end
                    var nesting = 1
                    var close: Token? = null
                    while (scan < source.length) {
                        val next = token(source, scan) ?: break
                        if (next.value == "#$name" || next.value == "^$name") nesting++
                        if (next.value == "/$name" && --nesting == 0) { close = next; break }
                        scan = next.end
                    }
                    require(close != null) { "Unclosed Anki conditional: $name" }
                    val value = fields[name]
                    if (value == null) notices += "Unknown template field: $name"
                    val present = value?.isNotBlank() == true
                    if (present != key.startsWith('^')) out.append(expand(source.substring(token.end, close.start), answer, front, depth + 1))
                    pos = close.end
                } else {
                    require(!key.startsWith('/')) { "Unexpected Anki conditional closing tag" }
                    val parts = key.split(':')
                    val name = parts.last()
                    var value = if (name == "FrontSide") front else fields[name]
                    if (value == null) { notices += "Unknown template field: $name"; value = "" }
                    parts.dropLast(1).asReversed().forEach { filter ->
                        value = when (filter) {
                            "text" -> Jsoup.parseBodyFragment(value!!).text()
                            "cloze" -> renderCloze(value!!, clozeOrdinal ?: 1, answer, 0)
                            "type" -> { notices += "Typed-answer templates use self-rated recall; automatic text matching is unavailable."; if (answer) value else "[Type or recall your answer]" }
                            "hint" -> { notices += "Anki hint field is shown as labelled content."; "<details><summary>${escape(name)}</summary>$value</details>" }
                            else -> { notices += "Unsupported Anki filter: $filter (field shown without this filter)"; value }
                        }
                    }
                    out.append(value)
                    pos = token.end
                }
                require(out.length <= MAX_OUTPUT) { "Rendered Anki card exceeds 200,000 characters" }
            }
            require(out.length <= MAX_OUTPUT) { "Rendered Anki card exceeds 200,000 characters" }
            return out.toString()
        }
        val front = expand(template.front, false)
        val back = expand(template.back, true, front)
        if (Regex("<(script|iframe|object|embed)\\b", RegexOption.IGNORE_CASE).containsMatchIn(front + back)) notices += "Active Anki template content is disabled for safety."
        return AnkiRenderedCard(front, back, notices.toList())
    }

    private fun token(source: String, from: Int): Token? {
        val start = source.indexOf("{{", from)
        if (start < 0) return null
        val end = source.indexOf("}}", start + 2)
        require(end >= 0) { "Unclosed Anki template field" }
        return Token(start, end + 2, source.substring(start + 2, end).trim())
    }

    /** Native authoring uses the same bounded, balanced parser as imported cloze cards. */
    fun nativeCloze(source: String, ordinal: Int, answer: Boolean): String {
        require(source.length <= 20_000 && ordinal in clozeOrdinals(source)) { "Choose an existing cloze ordinal" }
        return renderCloze(source, ordinal, answer, 0)
    }

    private fun renderCloze(source: String, ordinal: Int, answer: Boolean, depth: Int): String {
        require(depth <= 32) { "Cloze nesting exceeds 32 levels" }
        val out = StringBuilder()
        var pos = 0
        clozes(source).forEach { c ->
            out.append(source, pos, c.start)
            if (c.ordinal == ordinal && !answer) out.append("<span class=\"cloze\">[${escape(c.hint ?: "…")}]</span>")
            else {
                val text = renderCloze(c.text, ordinal, answer, depth + 1)
                if (c.ordinal == ordinal) out.append("<span class=\"cloze\">$text</span>") else out.append(text)
            }
            pos = c.end
        }
        return out.append(source, pos, source.length).toString()
    }

    /** Parse balanced braces so nested deletions and TeX braces remain intact. */
    private fun clozes(source: String): List<Cloze> {
        if(!source.contains("{{c"))return emptyList()
        if(source.length<=20000)synchronized(clozeCache){clozeCache[source]?.let {return it}}
        val parsed=parseClozes(source)
        if(source.length<=20000)synchronized(clozeCache){
            clozeCache[source]=parsed
            if(clozeCache.size>16)clozeCache.remove(clozeCache.entries.first().key)
        }
        return parsed
    }
    private fun parseClozes(source: String): List<Cloze> {
        val result = mutableListOf<Cloze>()
        var from = 0
        while (from < source.length) {
            val match = clozeStart.find(source, from) ?: break
            val ordinal = match.groupValues[1].toIntOrNull() ?: throw IllegalArgumentException("Invalid cloze ordinal")
            require(ordinal in 1..1000) { "Cloze ordinal must be between 1 and 1000" }
            val contentStart = match.range.last + 1
            var pos = contentStart
            var braces = 0
            var hintAt = -1
            var end = -1
            while (pos < source.length) {
                if (source.startsWith("}}", pos) && braces == 0) { end = pos; break }
                if (source[pos] == '{') braces++
                else if (source[pos] == '}' && braces > 0) braces--
                else if (braces == 0 && hintAt < 0 && source.startsWith("::", pos)) { hintAt = pos; pos++ }
                require(braces <= 128) { "Cloze brace nesting is too deep" }
                pos++
            }
            require(end >= 0) { "Unclosed Anki cloze deletion" }
            result += Cloze(match.range.first, end + 2, ordinal, source.substring(contentStart, if (hintAt < 0) end else hintAt), if (hintAt < 0) null else source.substring(hintAt + 2, end))
            from = end + 2
        }
        return result
    }

    private fun escape(value: String) = org.jsoup.nodes.Entities.escape(value)
}
