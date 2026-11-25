package com.studyapp.engine

import java.io.StringReader
import java.nio.ByteBuffer
import javax.xml.parsers.SAXParserFactory
import kotlin.math.ceil
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.ext.DefaultHandler2

/** Validates an inert drawing subset without rewriting its content-addressed original bytes.
 * No DTD, entities, scripts, HTML, animation, external resources or unbounded use expansion.
 */
object SafeSvg {
    data class Dimensions(val width: Int, val height: Int)
    private const val SVG = "http://www.w3.org/2000/svg"
    private const val XLINK = "http://www.w3.org/1999/xlink"
    private val tags = setOf("svg", "g", "defs", "path", "rect", "circle", "ellipse", "line", "polyline", "polygon", "text", "tspan", "textPath", "linearGradient", "radialGradient", "stop", "clipPath", "mask", "pattern", "marker", "symbol", "use", "title", "desc")
    private val properties = setOf("fill", "fill-opacity", "fill-rule", "stroke", "stroke-width", "stroke-opacity", "stroke-linecap", "stroke-linejoin", "stroke-miterlimit", "stroke-dasharray", "stroke-dashoffset", "opacity", "color", "font-family", "font-size", "font-weight", "font-style", "text-anchor", "dominant-baseline", "alignment-baseline", "letter-spacing", "word-spacing", "stop-color", "stop-opacity", "clip-path", "clip-rule", "mask", "marker-start", "marker-mid", "marker-end", "paint-order", "vector-effect", "visibility", "display", "shape-rendering", "text-rendering", "image-rendering")
    private val attributes = properties + setOf("id", "class", "style", "version", "width", "height", "x", "y", "x1", "x2", "y1", "y2", "dx", "dy", "r", "rx", "ry", "cx", "cy", "fx", "fy", "fr", "d", "points", "transform", "viewBox", "preserveAspectRatio", "href", "gradientUnits", "gradientTransform", "spreadMethod", "offset", "clipPathUnits", "maskUnits", "maskContentUnits", "patternUnits", "patternContentUnits", "patternTransform", "markerUnits", "markerWidth", "markerHeight", "refX", "refY", "orient", "startOffset", "textLength", "lengthAdjust", "role", "aria-label")
    private val numericStyles = setOf("fill-opacity", "stroke-width", "stroke-opacity", "stroke-miterlimit", "stroke-dasharray", "stroke-dashoffset", "opacity", "font-size", "letter-spacing", "word-spacing", "stop-opacity")
    private val numericAttributes = numericStyles + setOf("width", "height", "x", "y", "x1", "x2", "y1", "y2", "dx", "dy", "r", "rx", "ry", "cx", "cy", "fx", "fy", "fr", "points", "transform", "viewBox", "gradientTransform", "patternTransform", "offset", "markerWidth", "markerHeight", "refX", "refY", "orient", "startOffset", "textLength")
    private val identifier = Regex("[A-Za-z0-9_][A-Za-z0-9_.:-]{0,127}")
    private val number = Regex("[-+]?(?:[0-9]*\\.[0-9]+|[0-9]+\\.?[0-9]*)(?:[eE][-+]?[0-9]+)?")
    private val localUrl = Regex("""url\(\s*(['"]?)#([A-Za-z0-9_.:-]+)\1\s*\)""", RegexOption.IGNORE_CASE)
    private class Shape { val children = mutableListOf<Shape>(); val references = mutableListOf<String>() }

