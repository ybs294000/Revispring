package com.studyapp.engine

enum class MarkdownKind { HEADING, PARAGRAPH, BULLET, CODE, QUOTE }
data class MarkdownBlock(val kind: MarkdownKind, val text: String, val level: Int = 0)
object MarkdownNotes {
    fun blocks(markdown: String): List<MarkdownBlock> {
        val result = mutableListOf<MarkdownBlock>(); val paragraph = mutableListOf<String>(); val code = mutableListOf<String>(); var fenced = false
        fun flush() { if (paragraph.isNotEmpty()) { result += MarkdownBlock(MarkdownKind.PARAGRAPH, paragraph.joinToString("\n")); paragraph.clear() } }
        markdown.replace("\r\n", "\n").split('\n').forEach { line ->
            when {
                line.trimStart().startsWith("```") -> { flush(); if (fenced) { result += MarkdownBlock(MarkdownKind.CODE, code.joinToString("\n")); code.clear() }; fenced = !fenced }
                fenced -> code += line
                line.isBlank() -> flush()
                Regex("^#{1,6} ").containsMatchIn(line) -> { flush(); val n = line.takeWhile { it == '#' }.length; result += MarkdownBlock(MarkdownKind.HEADING, line.drop(n + 1), n) }
                Regex("^\\s*([-*+] |\\d+\\. )").containsMatchIn(line) -> { flush(); result += MarkdownBlock(MarkdownKind.BULLET, line.trimStart().replaceFirst(Regex("^([-*+] |\\d+\\. )"), "")) }
                line.startsWith("> ") -> { flush(); result += MarkdownBlock(MarkdownKind.QUOTE, line.drop(2)) }
                else -> paragraph += line
            }
        }
        flush(); if (fenced || code.isNotEmpty()) result += MarkdownBlock(MarkdownKind.CODE, code.joinToString("\n"))
        return result
    }
}
data class SheetSource(val id: String, val title: String, val body: String)
data class SheetDraft(val markdown: String, val sourceIds: List<String>, val truncated: Boolean)
object RevisionSheets {
    fun build(title: String, sources: List<SheetSource>, limit: Int = 80_000): SheetDraft {
        require(title.isNotBlank() && limit in 100..80_000)
        val out = StringBuilder("# ${title.replace('\n', ' ')}\n\n")
        val ids = mutableListOf<String>(); var truncated = false
        sources.distinctBy { it.id }.filter { it.body.isNotBlank() }.forEach { source ->
            if (truncated) return@forEach
            val block = "## ${source.title.replace('\n', ' ')}\n\n${source.body}\n\n"
            val remaining = limit - out.length - 45
            if (block.length <= remaining) { out.append(block); ids += source.id }
            else { if (remaining > 0) { out.append(block.take(remaining)); ids += source.id }; out.append("\n\n[Additional source content was truncated.]\n"); truncated = true }
        }
        return SheetDraft(out.toString().take(limit), ids, truncated)
    }
}
