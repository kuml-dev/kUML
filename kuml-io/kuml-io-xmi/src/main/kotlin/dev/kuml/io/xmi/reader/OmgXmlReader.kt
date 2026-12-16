package dev.kuml.io.xmi.reader

import java.io.InputStream
import javax.xml.stream.XMLStreamConstants
import javax.xml.stream.XMLStreamException
import javax.xml.stream.XMLStreamReader

/**
 * Reads an XML document into an [XElement] tree. Hostile input is expected: no DOCTYPE, no entity, no file or network
 * access; byte, depth, element, attribute and text caps; no recursion over the input structure.
 */
internal object OmgXmlReader {
    fun read(
        input: InputStream,
        limits: OmgXmiReadLimits,
    ): XElement {
        val bounded = BoundedInputStream(delegate = input, max = limits.maxBytes)
        var reader: XMLStreamReader? = null
        try {
            reader = HardenedStax.factory(limits.maxDepth).createXMLStreamReader(bounded)
            return parse(reader = reader, limits = limits)
        } catch (e: XMLStreamException) {
            if (bounded.exceeded) throw OmgXmiImportException(message = "input is larger than ${limits.maxBytes} bytes")
            val line = e.location?.lineNumber ?: -1
            throw OmgXmiImportException(message = "not well-formed XML" + if (line > 0) " at line $line" else "", cause = e)
        } catch (e: SecurityException) {
            throw OmgXmiImportException(message = "external resources are not allowed", cause = e)
        } finally {
            try {
                reader?.close()
            } catch (_: XMLStreamException) {
                // nothing to do
            }
        }
    }

    private fun parse(
        reader: XMLStreamReader,
        limits: OmgXmiReadLimits,
    ): XElement {
        var current: XElement? = null
        var root: XElement? = null
        var count = 0
        var depth = 0
        while (reader.hasNext()) {
            when (reader.next()) {
                XMLStreamConstants.DTD -> throw OmgXmiImportException(message = "DOCTYPE is not allowed")
                XMLStreamConstants.ENTITY_REFERENCE -> throw OmgXmiImportException(message = "entity references are not allowed")
                XMLStreamConstants.START_ELEMENT -> {
                    depth++
                    if (depth >
                        limits.maxDepth
                    ) {
                        throw OmgXmiImportException(message = "elements are nested deeper than ${limits.maxDepth} levels")
                    }
                    count++
                    if (count > limits.maxElements) throw OmgXmiImportException(message = "more than ${limits.maxElements} elements")
                    val element = startElement(reader = reader, limits = limits, parent = current)
                    // Text before the first child is only indentation: forget it so formatting never counts as content.
                    current?.let { parent -> if (parent.text?.isBlank() == true) parent.text = null }
                    current?.children?.add(element)
                    if (root == null) root = element
                    current = element
                }
                XMLStreamConstants.END_ELEMENT -> {
                    depth--
                    current = current?.parent
                }
                XMLStreamConstants.CHARACTERS, XMLStreamConstants.CDATA, XMLStreamConstants.SPACE -> {
                    val target = current
                    if (target != null) {
                        val chunk = reader.text
                        // Whitespace between sibling elements is formatting, not text, and must not count toward maxTextLength.
                        if (target.children.isNotEmpty() && chunk.isBlank()) continue
                        val buffer = target.text ?: StringBuilder().also { target.text = it }
                        if (buffer.length + chunk.length > limits.maxTextLength) {
                            throw OmgXmiImportException(
                                message = "text longer than ${limits.maxTextLength} characters at line ${reader.location.lineNumber}",
                            )
                        }
                        buffer.append(chunk)
                    }
                }
                else -> Unit
            }
        }
        return root ?: throw OmgXmiImportException(message = "the document has no root element")
    }

    private fun startElement(
        reader: XMLStreamReader,
        limits: OmgXmiReadLimits,
        parent: XElement?,
    ): XElement {
        val line = reader.location.lineNumber
        val attributeCount = reader.attributeCount
        if (attributeCount > limits.maxAttributesPerElement) {
            throw OmgXmiImportException(message = "more than ${limits.maxAttributesPerElement} attributes on an element at line $line")
        }
        val attributes = ArrayList<XAttr>(attributeCount)
        var xmiType: XQName? = null
        for (i in 0 until attributeCount) {
            val value = reader.getAttributeValue(i)
            if (value.length > limits.maxTextLength) {
                throw OmgXmiImportException(message = "attribute value longer than ${limits.maxTextLength} characters at line $line")
            }
            val ns = reader.getAttributeNamespace(i) ?: ""
            val local = reader.getAttributeLocalName(i)
            if (local == "name" && value.length > limits.maxNameLength) {
                throw OmgXmiImportException(message = "name longer than ${limits.maxNameLength} characters at line $line")
            }
            attributes += XAttr(nsUri = ns, localName = local, value = value)
            if (local == "type" && ns.startsWith(XElement.XMI_NS_PREFIX) && xmiType == null) {
                xmiType = resolveType(reader = reader, value = value)
            }
        }
        return XElement(
            nsUri = reader.namespaceURI ?: "",
            localName = reader.localName,
            attributes = attributes,
            xmiType = xmiType,
            line = line,
            parent = parent,
        )
    }

    /** `prefix:Name` is resolved with the namespace context of this very element; `Name` uses the default namespace. */
    private fun resolveType(
        reader: XMLStreamReader,
        value: String,
    ): XQName? {
        val colon = value.indexOf(':')
        val prefix = if (colon >= 0) value.substring(0, colon) else ""
        val local = if (colon >= 0) value.substring(colon + 1) else value
        if (local.isEmpty()) return null
        val ns = reader.namespaceContext.getNamespaceURI(prefix) ?: return null
        return XQName(nsUri = ns, localName = local)
    }
}
