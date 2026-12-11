package dev.kuml.io.emf

import dev.kuml.core.model.KumlModel
import java.io.File

/**
 * Öffentliche Fassade für KumlModel → XMI.
 *
 * Wird von der CLI via Reflection geladen.
 *
 * Aufruf-Kette:
 *   KumlModel → [UmlToEmfConverter] → EmfModel → [XmiWriter] → XMI-Datei
 *
 * V3.0.17: Initiale Implementierung.
 */
public class XmiExporter {
    private val converter = UmlToEmfConverter()
    private val writer = XmiWriter()

    /** What the last [export] could not write (elements without an XMI counterpart, unresolvable references). */
    public val warnings: List<String> get() = converter.warnings

    public fun export(
        model: KumlModel,
        outputFile: File,
    ) {
        val emfModel = converter.convert(model)
        writer.write(emfModel = emfModel, outputFile = outputFile, xmiIds = converter.xmiIds)
    }

    /**
     * Like [export], but with [allIds] = `true` every element gets an `xmi:id` derived from the element ids
     * (names, with an index fallback), so no reference is written as an EMF path. Stable for the same input;
     * ids can change when elements are reordered.
     */
    public fun export(
        model: KumlModel,
        outputFile: File,
        allIds: Boolean,
    ) {
        val emfModel = converter.convert(model)
        writer.write(emfModel = emfModel, outputFile = outputFile, xmiIds = converter.xmiIds, allIds = allIds)
    }
}
