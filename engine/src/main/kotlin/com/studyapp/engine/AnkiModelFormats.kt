package com.studyapp.engine

import kotlinx.serialization.json.*

/** Pure adapters for legacy col.models JSON and current normalized model/config rows.
 * Row ordering is explicit; imported configuration is never executable application code.
 */
object AnkiModelFormats {
    data class Field(val ordinal: Int, val name: String)
    data class Template(val ordinal: Int, val name: String, val config: ByteArray)

    fun legacy(id: String, value: JsonObject): AnkiModel {
        require(value["id"]?.jsonPrimitive?.content == id) { "Anki model identity does not match its key" }
        val fields = value.requiredArray("flds", 200).map { it.jsonObject }.sortedBy { it.requiredOrdinal() }
        val templates = value.requiredArray("tmpls", 100).map { it.jsonObject }.sortedBy { it.requiredOrdinal() }
        contiguous(fields.map { it.requiredOrdinal() }, 200)
        contiguous(templates.map { it.requiredOrdinal() }, 100)
        val kind = value["type"]?.jsonPrimitive?.intOrNull ?: throw IllegalArgumentException("Anki model kind is missing")
        return AnkiModel(id, value.requiredText("name"), cloze(kind), fields.map { it.requiredText("name") },
            templates.map { AnkiTemplate(it.requiredText("name"), it.requiredText("qfmt"), it.requiredText("afmt")) },
            value["css"]?.let { require(it is JsonPrimitive && it.isString); it.content }.orEmpty()).also(AnkiModel::validate)
    }

    fun normalized(id: String, name: String, config: ByteArray, fields: List<Field>, templates: List<Template>): AnkiModel {
        require(fields.size in 1..200 && templates.size in 1..100) { "Too many or missing Anki fields/templates" }
        val settings = Config(config)
        val kind = settings.integer(1) ?: 0L
        require(kind in 0..1) { "Unsupported Anki model kind" }
        val sortedFields = fields.sortedBy { it.ordinal }
        val sortedTemplates = templates.sortedBy { it.ordinal }
        contiguous(sortedFields.map { it.ordinal }, 200)
        contiguous(sortedTemplates.map { it.ordinal }, 100)
        return AnkiModel(id, name, cloze(kind.toInt()), sortedFields.map { it.name }, sortedTemplates.map {
            val template = Config(it.config)
            AnkiTemplate(it.name, template.text(1), template.text(2))
        }, settings.text(3)).also(AnkiModel::validate)
    }

    private fun cloze(kind: Int): Boolean { require(kind in 0..1) { "Unsupported Anki model kind" }; return kind == 1 }
    private fun contiguous(ordinals: List<Int>, maximum: Int) {
        require(ordinals.size in 1..maximum && ordinals == ordinals.indices.toList()) { "Anki fields/templates have missing, duplicate or invalid ordinals" }
    }
    private fun JsonObject.requiredArray(key: String, maximum: Int): JsonArray {
        val array = this[key] as? JsonArray ?: throw IllegalArgumentException("Missing Anki model $key")
        require(array.size in 1..maximum) { "Too many or missing Anki $key" }; return array
    }
    private fun JsonObject.requiredText(key: String): String {
        val value = this[key] as? JsonPrimitive
        require(value?.isString == true) { "Missing Anki model $key" }; return value.content
    }
    private fun JsonObject.requiredOrdinal(): Int = this["ord"]?.jsonPrimitive?.intOrNull ?: throw IllegalArgumentException("Missing Anki field/template ordinal")
    private class Config(bytes: ByteArray) {
        init { require(bytes.size <= 1024 * 1024) { "Anki config exceeds 1 MiB" } }
        private val fields = AnkiWire.fields(bytes, 1000, includeFixedFields = true)
        private fun one(number: Int): AnkiWire.Field? = fields.filter { it.number == number }.also {
            require(it.size <= 1) { "Duplicate Anki config property" }
        }.singleOrNull()
        fun integer(number: Int): Long? = one(number)?.let { requireNotNull(it.integer) { "Invalid Anki config integer" } }
        fun text(number: Int): String = one(number)?.let {
            val bytes = requireNotNull(it.bytes) { "Invalid Anki config text" }
            require(bytes.size <= 400_000) { "Anki config text is too large" }
            try { AnkiWire.utf8(bytes) } catch (error: java.nio.charset.CharacterCodingException) {
                throw IllegalArgumentException("Anki config text is not valid UTF-8", error)
            }
        }.orEmpty()
    }
}
