package com.studyapp.engine

import java.net.URLDecoder
import java.security.MessageDigest
import java.util.Locale
import java.text.Normalizer
import org.commonmark.node.*
import org.commonmark.parser.IncludeSourceSpans
import org.commonmark.parser.Parser

data class ImportLocation(val sourcePath: String, val itemId: String, val unitName: String?)
typealias MarkdownLocation = ImportLocation
data class MarkdownImportPlan(val pack: StudyPack, val media: List<MediaAsset>, val locations: List<MarkdownLocation>, val warnings: List<String>)

/** Converts exported Markdown into editable local notes. Every lookup uses supplied archive
 * keys; relative links never become filesystem reads. IDs remain stable for a subject/path.
 */
object MarkdownImport {
    private val parser = Parser.builder().includeSourceSpans(IncludeSourceSpans.BLOCKS_AND_INLINES).build()
    private data class Edit(val start: Int, val end: Int, val value: String)
    fun plan(
        subject: Subject, markdown: Map<String, String>, images: Map<String, MediaAsset>,
        existingUnits: List<Chapter> = emptyList(), selectedUnit: String? = null, checkActive: () -> Unit = {},
    ): MarkdownImportPlan {
        require(markdown.isNotEmpty() && markdown.size <= 5000) { "Choose a bundle with 1–5000 Markdown notes" }
        require(markdown.values.all { it.length <= 80_000 }) { "A note exceeds 80,000 characters" }
        require(markdown.values.sumOf { it.length.toLong() } <= Portability.MAX_BYTES) { "Markdown bundle text is too large" }
        require(selectedUnit == null || existingUnits.any { it.id == selectedUnit && it.subjectId == subject.id }) { "Selected unit is unavailable" }
        images.values.forEach { it.validate() }
        val warnings = linkedSetOf<String>()
        fun warn(path: String, text: String) { require(warnings.size < 5000) { "Too many import warnings; split this bundle" }; warnings += "$path: $text" }
        val ids = markdown.keys.associateWith { stableId("md", subject.id, it) }
        val allPaths = markdown.keys + images.keys
        require(markdown.keys.intersect(images.keys).isEmpty() && allPaths.all { path ->
            path.length in 1..1024 && path.none { it.code < 32 || it == '\\' || it == ':' } && path.split('/').all { it.isNotEmpty() && it != "." && it != ".." }
        }) { "Invalid Markdown bundle paths" }
        val top = markdown.keys.map { it.substringBefore('/', "") }.distinct().singleOrNull()?.takeIf { it.isNotEmpty() }
        fun folded(value: String) = Normalizer.normalize(value, Normalizer.Form.NFC).lowercase(Locale.ROOT)
        val byPath = allPaths.associateBy(::folded)
        require(byPath.size == allPaths.size) { "Ambiguous Markdown bundle paths" }
        val byName = allPaths.groupBy { folded(it.substringAfterLast('/')) }
        fun resolve(raw: String, from: String, wiki: Boolean): String? {
            val target = try { URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8") } catch (_: IllegalArgumentException) { return null }
            if (target.contains('\\') || Regex("^[A-Za-z][A-Za-z0-9+.-]*:").containsMatchIn(target)) return null
            fun normalized(path: String): String? {
                val pieces = mutableListOf<String>()
                path.split('/').forEach { piece -> when (piece) { "", "." -> Unit; ".." -> if (pieces.isEmpty()) return null else pieces.removeAt(pieces.lastIndex); else -> pieces += piece } }
                return pieces.joinToString("/")
            }
            val parent = from.substringBeforeLast('/', "")
            val candidates = buildList {
                if (!target.startsWith('/')) normalized("$parent/$target")?.let(::add)
                normalized(target)?.let(::add)
                if (top != null) normalized("$top/$target")?.let(::add)
            }.distinct()
            fun existing(path: String): String? = byPath[folded(path)] ?: if (wiki) {
                (byPath[folded("$path.md")] ?: byPath[folded("$path.markdown")])?.takeIf { it in markdown }
            } else null
            candidates.forEach { existing(it)?.let { found -> return found } }
            if (wiki) {
                val base = folded(target.substringAfterLast('/'))
                val exact = byName[base].orEmpty()
                val matches = (if (exact.isNotEmpty()) exact else byName["$base.md"].orEmpty() + byName["$base.markdown"].orEmpty()).distinct()
                if (matches.size == 1) return matches.single()
                if (matches.size > 1) warn(from, "Ambiguous link: $raw")
            }
            return null
        }
        val usedMedia = linkedSetOf<String>()
        val units = linkedMapOf<String, Chapter>()
        val locations = mutableListOf<MarkdownLocation>()
        fun plain(node: Node): String = buildString {
            fun appendNode(n: Node) {
                when (n) { is Text -> append(n.literal); is Code -> append(n.literal); is SoftLineBreak, is HardLineBreak -> append(' ') }
                var child = n.firstChild
                while (child != null) { appendNode(child); child = child.next }
            }
            appendNode(node)
        }
        fun label(text: String): String = text.replace("\\", "\\\\").replace("[", "\\[").replace("]", "\\]").replace('\n', ' ')
        fun range(node: Node): IntRange? {
            val spans = node.sourceSpans
            if (spans.isEmpty()) return null
            return spans.first().inputIndex until spans.last().let { it.inputIndex + it.length }
        }
        fun rewrite(source: String, edits: List<Edit>): String {
            require(edits.size <= 5000) { "A note contains too many links" }
            var end = source.length
            val reversed = edits.sortedByDescending { it.start }
            val parts = mutableListOf<String>()
            reversed.forEach { edit ->
                require(edit.start >= 0 && edit.end <= end && edit.start <= edit.end) { "Overlapping Markdown links" }
                parts += source.substring(edit.end, end); parts += edit.value; end = edit.start
            }
            parts += source.substring(0, end)
            return parts.asReversed().joinToString("")
        }
        val notes = markdown.toSortedMap().map { (path, original) ->
            checkActive()
            val source = original.removePrefix("\uFEFF")
            val excluded = mutableListOf<IntRange>()
            parser.parse(source).accept(object : AbstractVisitor() {
                override fun visit(n: FencedCodeBlock) { range(n)?.let(excluded::add) }
                override fun visit(n: IndentedCodeBlock) { range(n)?.let(excluded::add) }
                override fun visit(n: Code) { range(n)?.let(excluded::add) }
                override fun visit(n: HtmlInline) { range(n)?.let(excluded::add) }
                override fun visit(n: HtmlBlock) { range(n)?.let(excluded::add) }
            })
            excluded += MathText.ranges(source).map { it.start until it.end }
            val wikiEdits = mutableListOf<Edit>()
            Regex("(!?)\\[\\[([^]\\r\\n]{1,1024})]]").findAll(source).forEach { match ->
                checkActive()
                val at = match.range.first
                var slashes = 0; var preceding = at - 1
                while (preceding >= 0 && source[preceding--] == '\\') slashes++
                if (slashes % 2 == 1 || excluded.any { at in it }) return@forEach
                val embedded = match.groupValues[1] == "!"
                val payload = match.groupValues[2]
                val targetWithHeading = payload.substringBefore('|')
                val target = targetWithHeading.substringBefore('#')
                val alias = payload.substringAfter('|', target.substringAfterLast('/'))
                val resolved = resolve(target, path, true)
                val asset = images[resolved]
                val replacement = when {
                    embedded && asset != null -> {
                        usedMedia += asset.id
                        if (alias.matches(Regex("[0-9]+(x[0-9]+)?"))) warn(path, "Image size hint uses responsive sizing")
                        "![${label(if (alias.matches(Regex("[0-9]+(x[0-9]+)?"))) asset.name else alias)}](media:${asset.id})"
                    }
                    resolved in ids -> {
                        if (embedded) warn(path, "Embedded note becomes a link: $target")
                        if ('#' in targetWithHeading) warn(path, "Heading/block link opens the note at its start: $targetWithHeading")
                        "[${label(alias)}](note:${ids.getValue(resolved!!)})"
                    }
                    else -> { warn(path, "Missing or unsupported ${if (embedded) "attachment" else "note"}: $target"); match.value }
                }
                wikiEdits += Edit(at, match.range.last + 1, replacement)
            }
            val converted = rewrite(source, wikiEdits)
            val mathRanges = MathText.ranges(converted).map { it.start until it.end }
            val edits = mutableListOf<Edit>()
            parser.parse(converted).accept(object : AbstractVisitor() {
                override fun visit(n: Image) {
                    if (range(n)?.first?.let { at -> mathRanges.any { at in it } } == true) return
                    if (n.destination.startsWith("media:")) return
                    val resolved = resolve(n.destination.substringBefore('#'), path, false)
                    val asset = images[resolved]
                    if (asset == null) { warn(path, "Missing or unsupported image: ${n.destination}"); return }
                    val span = range(n) ?: error("Image source range is unavailable")
                    usedMedia += asset.id
                    edits += Edit(span.first, span.last + 1, "![${label(plain(n))}](media:${asset.id})")
                }
                override fun visit(n: Link) {
                    if (range(n)?.first?.let { at -> mathRanges.any { at in it } } == true) return
                    if (n.destination.startsWith("note:")) { visitChildren(n); return }
                    var hasImage = false
                    n.accept(object : AbstractVisitor() { override fun visit(image: Image) { hasImage = true } })
                    if (hasImage) { warn(path, "Linked image keeps the image; its enclosing link is not imported"); visitChildren(n); return }
                    val target = n.destination.substringBefore('#')
                    if (!target.endsWith(".md", true) && !target.endsWith(".markdown", true)) return
                    val resolved = resolve(target, path, false)
                    val noteId = ids[resolved]
                    if (noteId == null) { warn(path, "Missing linked note: ${n.destination}"); return }
                    if ('#' in n.destination) warn(path, "Heading/block link opens the note at its start: ${n.destination}")
                    val span = range(n) ?: error("Link source range is unavailable")
                    val first = n.firstChild?.let(::range)?.first
                    val last = n.lastChild?.let(::range)?.last
                    val content = if (first != null && last != null && first <= last) converted.substring(first, last + 1) else label(plain(n))
                    edits += Edit(span.first, span.last + 1, "[$content](note:$noteId)")
                }
            })
            val parent = path.substringBeforeLast('/', "").let { if (top != null) it.removePrefix(top).removePrefix("/") else it }
            val unit = selectedUnit?.let { id -> existingUnits.first { it.id == id } } ?: parent.takeIf { it.isNotEmpty() }?.let { folder ->
                require(folder.length <= 300) { "Folder path is too long for a unit; choose an existing unit" }
                val matches = existingUnits.filter { it.subjectId == subject.id && it.name == folder }
                require(matches.size <= 1) { "Multiple units are named '$folder'; select a unit before importing" }
                matches.singleOrNull() ?: units.getOrPut(folder) { Chapter(stableId("md-unit", subject.id, folder), subject.id, folder) }
            }
            if (unit != null) units.putIfAbsent(unit.name, unit)
            val title = path.substringAfterLast('/').substringBeforeLast('.').replace(Regex(" [0-9a-fA-F]{32}$"), "")
            require(title.isNotBlank() && title.length <= 300) { "Invalid Markdown note title" }
            val note = Note(ids.getValue(path), subject.id, unit?.id, title, rewrite(converted, edits))
            note.validate()
            RichText.render(note.markdown).notices.forEach { warn(path, it) }
            locations += MarkdownLocation(path, note.id, unit?.name)
            note
        }
        val pack = StudyPack(subjects = listOf(subject), chapters = units.values.distinctBy { it.id }, notes = notes)
        Portability.encode(pack) // validates references and the existing portable JSON size bound
        return MarkdownImportPlan(pack, images.values.distinctBy { it.id }.filter { it.id in usedMedia }, locations, warnings.toList())
    }
    private fun stableId(prefix: String, subject: String, path: String): String = "$prefix-" + MessageDigest.getInstance("SHA-256")
        .digest("$subject\u0000$path".toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}
