package dev.kuml.uml.constraint

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.ParameterEffectKind
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlExpansionNode
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.expansionNode
import dev.kuml.uml.isAssociationAction
import dev.kuml.uml.isExpansionRegion
import dev.kuml.uml.isSimpleAction
import dev.kuml.uml.isStructuralFeatureAction
import dev.kuml.uml.isStructuredControlKind
import dev.kuml.uml.isVariableAction

/**
 * Checks for the pins of activity actions (UML-0074). Codes: `KUML-UML-E030` (a pin on a node that is no action),
 * `E031` (an input pin is an exception), `E032` (the effect does not fit the direction: `CREATE` on an input pin,
 * `DELETE` on an output pin), `E033` (a pin name is empty or repeated for one action and direction), `E034` (a pin ID
 * is repeated), `E035` (a pin is both a stream and an exception, as for parameters in `E006`), `E036` (an action has
 * more than [UmlPin.MAX_PER_ACTION] pins). UML-0075 adds `E037` (an edge names a pin its end node does not have) and
 * `E038` (an edge starts at an input pin or ends at an output pin). UML-0076 adds `E039`-`E043` for activity parameters,
 * see [ActivityParameterChecks]. Wave F2 adds `E105` (a pin multiplicity is malformed or an inverted range such as
 * `5..2`). Messages name IDs only; names are shortened.
 */
public object ActivityPinChecks {
    public const val PIN_ON_NON_ACTION: String = "KUML-UML-E030"
    public const val PIN_INPUT_EXCEPTION: String = "KUML-UML-E031"
    public const val PIN_EFFECT_DIRECTION: String = "KUML-UML-E032"
    public const val PIN_NAME_INVALID: String = "KUML-UML-E033"
    public const val PIN_DUPLICATE_ID: String = "KUML-UML-E034"
    public const val PIN_STREAM_AND_EXCEPTION: String = "KUML-UML-E035"
    public const val PIN_TOO_MANY: String = "KUML-UML-E036"
    public const val PIN_EDGE_UNKNOWN: String = "KUML-UML-E037"
    public const val PIN_EDGE_DIRECTION: String = "KUML-UML-E038"

    /** `KUML-UML-E105`: the multiplicity text of a pin is malformed or an inverted range such as `5..2` (wave F2). */
    public const val PIN_MULTIPLICITY_INVALID: String = "KUML-UML-E105"

    private const val MAX_NAME = 80
    private const val MAX_LISTED = 10

    /** `true` for the node kinds that may carry pins: actions of every wave and structured control nodes (E030). */
    public fun canCarryPins(kind: UmlActivityNodeKind): Boolean =
        kind == UmlActivityNodeKind.ACTION ||
            kind == UmlActivityNodeKind.CALL_BEHAVIOR ||
            kind.isSimpleAction ||
            kind.isVariableAction ||
            kind.isStructuralFeatureAction ||
            kind.isAssociationAction ||
            kind.isStructuredControlKind

