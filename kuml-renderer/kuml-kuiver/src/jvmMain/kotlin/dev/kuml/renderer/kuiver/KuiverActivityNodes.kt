package dev.kuml.renderer.kuiver

import androidx.compose.ui.geometry.Offset
import dev.kuml.core.model.KumlElement
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.activityEdgeLabel
import dev.kuml.uml.associationLinkLabel
import dev.kuml.uml.displayName
import dev.kuml.uml.structuralFeatureLabel

/**
 * Plain-Kotlin helpers for the activity nodes and edges of the Kuiver renderer (UML-0087). Everything here is free of
 * Compose composition so it can be tested without a UI test: the shape per node kind, the pin positions, the
 * accessibility texts and the edge style. The constants equal the SVG renderer's, so the Compose drawing and the SVG
 * agree.
 */
internal object KuiverActivityNodes {
    /** The shape a node kind is drawn with. */
    internal enum class Shape {
        ACTION,
        CALL_BEHAVIOR,
        OBJECT,
        INITIAL,
        ACTIVITY_FINAL,
        FLOW_FINAL,
        DIAMOND,
        BAR,

        /** Wave 79: convex pentagon. */
        SEND_SIGNAL,

        /** Wave 79: rectangle with a notch on the left. */
        ACCEPT_EVENT,

        /** Wave 79: hourglass with the label below. */
        ACCEPT_TIME_EVENT,

        /** Wave D1: object node with the stereotype line `«datastore»`. */
        DATA_STORE,

        /** Wave D3: rounded rectangle with a keyword line (create, destroy, readSelf, value, raise, broadcast). */
        SIMPLE_ACTION,

        /** Wave D4: rounded rectangle with a keyword line (readVariable, addVariableValue, removeVariableValue, clearVariable). */
        VARIABLE_ACTION,

        /** Wave D5: rounded rectangle with a keyword line (readFeature, clearFeature, addFeatureValue, removeFeatureValue). */
        STRUCTURAL_FEATURE_ACTION,

        /** Wave D6: rounded rectangle with a keyword line (readLink, createLink, destroyLink, clearAssociation). */
        LINK_ACTION,
    }

    /** Radius of the initial node disc. */
    internal const val INITIAL_R: Float = 10f

    /** Outer ring radius of the activity final node. */
    internal const val FINAL_RING_R: Float = 12f

    /** Core disc radius of the activity final node. */
    internal const val FINAL_CORE_R: Float = 6f

    /** Ring radius of the flow final node. */
    internal const val FLOW_FINAL_R: Float = 10f

    /** Half length of each diagonal of the flow final cross. */
    internal const val FLOW_FINAL_X: Float = 6f

    /** Thickness of a fork or join bar. */
    internal const val BAR_THICKNESS: Float = 8f

    /** Corner radius of an action. */
    internal const val ACTION_CORNER: Float = 12f

    /** Gap between a pin square and its label (same as the SVG renderer). */
    internal const val PIN_LABEL_GAP: Float = 4f

    /** Room taken by the exception triangle next to an output pin (same as the SVG renderer). */
    internal const val PIN_EXCEPTION_ROOM: Float = 12f

    /** Half width of the exception triangle. */
    internal const val EXCEPTION_TRIANGLE_HALF: Float = 3f

    /** Upper bound of pins listed in a description (equals [UmlPin.MAX_PER_ACTION]). */
    private const val MAX_DESCRIBED_PINS: Int = UmlPin.MAX_PER_ACTION

