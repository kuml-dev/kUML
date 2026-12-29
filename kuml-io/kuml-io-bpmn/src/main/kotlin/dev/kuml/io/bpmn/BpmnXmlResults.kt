package dev.kuml.io.bpmn

import dev.kuml.bpmn.model.BpmnModel

/** A parsed BPMN document and what of it could not be represented. */
public data class BpmnXmlImportResult(
    val model: BpmnModel,
    val warnings: List<String>,
)

/** A written BPMN document and what of the model is not in it. */
public data class BpmnXmlExportResult(
    val xml: String,
    val warnings: List<String>,
)

/**
 * A document that cannot be imported: not well-formed, hostile, over a limit or not BPMN 2.0.
 * The message holds no raw parser text; at most a line number and cleaned ids.
 */
public class BpmnXmlImportException(
    message: String,
    cause: Throwable? = null,
) : IllegalArgumentException(message, cause)