    public fun check(elements: List<KumlElement>): List<UmlReferenceFinding> {
        val flat = UmlModelWalk.flatten(elements)
        val allNodes = flat.filterIsInstance<UmlActivityNode>()
        val nodes = allNodes.filter { it.pins.isNotEmpty() }
        val pinEdges = flat.filterIsInstance<UmlActivityEdge>().filter { it.sourcePinId != null || it.targetPinId != null }
        if (nodes.isEmpty() && pinEdges.isEmpty()) return emptyList()
        val buckets = linkedMapOf<String, MutableList<UmlReferenceFinding>>()

        fun add(
            code: String,
            subject: String,
            message: String,
        ) {
            buckets.getOrPut(code) { mutableListOf() } +=
                UmlReferenceFinding(code = code, subjectId = subject, message = message, isError = true)
        }
        val seenIds = mutableSetOf<String>()
        for (node in nodes) {
            val nodeId = node.id.take(MAX_NAME)
            if (!canCarryPins(node.kind)) {
                add(
                    PIN_ON_NON_ACTION,
                    node.id,
                    "Node '$nodeId' of kind ${node.kind} has pins; only actions and call behavior actions carry pins.",
                )
            }
            if (node.pins.size > UmlPin.MAX_PER_ACTION) {
                add(PIN_TOO_MANY, node.id, "Node '$nodeId' has ${node.pins.size} pins; at most ${UmlPin.MAX_PER_ACTION} are allowed.")
            }
            val names = mutableSetOf<Pair<UmlPinDirection, String>>()
            for (pin in node.pins) {
                val pinId = pin.id.take(MAX_NAME)
                if (!seenIds.add(pin.id)) add(PIN_DUPLICATE_ID, pin.id, "Pin ID '$pinId' is used more than once.")
                if (pin.name.isBlank() || !names.add(pin.direction to pin.name)) {
                    add(PIN_NAME_INVALID, pin.id, "Pin '$pinId' of node '$nodeId' has an empty or repeated name.")
                }
                if (pin.isException && pin.direction == UmlPinDirection.IN) {
                    add(PIN_INPUT_EXCEPTION, pin.id, "Input pin '$pinId' of node '$nodeId' is an exception.")
                }
                if (pin.isException && pin.isStream) {
                    add(PIN_STREAM_AND_EXCEPTION, pin.id, "Pin '$pinId' of node '$nodeId' is both a stream and an exception.")
                }
                if (PinMultiplicityText.isInvalid(pin.multiplicity)) {
                    add(
                        PIN_MULTIPLICITY_INVALID,
                        pin.id,
                        "Pin '$pinId' of node '$nodeId' has the invalid multiplicity '${pin.multiplicity.orEmpty().take(MAX_NAME)}'; " +
                            "use n, *, a..b or a..* with a lower bound that does not exceed the upper bound.",
                    )
                }
                val badEffect =
                    (pin.effect == ParameterEffectKind.CREATE && pin.direction == UmlPinDirection.IN) ||
                        (pin.effect == ParameterEffectKind.DELETE && pin.direction == UmlPinDirection.OUT)
                if (badEffect) {
                    add(
                        PIN_EFFECT_DIRECTION,
                        pin.id,
                        "Pin '$pinId' of node '$nodeId' has effect ${pin.effect} that does not fit its direction ${pin.direction}.",
                    )
                }
            }
        }
        if (pinEdges.isNotEmpty()) {
            val nodeById = allNodes.associateBy { it.id }
            for (edge in pinEdges) {
                checkEnd(
                    edge = edge,
                    nodeId = edge.sourceId,
                    pinId = edge.sourcePinId,
                    expected = UmlPinDirection.OUT,
                    nodeById = nodeById,
                    add = ::add,
                )
                checkEnd(
                    edge = edge,
                    nodeId = edge.targetId,
                    pinId = edge.targetPinId,
                    expected = UmlPinDirection.IN,
                    nodeById = nodeById,
                    add = ::add,
                )
            }
        }
        return buckets.entries.flatMap { UmlReferenceChecks.capped(findings = it.value, code = it.key) }
    }

    private fun checkEnd(
        edge: UmlActivityEdge,
        nodeId: String,
        pinId: String?,
        expected: UmlPinDirection,
        nodeById: Map<String, UmlActivityNode>,
        add: (String, String, String) -> Unit,
    ) {
        if (pinId == null) return
        val node = nodeById[nodeId]
        // UML-0090: an edge may name an expansion node of an expansion region (the direction is checked by W029).
        if (node?.expansionNode(pinId) != null) return
        val pin = node?.pins?.firstOrNull { it.id == pinId }
        if (pin == null) {
            val expansion =
                if (node?.isExpansionRegion == true) node.expansionNodes.take(UmlExpansionNode.MAX_EXPANSION_NODES) else emptyList()
            val names = node?.pins.orEmpty().map { it.name } + expansion.map { it.name }
            val shown = names.take(MAX_LISTED).joinToString(", ") { it.take(MAX_NAME) }
            val available =
                if (names.isEmpty()) "none" else "[" + shown + (if (names.size > MAX_LISTED) ", ..." else "") + "]"
            add(
                PIN_EDGE_UNKNOWN,
                edge.id,
                "Edge '${edge.id.take(MAX_NAME)}' references pin '${pinId.take(MAX_NAME)}' that node " +
                    "'${nodeId.take(MAX_NAME)}' does not have; available: $available",
            )
        } else if (pin.direction != expected) {
            add(
                PIN_EDGE_DIRECTION,
                edge.id,
                "Edge '${edge.id.take(MAX_NAME)}' uses pin '${pinId.take(MAX_NAME)}' with direction ${pin.direction}; " +
                    "expected $expected.",
            )
        }
    }
}