    /** The shape of [kind]; `null` for [UmlActivityNodeKind.ACTIVITY_PARAMETER], which has its own composable. */
    internal fun shapeOf(kind: UmlActivityNodeKind): Shape? =
        when (kind) {
            UmlActivityNodeKind.ACTION,
            // Wave D7: a conditional, loop or sequence node without a frame is drawn as an action.
            UmlActivityNodeKind.CONDITIONAL_NODE,
            UmlActivityNodeKind.LOOP_NODE,
            UmlActivityNodeKind.SEQUENCE_NODE,
            -> Shape.ACTION
            UmlActivityNodeKind.CALL_BEHAVIOR -> Shape.CALL_BEHAVIOR
            UmlActivityNodeKind.OBJECT -> Shape.OBJECT
            UmlActivityNodeKind.INITIAL -> Shape.INITIAL
            UmlActivityNodeKind.ACTIVITY_FINAL -> Shape.ACTIVITY_FINAL
            UmlActivityNodeKind.FLOW_FINAL -> Shape.FLOW_FINAL
            UmlActivityNodeKind.DECISION, UmlActivityNodeKind.MERGE -> Shape.DIAMOND
            UmlActivityNodeKind.FORK, UmlActivityNodeKind.JOIN -> Shape.BAR
            UmlActivityNodeKind.ACTIVITY_PARAMETER -> null
            UmlActivityNodeKind.SEND_SIGNAL -> Shape.SEND_SIGNAL
            UmlActivityNodeKind.ACCEPT_EVENT -> Shape.ACCEPT_EVENT
            UmlActivityNodeKind.ACCEPT_TIME_EVENT -> Shape.ACCEPT_TIME_EVENT
            UmlActivityNodeKind.DATA_STORE -> Shape.DATA_STORE
            UmlActivityNodeKind.CREATE_OBJECT,
            UmlActivityNodeKind.DESTROY_OBJECT,
            UmlActivityNodeKind.READ_SELF,
            UmlActivityNodeKind.VALUE_SPECIFICATION,
            UmlActivityNodeKind.RAISE_EXCEPTION,
            UmlActivityNodeKind.BROADCAST_SIGNAL,
            -> Shape.SIMPLE_ACTION
            UmlActivityNodeKind.READ_VARIABLE,
            UmlActivityNodeKind.ADD_VARIABLE_VALUE,
            UmlActivityNodeKind.REMOVE_VARIABLE_VALUE,
            UmlActivityNodeKind.CLEAR_VARIABLE,
            -> Shape.VARIABLE_ACTION
            UmlActivityNodeKind.READ_STRUCTURAL_FEATURE,
            UmlActivityNodeKind.CLEAR_STRUCTURAL_FEATURE,
            UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE,
            UmlActivityNodeKind.REMOVE_STRUCTURAL_FEATURE_VALUE,
            -> Shape.STRUCTURAL_FEATURE_ACTION
            UmlActivityNodeKind.READ_LINK,
            UmlActivityNodeKind.CREATE_LINK,
            UmlActivityNodeKind.DESTROY_LINK,
            UmlActivityNodeKind.CLEAR_ASSOCIATION,
            -> Shape.LINK_ACTION
        }

    /** `true` if [element] is not drawn by one of the activity node composables, that is, would show the placeholder. */
    internal fun isFallback(element: KumlElement): Boolean = !(element is UmlActivityNode && shapeOf(element.kind) != null)

    /** A pin with its centre in the box-local coordinates of the node. */
    internal data class PlacedPin(
        val pin: UmlPin,
        val centre: Offset,
        val isInput: Boolean,
    )

    /**
     * The box-local pin centres on a [w] x [h] action, as the SVG renderer computes them (`UmlPinLayout`/`PinGeometry`,
     * `internal` in `kuml-io-svg`, so the formula is repeated here and locked by a test): input pins on the left,
     * output pins on the right, each side spread along the height between [UmlPin.EDGE_PAD] and the far end minus the
     * pad; a single pin sits in the middle. At most [UmlPin.MAX_PER_ACTION] pins are placed. A box that is not finite
     * or not positive has no pins. [bottomReserve] is a strip at the bottom that the pins avoid (call behavior action,
     * UML-0089); the pins are spread over the height without it.
     */
    internal fun pinCentres(
        pins: List<UmlPin>,
        w: Float,
        h: Float,
        bottomReserve: Float = 0f,
    ): List<PlacedPin> {
        val ph = h - bottomReserve
        if (!w.isFinite() || !ph.isFinite() || w <= 0f || ph <= 0f) return emptyList()
        val capped = pins.take(UmlPin.MAX_PER_ACTION)
        val out = ArrayList<PlacedPin>(capped.size)
        for (direction in UmlPinDirection.entries) {
            val onSide = capped.filter { it.direction == direction }
            val count = onSide.size
            if (count == 0) continue
            val isInput = direction == UmlPinDirection.IN
            val usable = ph - 2f * UmlPin.EDGE_PAD
            val step = if (count <= 1) 0f else usable / (count - 1)
            onSide.forEachIndexed { i, pin ->
                val along = if (count == 1) ph / 2f else UmlPin.EDGE_PAD + step * i
                out += PlacedPin(pin = pin, centre = Offset(x = if (isInput) 0f else w, y = along), isInput = isInput)
            }
        }
        return out
    }

