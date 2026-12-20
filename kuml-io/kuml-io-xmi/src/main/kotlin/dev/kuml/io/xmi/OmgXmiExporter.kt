package dev.kuml.io.xmi

import dev.kuml.core.model.KumlModel
import io.github.oshai.kotlinlogging.KotlinLogging

private val logger = KotlinLogging.logger {}

/**
 * Writes the static structure and the instances of a UML model as OMG XMI 2.5.1 with the UML 2.5.1 namespaces (finding UML-0086),
 * or, for [OmgXmiTarget.PAPYRUS], in the form Eclipse UML2 reads.
 *
 * Export only. The output is not validated against an XSD, and interoperability with other tools was not tested.
 * Every element gets `xmi:type` and `xmi:id`; references inside the document are `xmi:idref` child elements.
 * Elements outside the static structure and the instances are left out and named in [OmgXmiResult.warnings].
 *
 * @param maxWarnings upper bound for the number of detail warnings.
 * @param target the reader the XML is written for.
 */
public class OmgXmiExporter(
    private val maxWarnings: Int = 100,
    private val target: OmgXmiTarget = OmgXmiTarget.OMG,
) {
    /**
     * @throws OmgXmiUnsupportedModelException if the model has elements but none of them can be written,
     *   or if packages are nested deeper than 256 levels.
     */
    public fun export(model: KumlModel): OmgXmiResult {
        val warnings = Warnings(max = maxWarnings)
        val document = OmgModelBuilder(warnings).build(model)
        if (target == OmgXmiTarget.PAPYRUS) PapyrusFlavor.apply(document.model)
        XmiIdAssigner.assign(listOf(document.model) + document.applications)
        val umlNamespace = if (target == OmgXmiTarget.PAPYRUS) PapyrusFlavor.UML_NS else OmgXmi.UML_NS
        val xml = XmlEmitter.emit(document = document, umlNamespace = umlNamespace)
        val result = OmgXmiResult(xml = xml, warnings = warnings.result())
        logger.debug { "OMG XMI export: ${result.xml.length} characters, ${result.warnings.size} warning(s)" }
        return result
    }
}

/** The reader an [OmgXmiExporter] writes for. */
public enum class OmgXmiTarget {
    /** OMG XMI 2.5.1 with the UML 2.5.1 namespaces. */
    OMG,

    /** The same content with the namespaces and containment of Eclipse UML2 5.x, for Papyrus. */
    PAPYRUS,
}

/** What the builder hands over: the model, the stereotype applications (siblings of the model) and their namespaces. */
internal class OmgDocument(
    val model: XNode,
    val applications: List<XNode>,
    /** Prefix and namespace URI, in profile order. */
    val namespaces: List<Pair<String, String>>,
)

/** The XML document (to be written as UTF-8) and what could not be written. */
public data class OmgXmiResult(
    val xml: String,
    val warnings: List<String>,
)

/** Nothing of the model can be written. [unsupported] maps element type names to their number. */
public class OmgXmiUnsupportedModelException(
    message: String,
    public val unsupported: Map<String, Int>,
) : IllegalArgumentException(message)
