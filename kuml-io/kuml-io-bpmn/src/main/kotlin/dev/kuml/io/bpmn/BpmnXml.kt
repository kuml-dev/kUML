package dev.kuml.io.bpmn

import dev.kuml.bpmn.model.BpmnModel
import java.io.InputStream

/**
 * Convenience entry-point for BPMN 2.0 XML import and export.
 *
 * Delegates to [BpmnXmlExporter] and [BpmnXmlImporter].
 *
 * V3.1.7 — BPMN 2.0 XML Import/Export
 */
public object BpmnXml {
    /** Serializes [model] to a BPMN 2.0 XML string. */
    public fun export(model: BpmnModel): String = BpmnXmlExporter().export(model)

    /** Parses a BPMN 2.0 XML string and returns a [BpmnModel]. */
    public fun import(xml: String): BpmnModel = BpmnXmlImporter().import(xml)

    /** Parses a BPMN 2.0 XML [InputStream] and returns a [BpmnModel]. */
    public fun import(stream: InputStream): BpmnModel = BpmnXmlImporter().import(stream)

    /** Parses a BPMN 2.0 XML [InputStream] and reports what of it is not in the model. */
    public fun importWithWarnings(stream: InputStream): BpmnXmlImportResult = BpmnXmlImporter().importWithWarnings(stream)

    /** Serializes [model] and reports what of it is not in the XML. */
    public fun exportWithWarnings(model: BpmnModel): BpmnXmlExportResult = BpmnXmlExporter().exportWithWarnings(model)
}

/** Namespace of the kUML extension attributes (`kuml:kind` on a text annotation); declared only where used. */
internal const val KUML_NS: String = "https://kuml.dev/schema/bpmn/1"

/** Upper bound for dataInput/dataOutput and task data associations read per process (DoS guard). */
internal const val MAX_IO_ENTRIES: Int = 1000
