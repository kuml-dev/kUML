package dev.kuml.uml.constraint

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.ParameterEffectKind
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection

/**
 * Checks for the pins of activity actions (UML-0074). Codes: `KUML-UML-E030` (a pin on a node that is no action),
 * `E031` (an input pin is an exception), `E032` (the effect does not fit the direction: `CREATE` on an input pin,
 * `DELETE` on an output pin), `E033` (a pin name is empty or repeated for one action and direction), `E034` (a pin ID
 * is repeated), `E035` (a pin is both a stream and an exception, as for parameters in `E006`), `E036` (an action has
 * more than [UmlPin.MAX_PER_ACTION] pins). Messages name IDs only; names are shortened.
 */
object ActivityPinChecks {
    const val PIN_ON_NON_ACTION: String = "KUML-UML-E030"
    const val PIN_INPUT_EXCEPTION: String = "KUML-UML-E031"
    const val PIN_EFFECT_DIRECTION: String = "KUML-UML-E032"
    const val PIN_NAME_INVALID: String = "KUML-UML-E033"
    const val PIN_DUPLICATE_ID: String = "KUML-UML-E034"
    const val PIN_STREAM_AND_EXCEPTION: String = "KUML-UML-E035"
    const val PIN_TOO_MANY: String = "KUML-UML-E036"

    private const val MAX_NAME = 80

    fun check(elements: List<KumlElement>): List<UmlReferenceFinding> {
        val nodes = UmlModelWalk.flatten(elements).filterIsInstance<UmlActivityNode>().filter { it.pins.isNotEmpty() }
        if (nodes.isEmpty()) return emptyList()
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
            if (node.kind != UmlActivityNodeKind.ACTION) {
                add(PIN_ON_NON_ACTION, node.id, "Node '$nodeId' of kind ${node.kind} has pins; only actions carry pins.")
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
        return buckets.entries.flatMap { UmlReferenceChecks.capped(findings = it.value, code = it.key) }
    }
}
