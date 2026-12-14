package dev.kuml.io.emf

import io.github.oshai.kotlinlogging.KotlinLogging
import org.eclipse.emf.common.util.URI
import org.eclipse.emf.ecore.resource.Resource
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl
import org.eclipse.emf.ecore.xmi.IllegalValueException
import org.eclipse.emf.ecore.xmi.impl.XMIResourceFactoryImpl
import org.eclipse.uml2.uml.UMLPackage
import java.io.File
import java.io.IOException
import org.eclipse.uml2.uml.Model as EmfModel

/**
 * Liest XMI-Dateien und gibt ein EMF-Modell zurück.
 *
 * Unterstützt sowohl Datei-Pfade als auch Strings (für Tests).
 * Tool-spezifische Quirks (EA EAStub, Papyrus notation:) werden
 * via [XmiToolFilter] vor der Konvertierung bereinigt.
 *
 * V3.0.17: Initiale Implementierung — EA, Papyrus, Standard-UML2-XMI.
 */
public class XmiReader {
    private val logger = KotlinLogging.logger {}

    public fun read(file: File): EmfModel {
        EmfBootstrap.init()
        val resourceSet = ResourceSetImpl()
        resourceSet.packageRegistry[UMLPackage.eNS_URI] = UMLPackage.eINSTANCE
        resourceSet.resourceFactoryRegistry.extensionToFactoryMap["xmi"] = XMIResourceFactoryImpl()
        resourceSet.resourceFactoryRegistry.extensionToFactoryMap["uml"] = XMIResourceFactoryImpl()
        resourceSet.resourceFactoryRegistry.extensionToFactoryMap["*"] = XMIResourceFactoryImpl()
        // XXE hardening: create the resource without eager load, then load with a
        // secured SAX parser (no DOCTYPE, no external entities). Using the
        // getResource(uri, true) overload would load with default options.
        val resource = resourceSet.createResource(URI.createFileURI(file.absolutePath))
        try {
            resource.load(EmfXmlSecurity.secureLoadOptions())
        } catch (e: IOException) {
            // UML 2.5.1 16.12: an unknown `ExpansionRegion.mode` literal must not reject the whole file. EMF has read
            // everything else and leaves the default (iterative); every other load error is rethrown unchanged.
            val errors = resource.errors.toList()
            if (errors.isEmpty() || !errors.all { isUnknownExpansionMode(it) }) throw e
            logger.warn { "${errors.size} expansion region(s) with an unknown mode were read as iterative" }
        }
        return resource.contents.filterIsInstance<EmfModel>().firstOrNull()
            ?: error("No UML Model found in XMI: ${file.name}")
    }

    private fun isUnknownExpansionMode(diagnostic: Resource.Diagnostic): Boolean =
        diagnostic is IllegalValueException && diagnostic.feature === UMLPackage.Literals.EXPANSION_REGION__MODE

    /** Für Tests: liest XMI aus einem String (keine Datei nötig). */
    public fun readFromString(xmi: String): EmfModel {
        val tmpFile =
            kotlin.io.path.createTempFile("kuml-xmi-", ".xmi").toFile().also {
                it.writeText(xmi)
                it.deleteOnExit()
            }
        return read(tmpFile)
    }
}