    /** Wave D7: the flags of a conditional or loop node, for the accessibility text. */
    private fun controlFlags(node: UmlActivityNode): String =
        when (node.kind) {
            UmlActivityNodeKind.CONDITIONAL_NODE ->
                listOfNotNull("assured".takeIf { node.isAssured }, "determinate".takeIf { node.isDeterminate })
                    .let { if (it.isEmpty()) "" else ", " + it.joinToString(", ") }
            UmlActivityNodeKind.LOOP_NODE -> if (node.isTestedFirst) ", tested first" else ", tested last"
            else -> ""
        }

    /** The accessibility text of an activity node (never for an activity parameter node, see [KuiverActivityFrames]). */
    internal fun description(
        node: UmlActivityNode,
        activitiesById: Map<String, UmlActivity> = emptyMap(),
    ): String {
        val name = node.displayName(activitiesById).trim()
        val phrase =
            when (node.kind) {
                UmlActivityNodeKind.ACTION -> named(prefix = "action", name = name)
                UmlActivityNodeKind.CONDITIONAL_NODE -> named(prefix = "conditional node", name = name) + controlFlags(node)
                UmlActivityNodeKind.LOOP_NODE -> named(prefix = "loop node", name = name) + controlFlags(node)
                UmlActivityNodeKind.SEQUENCE_NODE -> named(prefix = "sequence node", name = name) + controlFlags(node)
                UmlActivityNodeKind.CALL_BEHAVIOR -> named(prefix = "call behavior action", name = name) + calling(node)
                UmlActivityNodeKind.OBJECT -> named(prefix = "object node", name = name)
                UmlActivityNodeKind.INITIAL -> "initial node"
                UmlActivityNodeKind.ACTIVITY_FINAL -> "activity final node"
                UmlActivityNodeKind.FLOW_FINAL -> "flow final node"
                UmlActivityNodeKind.DECISION -> named(prefix = "decision node", name = name)
                UmlActivityNodeKind.MERGE -> "merge node"
                UmlActivityNodeKind.FORK -> "fork node"
                UmlActivityNodeKind.JOIN -> "join node"
                UmlActivityNodeKind.ACTIVITY_PARAMETER -> named(prefix = "activity parameter node", name = name)
                UmlActivityNodeKind.SEND_SIGNAL -> named(prefix = "send signal action", name = name) + signal(node)
                UmlActivityNodeKind.ACCEPT_EVENT -> named(prefix = "accept event action", name = name) + signal(node)
                UmlActivityNodeKind.ACCEPT_TIME_EVENT -> named(prefix = "accept time event action", name = name) + time(node)
                UmlActivityNodeKind.DATA_STORE -> named(prefix = "data store node", name = name)
                UmlActivityNodeKind.CREATE_OBJECT -> named(prefix = "create object action", name = name)
                UmlActivityNodeKind.DESTROY_OBJECT -> named(prefix = "destroy object action", name = name)
                UmlActivityNodeKind.READ_SELF -> named(prefix = "read self action", name = name)
                UmlActivityNodeKind.VALUE_SPECIFICATION -> named(prefix = "value specification action", name = name)
                UmlActivityNodeKind.RAISE_EXCEPTION -> named(prefix = "raise exception action", name = name)
                UmlActivityNodeKind.BROADCAST_SIGNAL -> named(prefix = "broadcast signal action", name = name)
                UmlActivityNodeKind.READ_VARIABLE -> named(prefix = "read variable action", name = name) + variable(node)
                UmlActivityNodeKind.ADD_VARIABLE_VALUE -> named(prefix = "add variable value action", name = name) + variable(node)
                UmlActivityNodeKind.REMOVE_VARIABLE_VALUE -> named(prefix = "remove variable value action", name = name) + variable(node)
                UmlActivityNodeKind.CLEAR_VARIABLE -> named(prefix = "clear variable action", name = name) + variable(node)
                UmlActivityNodeKind.READ_STRUCTURAL_FEATURE -> named(prefix = "read structural feature action", name = name) + feature(node)
                UmlActivityNodeKind.CLEAR_STRUCTURAL_FEATURE ->
                    named(prefix = "clear structural feature action", name = name) +
                        feature(node)
                UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE ->
                    named(prefix = "add structural feature value action", name = name) + feature(node)
                UmlActivityNodeKind.REMOVE_STRUCTURAL_FEATURE_VALUE ->
                    named(prefix = "remove structural feature value action", name = name) + feature(node)
                UmlActivityNodeKind.READ_LINK -> named(prefix = "read link action", name = name) + association(node)
                UmlActivityNodeKind.CREATE_LINK -> named(prefix = "create link action", name = name) + association(node)
                UmlActivityNodeKind.DESTROY_LINK -> named(prefix = "destroy link action", name = name) + association(node)
                UmlActivityNodeKind.CLEAR_ASSOCIATION -> named(prefix = "clear association action", name = name) + association(node)
            }
        return buildString {
            append(phrase)
            if (node.stereotypes.isNotEmpty()) append(" «").append(node.stereotypes.joinToString(", ")).append('»')
            val capped = node.pins.take(MAX_DESCRIBED_PINS)
            val inputs = capped.filter { it.direction == UmlPinDirection.IN }.map { it.displayLabel() }
            val outputs = capped.filter { it.direction == UmlPinDirection.OUT }.map { it.displayLabel() }
            if (inputs.isNotEmpty()) append("; input pins: ").append(inputs.joinToString(", "))
            if (outputs.isNotEmpty()) append("; output pins: ").append(outputs.joinToString(", "))
        }
    }