    fun inspect(bytes: ByteArray): Dimensions {
        require(bytes.size in 1..2 * 1024 * 1024) { "SVG must be at most 2 MiB" }
        val source = try { Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF") }
        catch (error: java.nio.charset.CharacterCodingException) { throw IllegalArgumentException("SVG must use valid UTF-8", error) }
        Regex("^<\\?xml\\s+([^?]*)\\?>").find(source)?.groupValues?.get(1)?.let { declaration ->
            Regex("encoding\\s*=\\s*['\"]([^'\"]+)['\"]").find(declaration)?.groupValues?.get(1)?.let {
                require(it.equals("UTF-8", true) || it.equals("UTF8", true)) { "SVG must declare UTF-8 encoding" }
            }
        }
        val handler = Drawing()
        try {
            val reader = SAXParserFactory.newInstance().apply { isNamespaceAware = true }.newSAXParser().xmlReader
            reader.setFeature("http://xml.org/sax/features/external-general-entities", false)
            reader.setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            reader.contentHandler = handler; reader.entityResolver = handler; reader.errorHandler = handler
            reader.setProperty("http://xml.org/sax/properties/lexical-handler", handler)
            reader.parse(InputSource(StringReader(source)))
        } catch (error: SAXException) { throw IllegalArgumentException("Unsupported or invalid SVG: ${error.message}", error) }
        catch (error: javax.xml.parsers.ParserConfigurationException) { throw IllegalArgumentException("Secure SVG parser is unavailable", error) }
        return handler.finish()
    }

    private class Drawing : DefaultHandler2() {
        private val stack = mutableListOf<Shape>()
        private val ids = mutableMapOf<String, Shape>()
        private var root: Shape? = null
        private var size: Dimensions? = null
        private var count = 0
        private var textSize = 0
        override fun startDTD(name: String?, publicId: String?, systemId: String?) { throw SAXException("DOCTYPE is disabled") }
        override fun resolveEntity(publicId: String?, systemId: String?): InputSource { throw SAXException("External entities are disabled") }
        override fun resolveEntity(name: String?, publicId: String?, baseURI: String?, systemId: String?): InputSource { throw SAXException("External entities are disabled") }
        override fun processingInstruction(target: String?, data: String?) { throw SAXException("Processing instructions are disabled") }
        override fun error(error: org.xml.sax.SAXParseException) { throw error }
        override fun fatalError(error: org.xml.sax.SAXParseException) { throw error }
        override fun startElement(uri: String, localName: String, qName: String, attrs: Attributes) {
            require(uri == SVG && localName in tags) { "SVG element is unsupported: $localName" }
            require(++count <= 5000 && stack.size < 64) { "SVG drawing is too complex" }
            val node = Shape()
            if (stack.isEmpty()) {
                require(root == null && localName == "svg") { "SVG needs one svg root" }
                root = node; size = dimensions(attrs)
            } else stack.last().children += node
            require(attrs.length <= 100) { "SVG has too many attributes" }
            for (index in 0 until attrs.length) {
                val name = attrs.getLocalName(index); val namespace = attrs.getURI(index)
                val value = attrs.getValue(index)
                if (namespace == "http://www.w3.org/XML/1998/namespace" && name == "space") {
                    require(value in setOf("default", "preserve")); continue
                }
                require(namespace.isEmpty() || (namespace == XLINK && name == "href")) { "SVG attribute namespace is unsupported" }
                require(name in attributes && value.length <= if (name == "d") 500_000 else if (name == "points") 128_000 else 4096) { "SVG attribute is unsupported or too large: $name" }
                when (name) {
                    "id" -> { require(identifier.matches(value) && ids.put(value, node) == null) { "Invalid or duplicate SVG id" } }
                    "href" -> { require(value.startsWith('#') && identifier.matches(value.drop(1))) { "SVG only permits local fragment references" }; node.references += value.drop(1) }
                    "style" -> value.split(';').filter { it.isNotBlank() }.forEach { declaration ->
                        val split = declaration.indexOf(':'); require(split > 0) { "Invalid SVG style" }
                        val property = declaration.substring(0, split).trim()
                        require(property in properties) { "SVG style property is unsupported: $property" }
                        val styleValue = declaration.substring(split + 1).trim()
                        paint(styleValue, node); if (property in numericStyles) numbers(styleValue)
                    }
                    "d" -> { require(value.matches(Regex("[MmLlHhVvCcSsQqTtAaZz0-9eE+.,\\s-]*"))) { "Invalid SVG path" }; numbers(value) }
                    "aria-label", "class", "role" -> Unit
                    else -> { paint(value, node); if (name in numericAttributes) numbers(value) }
                }
            }
            stack += node
        }
        override fun endElement(uri: String?, localName: String?, qName: String?) { stack.removeAt(stack.lastIndex) }
        override fun characters(ch: CharArray, start: Int, length: Int) { textSize += length; require(textSize <= 200_000) { "SVG text is too long" } }
        private fun paint(value: String, shape: Shape) {
            require(!Regex("\\b(?:var|env|expression)\\s*\\(", RegexOption.IGNORE_CASE).containsMatchIn(value)) { "SVG dynamic styles are unsupported" }
            var remainder = value
            Regex("url\\([^)]*\\)", RegexOption.IGNORE_CASE).findAll(value).forEach {
                val match = localUrl.matchEntire(it.value) ?: throw IllegalArgumentException("SVG external resources are disabled")
                shape.references += match.groupValues[2]
                remainder = remainder.replace(it.value, "paint")
            }
            require(!remainder.contains("url", ignoreCase = true) && remainder.matches(Regex("[\\p{L}\\p{N}#().,%+_\\s'\"-]*"))) { "SVG value is unsupported or references external content" }
        }
        private fun numbers(value: String) { number.findAll(value).forEach { require(it.value.toDouble().let { n -> n.isFinite() && kotlin.math.abs(n) <= 10_000_000 }) { "SVG coordinate is too large" } } }
        fun finish(): Dimensions {
            val root = requireNotNull(root) { "Empty SVG drawing" }
            require(stack.isEmpty()) { "Unclosed SVG drawing" }
            var expanded = 0
            val visiting = mutableSetOf<Shape>()
            fun visit(node: Shape, depth: Int) {
                require(depth <= 64 && ++expanded <= 25_000 && visiting.add(node)) { "SVG has cyclic or excessive resource expansion" }
                node.children.forEach { visit(it, depth + 1) }
                node.references.forEach { visit(requireNotNull(ids[it]) { "SVG references a missing local resource" }, depth + 1) }
                visiting.remove(node)
            }
            visit(root, 0)
            return requireNotNull(size)
        }
    }

    private fun dimensions(attrs: Attributes): Dimensions {
        val box = attrs.getValue("viewBox")?.trim()?.split(Regex("[\\s,]+"))?.map { it.toDoubleOrNull() ?: throw IllegalArgumentException("Invalid SVG viewBox") }
        require(box == null || (box.size == 4 && box.all { it.isFinite() && kotlin.math.abs(it) <= 10_000_000 } && box[2] > 0 && box[3] > 0)) { "Invalid SVG viewBox" }
        fun length(value: String?, fallback: Double): Double {
            if (value == null) return fallback
            if (value.endsWith('%')) {
                require(value.dropLast(1).toDoubleOrNull()?.let { it.isFinite() && it > 0 && it <= 10_000_000 } == true) { "Invalid SVG percentage dimensions" }
                return fallback
            }
            val match = Regex("(${number.pattern})(px|pt|pc|in|cm|mm)?").matchEntire(value.trim()) ?: throw IllegalArgumentException("Unsupported SVG dimensions")
            val factor = when (match.groupValues[2]) { "pt" -> 96.0 / 72; "pc" -> 16.0; "in" -> 96.0; "cm" -> 96.0 / 2.54; "mm" -> 96.0 / 25.4; else -> 1.0 }
            return match.groupValues[1].toDouble() * factor
        }
        val width = length(attrs.getValue("width"), box?.get(2) ?: 300.0)
        val height = length(attrs.getValue("height"), box?.get(3) ?: 150.0)
        require(width.isFinite() && height.isFinite() && width > 0 && height > 0 && width <= 12000 && height <= 12000 && ceil(width) * ceil(height) <= 40_000_000) { "SVG dimensions are too large or invalid" }
        return Dimensions(ceil(width).toInt(), ceil(height).toInt())
    }
}
