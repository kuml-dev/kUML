package dev.kuml.io.xmi.reader

import javax.xml.XMLConstants
import javax.xml.stream.XMLInputFactory
import javax.xml.stream.XMLResolver

/** The one place that builds an XML parser. DOCTYPE, entities and every external access are off. */
internal object HardenedStax {
    fun factory(maxDepth: Int = 512): XMLInputFactory {
        // newDefaultFactory: the JDK parser, not whatever the classpath (EMF runtime, Woodstox) registers.
        val factory = XMLInputFactory.newDefaultFactory()
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false)
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false)
        factory.setProperty(XMLInputFactory.IS_REPLACING_ENTITY_REFERENCES, false)
        factory.setProperty(XMLInputFactory.IS_VALIDATING, false)
        factory.setProperty(XMLInputFactory.IS_NAMESPACE_AWARE, true)
        factory.setProperty(XMLInputFactory.IS_COALESCING, true)
        factory.setProperty(
            XMLInputFactory.RESOLVER,
            XMLResolver { _, _, _, _ -> throw SecurityException("external resources are not resolved") },
        )
        optional(factory = factory, name = XMLConstants.ACCESS_EXTERNAL_DTD, value = "")
        optional(factory = factory, name = XMLConstants.ACCESS_EXTERNAL_SCHEMA, value = "")
        // JDK limits; not every implementation knows them, our own caps are the ones that count.
        optional(factory = factory, name = "jdk.xml.maxElementDepth", value = maxDepth + 8)
        optional(factory = factory, name = "jdk.xml.entityExpansionLimit", value = 0)
        optional(factory = factory, name = "jdk.xml.totalEntitySizeLimit", value = 0)
        optional(factory = factory, name = "jdk.xml.maxGeneralEntitySizeLimit", value = 0)
        return factory
    }

    private fun optional(
        factory: XMLInputFactory,
        name: String,
        value: Any,
    ) {
        try {
            factory.setProperty(name, value)
        } catch (_: IllegalArgumentException) {
            // property unknown to this implementation
        }
    }
}
