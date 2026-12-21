package dev.kuml.io.xmi.reader

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.io.xmi.OmgXmi
import dev.kuml.io.xmi.Warnings
import io.github.oshai.kotlinlogging.KotlinLogging
import java.io.InputStream

private val logger = KotlinLogging.logger {}

/**
 * Reads OMG XMI 2.5.1 with the UML 2.5.1 namespace (the dialect [dev.kuml.io.xmi.OmgXmiExporter] writes) into a kUML model.
 *
 * Covers packages, classifiers, attributes, operations, associations, generalizations, realizations, dependencies,
 * comments, constraints, profiles, stereotype applications and state machines. Everything else is named in [OmgXmiImportResult.warnings].
 * The input is treated as hostile: no DOCTYPE, no external reference is ever followed, no file or network access, and every
 * size is capped by [OmgXmiReadLimits]. Interoperability with other tools was not tested.
 */
public class OmgXmiImporter(
    private val limits: OmgXmiReadLimits = OmgXmiReadLimits(),
) {
    /**
     * @throws OmgXmiImportException for hostile, malformed or non-UML-2.5.1 input. Never opens files or URLs.
     */
    public fun import(input: InputStream): OmgXmiImportResult {
        val root = OmgXmlReader.read(input = input, limits = limits)
        val warnings = Warnings(max = limits.maxWarnings, scopeLabel = "OMG XMI import (${OmgXmi.IMPORT_SCOPE_TEXT})")
        val modelElement = findModel(root = root, warnings = warnings)
        val index = OmgImportIndex(limits = limits, warnings = warnings)
        index.build(root = root, applicationParent = if (modelElement === root) null else root)
        val profiles = OmgImportProfiles(index = index, warnings = warnings)
        val builder = OmgImportModelBuilder(limits = limits, warnings = warnings, index = index, profiles = profiles)
        val name = modelElement.attr(localName = "name").orEmpty()
        val elements = builder.build(modelElement)
        val model =
            KumlModel(
                root = KumlDiagram(name = name, type = DiagramType.CLASS, elements = elements),
                language = ModelingLanguage.UML,
                level = ModelLevel.PIM,
                name = name,
            )
        val result = OmgXmiImportResult(model = model, warnings = warnings.result())
        logger.debug { "OMG XMI import: ${elements.size} element(s), ${result.warnings.size} warning(s)" }
        return result
    }

    public companion object {
        /** What the import covers, in the words of the warning summary, the CLI help and the handbook. */
        public const val IMPORT_SCOPE: String = OmgXmi.IMPORT_SCOPE_TEXT

        private const val UML_NS_PREFIX = "http://www.omg.org/spec/UML/"
    }

    private fun findModel(
        root: XElement,
        warnings: Warnings,
    ): XElement {
        if (root.nsUri.startsWith(XElement.XMI_NS_PREFIX) && root.localName == "XMI") {
            if (root.nsUri != OmgXmi.XMI_NS) warnings.warn("XMI namespace '${warnings.safe(root.nsUri)}' is read like ${OmgXmi.XMI_NS}")
            val models = root.children.filter { it.localName == "Model" && it.nsUri.startsWith(UML_NS_PREFIX) }
            val first = models.firstOrNull() ?: throw OmgXmiImportException(message = "the document contains no uml:Model element")
            requireUml251(first)
            if (models.size >
                1
            ) {
                warnings.warn("${models.size - 1} further uml:Model element(s) are not read; only the first one is imported")
            }
            return first
        }
        if (root.localName == "Model" && root.nsUri.startsWith(UML_NS_PREFIX)) {
            requireUml251(root)
            return root
        }
        throw OmgXmiImportException(message = "the root element is neither xmi:XMI nor uml:Model")
    }

    private fun requireUml251(model: XElement) {
        if (model.nsUri != OmgXmi.UML_NS) {
            throw OmgXmiImportException(message = "only UML 2.5.1 (${OmgXmi.UML_NS}) is read in this version")
        }
    }
}

/** The imported model and what could not be read. */
public data class OmgXmiImportResult(
    val model: KumlModel,
    val warnings: List<String>,
)

/** The input is hostile, malformed or not UML 2.5.1 XMI. The message never repeats input text beyond a line number. */
public class OmgXmiImportException(
    message: String,
    cause: Throwable? = null,
) : IllegalArgumentException(message, cause)
