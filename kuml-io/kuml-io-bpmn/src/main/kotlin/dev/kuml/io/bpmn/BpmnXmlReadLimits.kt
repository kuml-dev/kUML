package dev.kuml.io.bpmn

/** Limits for reading a (possibly hostile) BPMN document. Tests set small values. */
internal data class BpmnXmlReadLimits(
    val maxBytes: Long = 16L * 1024 * 1024,
    val maxDepth: Int = 128,
    /** All elements of the document, diagram interchange included. */
    val maxElements: Int = 100_000,
    val maxAttributesPerElement: Int = 256,
    /** Element and attribute names, and the value of a `name` attribute. */
    val maxNameLength: Int = 4096,
    /** `id` and reference attributes. */
    val maxIdLength: Int = 1024,
    /** Character data directly inside one element, and other attribute values. */
    val maxTextLength: Int = 65_536,
    val maxWarnings: Int = 100,
)
