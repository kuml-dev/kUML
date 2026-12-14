package dev.kuml.transform.bpmnuml

import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode

/**
 * Intermediate in-memory representation of a UML Activity diagram produced
 * during BPMN-to-UML transformation.
 *
 * Decouples the mapper ([BpmnToUmlActivityMapper]) from the script renderer
 * ([UmlActivityScriptRenderer]) and makes round-trip tests possible on a
 * typed structure rather than on emitted text.
 *
 * @property name Human-readable diagram name (derived from [dev.kuml.bpmn.model.BpmnProcess.name]).
 * @property nodes All activity nodes in declaration order.
 * @property edges All activity edges in declaration order.
 * @property activities Activity frames in preorder (UML-0081). BPMN→UML creates one frame for a process with data
 *   (UML-0088) or with lanes (UML-0092); without frames the script renderer keeps its frame-less output byte for byte.
 * @property warnings UML-0092: mapping warnings, written as script comments.
 * @property boundaryWarnings UML-0090: one line per BPMN boundary event, whose attachment the activity cannot express;
 *   written as script comments.
 */
internal data class UmlActivityModel(
    val name: String,
    val nodes: List<UmlActivityNode>,
    val edges: List<UmlActivityEdge>,
    val activities: List<UmlActivity> = emptyList(),
    val warnings: List<String> = emptyList(),
    val boundaryWarnings: List<String> = emptyList(),
)
