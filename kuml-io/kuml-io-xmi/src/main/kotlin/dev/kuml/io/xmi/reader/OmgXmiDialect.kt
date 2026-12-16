package dev.kuml.io.xmi.reader

import dev.kuml.io.xmi.OmgXmi
import java.io.InputStream
import javax.xml.stream.XMLStreamConstants
import javax.xml.stream.XMLStreamException

/** Decides from the root element which XMI dialect a file is in. */
public object OmgXmiDialect {
    /**
     * Reads at most [maxBytes] up to the first start element. True if the root or its first child declares the OMG UML 2.5.1
     * namespace and the Eclipse UML2 namespace is not declared. False for anything else, also for input that cannot be read.
     */
    public fun isOmgUml251(
        input: InputStream,
        maxBytes: Long = 64 * 1024,
    ): Boolean {
        val bounded = BoundedInputStream(delegate = input, max = maxBytes)
        val reader =
            try {
                HardenedStax.factory().createXMLStreamReader(bounded)
            } catch (_: XMLStreamException) {
                return false
            }
        try {
            var omg = false
            var eclipse = false
            var elements = 0
            while (reader.hasNext()) {
                val event = reader.next()
                if (event == XMLStreamConstants.DTD) return false
                if (event != XMLStreamConstants.START_ELEMENT) continue
                elements++
                val namespaces = (0 until reader.namespaceCount).map { reader.getNamespaceURI(it) ?: "" } + (reader.namespaceURI ?: "")
                if (namespaces.any { it == OmgXmi.UML_NS }) omg = true
                if (namespaces.any { it.startsWith(ECLIPSE_UML_PREFIX) || it.startsWith(ECLIPSE_UML2_PREFIX) }) eclipse = true
                // The root and the model element below it carry the declarations.
                if (elements >= 2) break
            }
            return omg && !eclipse
        } catch (_: XMLStreamException) {
            return false
        } catch (_: SecurityException) {
            return false
        } finally {
            try {
                reader.close()
            } catch (_: XMLStreamException) {
                // nothing to do
            }
        }
    }

    private const val ECLIPSE_UML_PREFIX = "http://www.eclipse.org/uml2/"
    private const val ECLIPSE_UML2_PREFIX = "http://www.eclipse.org/emf/"
}
