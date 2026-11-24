package com.studyapp.engine

import org.junit.Assert.*
import org.junit.Test

class AnkiTemplatesTest {
    private fun render(front: String, back: String = "{{Back}}", fields: List<String> = listOf("<b>DNA</b>", "Answer", ""), cloze: Int? = null): AnkiRenderedCard {
        val model = AnkiModel("model", "Basic", cloze != null, listOf("Front", "Back", "Reverse"), listOf(AnkiTemplate("Card", front, back)))
        return AnkiTemplates.render(model, AnkiNote("note", "model", "guid", fields), 0, cloze, "Science::Biology")
    }
    private fun rejects(block: () -> Unit) { try { block(); fail("Expected rejection") } catch (_: IllegalArgumentException) {} }

    @Test fun basicFrontSideAndSpecialFields() {
        val card = render("{{Front}} · {{Subdeck}}", "{{FrontSide}}<hr>{{Back}}")
        assertEquals("<b>DNA</b> · Biology", card.front)
        assertEquals("<b>DNA</b> · Biology<hr>Answer", card.back)
        assertTrue(card.notices.isEmpty())
    }
    @Test fun conditionalAndInvertedOptionalReversedFields() {
        val template = "{{#Reverse}}{{Front}}{{/Reverse}}{{^Reverse}}No reverse{{/Reverse}}"
        assertEquals("No reverse", render(template).front)
        assertEquals("<b>DNA</b>", render(template, fields = listOf("<b>DNA</b>", "Answer", "yes")).front)
        assertEquals("<b>DNA</b>", render("{{#Front}}{{#Front}}{{Front}}{{/Front}}{{/Front}}").front)
        rejects { render("{{#Front}}missing") }
        rejects { render("{{/Front}}") }
    }
    @Test fun fieldsAreInsertedOnceAndCannotInjectTemplateDirectives() {
        assertEquals("{{Back}}", render("{{Front}}", fields = listOf("{{Back}}", "secret", "")).front)
        assertEquals("DNA", render("{{text:Front}}").front)
    }
    @Test fun unsupportedFiltersAndActiveContentAreExplicit() {
        val card = render("{{unknown:Front}}<script>danger()</script>", "{{type:Back}} {{missing}}")
        assertTrue(card.notices.any { it.contains("Unsupported Anki filter") })
        assertTrue(card.notices.any { it.contains("Active Anki") })
        assertTrue(card.notices.any { it.contains("Unknown template field") })
        assertFalse(RichText.render(card.front).html.contains("script"))
        assertFalse(RichText.render(card.front).html.contains("danger()"))
    }
    @Test fun clozeHintsAnswersNestedDeletionsAndMathBraces() {
        val text = "The {{c1::mitochondrion::organelle}} makes {{c2::ATP}}. Nested {{c3::outer {{c4::inner}}}}. {{c5::\\frac{1}{2}}}"
        assertEquals(setOf(1, 2, 3, 4, 5), AnkiTemplates.clozeOrdinals(text))
        val first = render("{{cloze:Front}}", "{{cloze:Front}}", listOf(text, "", ""), 1)
        assertTrue(first.front.contains("[organelle]"))
        assertFalse(first.front.contains("mitochondrion"))
        assertTrue(first.back.contains(">mitochondrion</span>"))
        val nested = render("{{cloze:Front}}", fields = listOf(text, "", ""), cloze = 4)
        assertTrue(nested.front.contains("outer <span class=\"cloze\">[…]"))
        assertTrue(nested.front.contains("\\frac{1}{2}"))
        assertFalse(nested.front.contains("{{c"))
    }
    @Test fun repeatedOrdinalsAreHiddenTogetherAndHintHtmlIsEscaped() {
        val c = render("{{cloze:Front}}", fields = listOf("{{c1::one::<img src=x onerror=y>}} and {{c1::two}}", "", ""), cloze = 1)
        assertFalse(c.front.contains("<img"))
        assertTrue(c.front.contains("&lt;img"))
        assertTrue(c.front.endsWith("[…]${"</span>"}"))
    }
    @Test fun rejectsInvalidOrUnboundedDocuments() {
        rejects { AnkiTemplates.clozeOrdinals("{{c0::bad}}") }
        rejects { AnkiTemplates.clozeOrdinals("{{c10000::bad}}") }
        rejects { AnkiTemplates.clozeOrdinals("{{c99999999999999999999::bad}}") }
        rejects { AnkiTemplates.clozeOrdinals("{{c1::open") }
        rejects { AnkiTemplates.clozeOrdinals("x".repeat(200001)) }
        rejects { render("{{Front}}".repeat(10000), fields = listOf("x".repeat(100), "", "")) }
        val nested = "{{#Front}}".repeat(34) + "text" + "{{/Front}}".repeat(34)
        rejects { render(nested) }
    }
}
