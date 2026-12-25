package dev.kuml.io.svg.bpmn.edge

import dev.kuml.bpmn.model.MessageFlow
import dev.kuml.bpmn.model.SequenceFlow
import dev.kuml.io.svg.EdgeLabelGeometry
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.bpmn.BpmnLayoutRefinement

private const val LABEL_HEIGHT_PX = 14f
private const val LABEL_ASCENT_PX = 11f

/** Position of the label of a BPMN flow; drawing and canvas margins both use it, so they cannot drift apart. */
internal data class BpmnFlowLabel(
    val text: String,
    val x: Float,
    val y: Float,
    val textAnchor: String,
) {
    fun box(): Rect {
        val width = text.length * BpmnLayoutRefinement.LABEL_CHAR_PX
        val left =
            when (textAnchor) {
                "middle" -> x - width / 2f
                "end" -> x - width
                else -> x
            }
        return Rect(origin = Point(x = left, y = y - LABEL_ASCENT_PX), size = Size(width = width, height = LABEL_HEIGHT_PX))
    }
}

/** The label of a sequence flow: its name, else its condition, at the middle of the route. */
internal fun sequenceFlowLabel(
    flow: SequenceFlow,
    route: EdgeRoute,
): BpmnFlowLabel? {
    val text = flow.name?.takeIf { it.isNotBlank() } ?: flow.conditionExpression?.takeIf { it.isNotBlank() } ?: return null
    val anchor = EdgeLabelGeometry.midAnchor(route)
    return BpmnFlowLabel(text = text, x = anchor.x + 4f, y = anchor.y - 4f, textAnchor = "start")
}

/** The label of a message flow: above a horizontal middle segment, to the right of a vertical one. */
internal fun messageFlowLabel(
    flow: MessageFlow,
    route: EdgeRoute,
): BpmnFlowLabel? {
    val text = flow.name?.takeIf { it.isNotBlank() } ?: return null
    val anchor = EdgeLabelGeometry.midAnchor(route)
    return when (anchor.direction) {
        EdgeLabelGeometry.SegmentDirection.Horizontal ->
            BpmnFlowLabel(text = text, x = anchor.x, y = anchor.y - 4f, textAnchor = "middle")
        EdgeLabelGeometry.SegmentDirection.Vertical ->
            BpmnFlowLabel(text = text, x = anchor.x + 10f, y = anchor.y + 4f, textAnchor = "start")
    }
}
