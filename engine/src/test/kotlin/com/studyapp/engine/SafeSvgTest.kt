package com.studyapp.engine

import org.junit.Test
import org.junit.Assert.*

class SafeSvgTest {
    private fun svg(body: String, size: String = "width=\"100\" height=\"60\"") = "<svg xmlns=\"http://www.w3.org/2000/svg\" $size>$body</svg>"
    private fun inspect(source: String) = SafeSvg.inspect(source.toByteArray(Charsets.UTF_8))
    private fun rejects(source: String) { try { inspect(source); fail("Unsafe SVG accepted") } catch (_: IllegalArgumentException) {} }
    @Test fun shapesLocalGradientsClozeMathPathsAndTextRemainValidWithoutRewriting() {
        val source = svg("""<defs><linearGradient id="g"><stop offset="0%" stop-color="#fff"/><stop offset="100%" stop-color="rgb(10,20,30)"/></linearGradient><path id="glyph" d="M0 0L10 20z"/></defs><rect width="100" height="60" fill="url(#g)"/><use href="#glyph" x="30"/><text x="10" y="30" style="font-size:12px;fill:#123">Cell &amp; ATP</text>""")
        assertEquals(SafeSvg.Dimensions(100, 60), inspect(source))
        assertEquals(SafeSvg.Dimensions(100, 60), inspect("\uFEFF<?xml version=\"1.0\"?>$source"))
        assertEquals(SafeSvg.Dimensions(100, 60), inspect(svg("<use xmlns:xlink=\"http://www.w3.org/1999/xlink\" xlink:href=\"#g\"/><defs><path id=\"g\" d=\"M0 0h1v1z\"/></defs>")))
    }
    @Test fun viewBoxPhysicalUnitsAndDefaultIntrinsicSizeAreBounded() {
        assertEquals(SafeSvg.Dimensions(96, 48), inspect(svg("", "width=\"72pt\" height=\"36pt\"")))
        assertEquals(SafeSvg.Dimensions(320, 180), inspect(svg("", "viewBox=\"0 0 320 180\"")))
        assertEquals(SafeSvg.Dimensions(300, 150), inspect(svg("", "")))
        for (size in listOf("width=\"0\"", "height=\"-1\"", "width=\"12001\"", "width=\"10000\" height=\"10000\"", "viewBox=\"0 0 NaN 2\"", "viewBox=\"0 0 1\"")) rejects(svg("", size))
    }
    @Test fun scriptsForeignObjectsEventsAnimationsExternalUrisAndCssCannotEnterImages() {
        listOf("<script>alert(1)</script>", "<foreignObject><div>HTML</div></foreignObject>", "<rect onload=\"alert(1)\"/>", "<animate attributeName=\"x\"/>", "<image href=\"https://example.invalid/x.png\"/>", "<use href=\"file:///etc/passwd\"/>", "<use href=\"data:image/svg+xml,bad\"/>", "<rect fill=\"url(https://example.invalid/x)\"/>", "<rect style=\"fill:u&#x72;l(https://example.invalid/x)\"/>", "<rect style=\"fill:var(--remote)\"/>", "<style>@import 'https://example.invalid';</style>", "<rect xml:base=\"https://example.invalid\"/>").forEach { rejects(svg(it)) }
    }
    @Test fun dtdEntitiesProcessingInstructionsAndMalformedXmlRejectBeforeResourceResolution() {
        rejects("<!DOCTYPE svg SYSTEM \"file:///etc/passwd\">" + svg(""))
        rejects("<!DOCTYPE svg [<!ENTITY x \"expanded\">]>" + svg("<text>&x;</text>"))
        rejects("<?xml-stylesheet href=\"https://example.invalid/style\"?>" + svg(""))
        rejects(svg("<rect>")); rejects("<html/>"); rejects(svg("<rect/><rect>"))
        rejects(svg("<g xmlns=\"http://www.w3.org/1999/xhtml\"/>"))
    }
    @Test fun cyclesMissingIdsAndExponentialReferenceExpansionAreBounded() {
        rejects(svg("<use id=\"self\" href=\"#self\"/>"))
        rejects(svg("<use href=\"#missing\"/>"))
        rejects(svg("<rect id=\"same\"/><circle id=\"same\"/>"))
        val levels = (0..15).joinToString("") { n -> if (n == 0) "<path id=\"p0\" d=\"M0 0h1\"/>" else "<g id=\"p$n\"><use href=\"#p${n-1}\"/><use href=\"#p${n-1}\"/></g>" }
        rejects(svg("<defs>$levels</defs><use href=\"#p15\"/>"))
        rejects(svg("<g>".repeat(65) + "</g>".repeat(65)))
    }
    @Test fun byteTextNodeAndCoordinateBoundsPreventOversizedInputs() {
        rejects(svg("<path d=\"M1e99 0\"/>")); rejects(svg("<rect/>".repeat(5001)))
        rejects(svg("<text>${"x".repeat(200_001)}</text>"))
        try { SafeSvg.inspect(ByteArray(2 * 1024 * 1024 + 1)); fail("Oversized SVG accepted") } catch (_: IllegalArgumentException) {}
        try { SafeSvg.inspect(byteArrayOf(-1)); fail("Invalid UTF-8 accepted") } catch (_: IllegalArgumentException) {}
    }
    @Test fun declaredEncodingMustAgreeWithStoredUtf8AndPercentDimensionsMustBeValid() {
        rejects("<?xml version=\"1.0\" encoding=\"UTF-16\"?>" + svg(""))
        assertEquals(SafeSvg.Dimensions(100, 60), inspect("<?xml version=\"1.0\" encoding=\"UTF-8\"?>" + svg("")))
        rejects(svg("", "width=\"NaN%\"")); rejects(svg("", "width=\"-2%\""))
    }
    @Test fun hexColourDigitsAndResourceNamesAreNotMisreadAsCoordinateExponents() {
        assertEquals(SafeSvg.Dimensions(100, 60), inspect(svg("<rect width=\"100\" height=\"60\" fill=\"#d8e7ff\"/><path id=\"p1e99\" d=\"M0 0h1\"/><use href=\"#p1e99\"/>")))
        rejects(svg("<text style=\"font-size:1e99px\">Too big</text>"))
        rejects(svg("<rect style=\"stroke-width:1e99\"/>"))
    }
}
