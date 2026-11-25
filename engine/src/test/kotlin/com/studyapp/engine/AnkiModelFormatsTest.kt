package com.studyapp.engine

import java.util.Base64
import kotlinx.serialization.json.*
import org.junit.Test
import org.junit.Assert.*

class AnkiModelFormatsTest {
    private val fixture = Portability.json.parseToJsonElement(javaClass.getResource("/anki/model-formats.json")!!.readText()).jsonObject
    private val legacy get() = fixture.getValue("legacy").jsonObject
    private val normalized get() = fixture.getValue("normalized").jsonArray.map { it.jsonObject }
    private fun bytes(value: JsonObject) = Base64.getDecoder().decode(value.getValue("config").jsonPrimitive.content)
    private fun read(value: JsonObject): AnkiModel = AnkiModelFormats.normalized(
        value.getValue("id").jsonPrimitive.content, value.getValue("name").jsonPrimitive.content, bytes(value),
        value.getValue("fields").jsonArray.map { AnkiModelFormats.Field(it.jsonObject.getValue("ordinal").jsonPrimitive.int, it.jsonObject.getValue("name").jsonPrimitive.content) },
        value.getValue("templates").jsonArray.map { AnkiModelFormats.Template(it.jsonObject.getValue("ordinal").jsonPrimitive.int, it.jsonObject.getValue("name").jsonPrimitive.content, bytes(it.jsonObject)) },
    )
    private val fields = listOf(AnkiModelFormats.Field(0, "Front"))
    private val templates = listOf(AnkiModelFormats.Template(0, "Card", byteArrayOf()))
    private fun reject(block: () -> Unit) {
        try { block(); fail("Invalid Anki model accepted") } catch (_: IllegalArgumentException) {}
    }
    @Test fun independentLegacyAndNormalizedModelsHaveIdenticalFieldsTemplatesKindAndCss() {
        assertEquals(4, normalized.size)
        normalized.forEach { value ->
            val id = value.getValue("id").jsonPrimitive.content
            val old = AnkiModelFormats.legacy(id, legacy.getValue(id).jsonObject)
            assertEquals(old, read(value))
        }
        assertEquals(setOf("Basic", "Basic (and reversed card)", "Basic (optional reversed card)", "Cloze"), normalized.map { read(it).name }.toSet())
    }
    @Test fun databaseRowOrderDoesNotChangeFieldOrTemplateOrder() {
        normalized.forEach { value ->
            val scrambled = JsonObject(value + mapOf("fields" to JsonArray(value.getValue("fields").jsonArray.reversed()), "templates" to JsonArray(value.getValue("templates").jsonArray.reversed())))
            assertEquals(read(value), read(scrambled))
        }
    }
    @Test fun independentClozeAndReversedFormatsFeedTheRealTemplateAdapter() {
        val cloze = normalized.map(::read).single { it.cloze }
        val note = AnkiNote("note", cloze.id, "guid", listOf("The {{c1::cell}} makes {{c2::ATP}}", "Extra"))
        val result = AnkiTemplates.render(cloze, note, 0, 1)
        assertFalse(result.front.contains("cell")); assertTrue(result.back.contains("cell")); assertTrue(result.back.contains("Extra"))
        val reversed = normalized.map(::read).single { it.name == "Basic (and reversed card)" }
        val reverse = AnkiTemplates.render(reversed, AnkiNote("other", reversed.id, "guid2", listOf("DNA", "Expanded")), 1)
        assertEquals("Expanded", reverse.front); assertTrue(reverse.back.contains("DNA"))
    }
    @Test fun missingDuplicateNegativeAndOversizedOrdinalsFailExplicitly() {
        listOf(listOf(AnkiModelFormats.Field(1, "Front")), listOf(AnkiModelFormats.Field(-1, "Front")), fields + fields, List(201) { AnkiModelFormats.Field(it, "Field $it") }).forEach {
            reject { AnkiModelFormats.normalized("123", "Basic", byteArrayOf(), it, templates) }
        }
        reject { AnkiModelFormats.normalized("123", "Basic", byteArrayOf(), fields, templates + templates) }
        val first = legacy.entries.first()
        reject { AnkiModelFormats.legacy("wrong-key", first.value.jsonObject) }
        reject { AnkiModelFormats.legacy(first.key, JsonObject(first.value.jsonObject - "flds")) }
    }
    @Test fun duplicateConfigPropertiesWrongWireTypesMalformedUtf8AndUnknownKindReject() {
        listOf(byteArrayOf(8, 1, 8, 0), byteArrayOf(8, 2), byteArrayOf(26, 1, -1), byteArrayOf(26, 5, 1), byteArrayOf(25) + ByteArray(8), byteArrayOf(9) + ByteArray(8), ByteArray(1024 * 1024 + 1)).forEach {
            reject { AnkiModelFormats.normalized("123", "Basic", it, fields, templates) }
        }
        reject { AnkiModelFormats.normalized("123", "Basic", byteArrayOf(), fields, listOf(AnkiModelFormats.Template(0, "Card", byteArrayOf(8, 0)))) }
        reject { AnkiModelFormats.normalized("123", "Basic", byteArrayOf(), fields, listOf(AnkiModelFormats.Template(0, "Card", byteArrayOf(10, 0, 10, 0)))) }
    }
    @Test fun absentProtoDefaultsAndOrdinaryUnknownFieldsRemainForwardCompatible() {
        val empty = AnkiModelFormats.normalized("123", "Basic", byteArrayOf(), fields, templates)
        assertFalse(empty.cloze); assertEquals("", empty.css); assertEquals("", empty.templates.single().front)
        assertEquals(empty, AnkiModelFormats.normalized("123", "Basic", byteArrayOf(-104, 6, 1), fields, templates))
    }
}
