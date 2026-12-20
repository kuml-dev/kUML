package dev.kuml.io.emf

import org.eclipse.emf.common.util.URI
import org.eclipse.emf.ecore.EObject
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl
import org.eclipse.emf.ecore.xmi.XMLResource
import org.eclipse.emf.ecore.xmi.impl.XMIResourceFactoryImpl
import org.eclipse.uml2.uml.NamedElement
import org.eclipse.uml2.uml.UMLPackage
import java.io.File
import org.eclipse.uml2.uml.Model as EmfModel

/**
 * Schreibt ein EMF-Modell als XMI-Datei oder XMI-String.
 *
 * V3.0.17: Initiale Implementierung — Standard-UML2-XMI-Ausgabe.
 */
public class XmiWriter {
    public fun write(
        emfModel: EmfModel,
        outputFile: File,
        xmiIds: Map<EObject, String> = emptyMap(),
        allIds: Boolean = false,
    ) {
        EmfBootstrap.init()
        outputFile.parentFile?.mkdirs()
        val resourceSet = ResourceSetImpl()
        resourceSet.packageRegistry[UMLPackage.eNS_URI] = UMLPackage.eINSTANCE
        resourceSet.resourceFactoryRegistry.extensionToFactoryMap["xmi"] = XMIResourceFactoryImpl()
        // Any other name (`*.uml` is what Papyrus expects) is written as XMI too.
        resourceSet.resourceFactoryRegistry.extensionToFactoryMap["*"] = XMIResourceFactoryImpl()
        val resource = resourceSet.createResource(URI.createFileURI(outputFile.absolutePath))
        resource.contents.add(emfModel)
        if (xmiIds.isNotEmpty() && resource is XMLResource) assignIds(resource = resource, xmiIds = xmiIds)
        if (allIds && resource is XMLResource) assignRemainingIds(resource)
        resource.save(null)
    }

    /**
     * Gives every element that has no `xmi:id` yet one, so that no reference is written as a path.
     * The id is the (decoded) id of the container plus `.` plus the element name; an element without a name
     * uses `<containment feature>[<index>]`. Pre-order traversal guarantees that the container has its id first.
     * Uniqueness is checked on the encoded string; a clash gets a `#n` suffix before encoding.
     */
    private fun assignRemainingIds(resource: XMLResource) {
        val elements = resource.allContents.asSequence().toList()
        val used = HashSet<String>()
        elements.mapNotNullTo(used) { resource.getID(it) }
        for (element in elements) {
            if (resource.getID(element) != null) continue
            val container = element.eContainer()
            val base: String
            val segment: String
            if (container == null) {
                base = ""
                segment = (element as? NamedElement)?.name?.takeIf { it.isNotBlank() } ?: "Model"
            } else {
                base = resource.getID(container)?.let { XmiIdCodec.decode(it) } ?: ""
                val named = (element as? NamedElement)?.name?.takeIf { it.isNotBlank() }
                segment = named ?: containmentSegment(element = element, container = container)
            }
            val raw = if (base.isEmpty()) segment else "$base.$segment"
            var candidate = raw
            var n = 0
            var encoded = XmiIdCodec.encode(candidate)
            while (!used.add(encoded)) {
                candidate = "$raw#${++n}"
                encoded = XmiIdCodec.encode(candidate)
            }
            resource.setID(element, encoded)
        }
    }

    private fun containmentSegment(
        element: EObject,
        container: EObject,
    ): String {
        val feature = element.eContainingFeature()
        val value = container.eGet(feature)
        val index = if (value is List<*>) value.indexOf(element) else 0
        return "${feature.name}[$index]"
    }

    /** Writes the kUML ids as `xmi:id`; a duplicate id gets a `#n` suffix. */
    private fun assignIds(
        resource: XMLResource,
        xmiIds: Map<EObject, String>,
    ) {
        val used = HashSet<String>()
        for ((element, id) in xmiIds) {
            var unique = id
            var n = 0
            while (unique.isBlank() || !used.add(unique)) unique = "${id.ifBlank { "Unnamed" }}#${++n}"
            resource.setID(element, XmiIdCodec.encode(unique))
        }
    }

    /** Für Tests: gibt XMI als String zurück. Schreibt in eine temporäre Datei und liest zurück. */
    public fun writeToString(emfModel: EmfModel): String {
        val tmpFile =
            kotlin.io.path
                .createTempFile("kuml-xmi-writer-", ".xmi")
                .toFile()
        tmpFile.deleteOnExit()
        write(emfModel = emfModel, outputFile = tmpFile)
        return tmpFile.readText(Charsets.UTF_8)
    }
}
