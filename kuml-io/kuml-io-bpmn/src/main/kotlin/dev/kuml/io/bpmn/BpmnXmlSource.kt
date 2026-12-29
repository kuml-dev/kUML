package dev.kuml.io.bpmn

import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.ErrorHandler
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.SAXParseException
import java.io.CharConversionException
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.UnsupportedEncodingException
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

/** Hardened DOM parsing: no DOCTYPE, no external resources, bounded size and shape, nothing printed. */
internal object BpmnXmlSource {
    private const val MAX_ID_ECHO = 80

    private val ID_ATTRIBUTES =
        setOf(
            "id",
            "sourceRef",
            "targetRef",
            "processRef",
            "default",
            "attachedToRef",
            "calledElement",
            "dataStoreRef",
            "dataObjectRef",
        )

    fun parse(
        source: InputSource,
        limits: BpmnXmlReadLimits,
    ): Document {
        source.byteStream?.let { source.byteStream = BoundedStream(delegate = it, limit = limits.maxBytes) }
        val builder = factory(limits).newDocumentBuilder()
        builder.setEntityResolver { _, _ -> throw SAXException("external resources are not allowed") }
        builder.setErrorHandler(
            object : ErrorHandler {
                override fun warning(exception: SAXParseException) = Unit

                override fun error(exception: SAXParseException) = throw exception

                override fun fatalError(exception: SAXParseException) = throw exception
            },
        )
        val document =
            try {
                builder.parse(source)
            } catch (e: SAXException) {
                val line = (e as? SAXParseException)?.lineNumber?.takeIf { it > 0 }
                throw BpmnXmlImportException(
                    message =
                        "not well-formed XML, contains a DOCTYPE, or exceeds a parser limit" +
                            line?.let { " (line $it)" }.orEmpty(),
                    cause = e,
                )
            } catch (e: SizeLimitException) {
                throw BpmnXmlImportException(message = "document exceeds the size limit of ${limits.maxBytes} bytes", cause = e)
            } catch (e: CharConversionException) {
                throw BpmnXmlImportException(message = "the document has an invalid character encoding", cause = e)
            } catch (e: UnsupportedEncodingException) {
                throw BpmnXmlImportException(message = "the document declares an unsupported encoding", cause = e)
            }
        checkShape(document = document, limits = limits)
        return document
    }

    private fun factory(limits: BpmnXmlReadLimits): DocumentBuilderFactory =
        DocumentBuilderFactory.newDefaultInstance().apply {
            isNamespaceAware = true
            setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            setFeature("http://xml.org/sax/features/external-general-entities", false)
            setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
            isXIncludeAware = false
            isExpandEntityReferences = false
            setAttributeIfSupported(name = XMLConstants.ACCESS_EXTERNAL_DTD, value = "")
            setAttributeIfSupported(name = XMLConstants.ACCESS_EXTERNAL_SCHEMA, value = "")
            setAttributeIfSupported(name = "jdk.xml.maxElementDepth", value = limits.maxDepth.toString())
            setAttributeIfSupported(name = "jdk.xml.elementAttributeLimit", value = limits.maxAttributesPerElement.toString())
        }

    private fun DocumentBuilderFactory.setAttributeIfSupported(
        name: String,
        value: String,
    ) {
        try {
            setAttribute(name, value)
        } catch (_: IllegalArgumentException) {
            // Another JAXP implementation; the own shape check below still applies.
        }
    }

    /** Walks the tree with node pointers (no recursion) before anything recursive (textContent, sub-processes) runs. */
    private fun checkShape(
        document: Document,
        limits: BpmnXmlReadLimits,
    ) {
        val root: Node = document.documentElement ?: return
        var node: Node? = root
        var depth = 1
        var elements = 0
        while (node != null) {
            if (node is Element) {
                if (++elements > limits.maxElements) fail("the document holds more than ${limits.maxElements} elements")
                if (depth > limits.maxDepth) fail("elements are nested deeper than ${limits.maxDepth} levels")
                checkElement(element = node, limits = limits)
            }
            val child = node.firstChild
            if (child != null) {
                node = child
                depth++
                continue
            }
            var current: Node = node
            while (current !== root && current.nextSibling == null) {
                current = current.parentNode
                depth--
            }
            node = if (current === root) null else current.nextSibling
        }
    }

    private fun checkElement(
        element: Element,
        limits: BpmnXmlReadLimits,
    ) {
        if (element.tagName.length > limits.maxNameLength) fail("an element name is longer than ${limits.maxNameLength} characters")
        val attributes = element.attributes
        if (attributes.length > limits.maxAttributesPerElement) {
            fail("an element has more than ${limits.maxAttributesPerElement} attributes")
        }
        for (i in 0 until attributes.length) {
            val attribute = attributes.item(i)
            val name = attribute.nodeName
            if (name.length > limits.maxNameLength) fail("an attribute name is longer than ${limits.maxNameLength} characters")
            val max =
                when (name) {
                    in ID_ATTRIBUTES -> limits.maxIdLength
                    "name" -> limits.maxNameLength
                    else -> limits.maxTextLength
                }
            if (attribute.nodeValue.length > max) {
                fail("the value of attribute '${clean(name)}'${at(element)} is longer than $max characters")
            }
        }
        var text = 0L
        var child = element.firstChild
        while (child != null) {
            if (child.nodeType == Node.TEXT_NODE || child.nodeType == Node.CDATA_SECTION_NODE) {
                text += child.nodeValue.length
                if (text > limits.maxTextLength) fail("a text${at(element)} is longer than ${limits.maxTextLength} characters")
            }
            child = child.nextSibling
        }
    }

    /** ` in element 'id'` for the nearest element with an id, never any content. */
    private fun at(element: Element): String {
        var current: Node? = element
        while (current is Element) {
            val id = current.getAttribute("id")
            if (id.isNotBlank()) return " in element '${clean(id)}'"
            current = current.parentNode
        }
        return ""
    }

    private fun clean(text: String): String = BpmnXmlWarnings(max = 1, verb = "imported").safe(text = text, maxLength = MAX_ID_ECHO)

    private fun fail(message: String): Nothing = throw BpmnXmlImportException(message = message)

    private class SizeLimitException : IOException("size limit exceeded")

    private class BoundedStream(
        delegate: InputStream,
        private val limit: Long,
    ) : FilterInputStream(delegate) {
        private var count = 0L

        override fun read(): Int {
            val byte = super.read()
            if (byte >= 0) add(1)
            return byte
        }

        override fun read(
            b: ByteArray,
            off: Int,
            len: Int,
        ): Int {
            val n = super.read(b, off, len)
            if (n > 0) add(n.toLong())
            return n
        }

        override fun skip(n: Long): Long = super.skip(n).also { add(it) }

        override fun markSupported(): Boolean = false

        private fun add(n: Long) {
            count += n
            if (count > limit) throw SizeLimitException()
        }
    }
}