    /** ` calling <id>` for a call behavior action with a called activity, the ID shortened. */
    private fun calling(node: UmlActivityNode): String =
        node.calledActivityId
            ?.takeIf { it.isNotBlank() }
            ?.let { " calling " + if (it.length > MAX_CALLED_ID_CHARS) it.take(MAX_CALLED_ID_CHARS - 1) + "…" else it }
            .orEmpty()

    /** Wave 79: the signal of a send signal or accept event action, when the node has its own name. */
    private fun signal(node: UmlActivityNode): String =
        node.signalName
            ?.takeIf { it.isNotBlank() && node.name.isNotBlank() && it != node.name }
            ?.let { " for signal " + shorten(it) }
            .orEmpty()

    /** Wave 79: the time expression of an accept time event action, when the node has its own name. */
    private fun time(node: UmlActivityNode): String =
        node.timeExpression
            ?.takeIf { it.isNotBlank() && node.name.isNotBlank() && it != node.name }
            ?.let { " at " + shorten(it) }
            .orEmpty()

    /** Wave D4: the variable of a variable action (the name after the last `.var.` of its ID), for the description. */
    private fun variable(node: UmlActivityNode): String =
        node.variableId
            ?.substringAfterLast(".var.")
            ?.takeIf { it.isNotBlank() }
            ?.let { " for variable " + shorten(it) }
            .orEmpty()

    /** Wave D5: the feature of a structural feature action, `for feature Class::feature`, for the description. */
    private fun feature(node: UmlActivityNode): String = " for feature " + shorten(node.structuralFeatureLabel())

    /** Wave D6: the association of an association action, `for association Name`, for the description. */
    private fun association(node: UmlActivityNode): String = " for association " + shorten(node.associationLinkLabel())

    private fun shorten(text: String): String = if (text.length > MAX_CALLED_ID_CHARS) text.take(MAX_CALLED_ID_CHARS - 1) + "…" else text

    /** Longest called activity ID in a description. */
    private const val MAX_CALLED_ID_CHARS: Int = 64

    private fun named(
        prefix: String,
        name: String,
    ): String = if (name.isEmpty()) prefix else "$prefix $name"

    /** How an activity edge is drawn. */
    internal data class ActivityEdgeStyle(
        val dashed: Boolean,
        /** Guard and weight text, `[guard]`, `{weight = n}` or both (UML-0091); only the guard is shortened. */
        val labelText: String?,
    )

    /** Control flow is solid, object flow dashed; a non-blank guard is shown as `[guard]`, the weight as `{weight = n}`. */
    internal fun edgeStyle(edge: UmlActivityEdge): ActivityEdgeStyle =
        ActivityEdgeStyle(
            dashed = edge.isObjectFlow,
            labelText =
                activityEdgeLabel(guard = edge.guard, weight = edge.weight, shorten = ::shortenGuard, skipBlankGuard = true),
        )

    /** Longest guard text drawn; longer guards end in an ellipsis. */
    internal const val MAX_GUARD_CHARS: Int = 64

    /** the bracketed guard shortened to [MAX_GUARD_CHARS] characters. */
    internal fun shortenGuard(text: String): String = if (text.length > MAX_GUARD_CHARS) text.take(MAX_GUARD_CHARS - 1) + "…" else text
}
