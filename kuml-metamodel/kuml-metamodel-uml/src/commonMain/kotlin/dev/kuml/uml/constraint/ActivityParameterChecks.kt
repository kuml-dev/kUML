package dev.kuml.uml.constraint

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlParameterNodeRole
import dev.kuml.uml.effectiveParameterRole

/**
 * Checks for activities with parameters (UML-0076). Codes: `KUML-UML-E039` (a parameter node has no parameter ID, there
 * is no activity, or the activity has no such parameter), `E040` (an `IN` parameter node has an incoming edge, or an
 * `OUT`/`RETURN` parameter node has an outgoing edge; `INOUT` allows both), `E041` (more than [UmlActivity.MAX_PER_DIAGRAM]
 * activities in a diagram; several frames are allowed since UML-0077, see [ActivityOwnershipChecks] for `E044`-`E047`, `W022`), `E042` (a parameter is both a stream and an exception, as for pins in `E035`), `E043` (two parameter nodes
 * show the same parameter in the same role; an `INOUT` parameter may have one input and one output node, UML-0078),
 * `E048` (the node role contradicts the parameter direction), `E049` (`parameterRole` on a node that is not a parameter node), `E050` (call behavior action without a valid called activity, see [ActivityCallChecks]). Pin codes are `E030`-`E038` in [ActivityPinChecks]. Messages name IDs only; names are
 * shortened.
 */
object ActivityParameterChecks {
    const val PARAMETER_NODE_UNKNOWN: String = "KUML-UML-E039"
    const val PARAMETER_FLOW_DIRECTION: String = "KUML-UML-E040"
    const val ACTIVITY_LIMIT: String = "KUML-UML-E041"
    const val PARAMETER_STREAM_AND_EXCEPTION: String = "KUML-UML-E042"
    const val PARAMETER_NODE_DUPLICATE: String = "KUML-UML-E043"
    const val PARAMETER_NODE_ROLE_MISMATCH: String = "KUML-UML-E048"
    const val PARAMETER_ROLE_ON_NON_PARAMETER_NODE: String = "KUML-UML-E049"

    private const val MAX_NAME = 80

    fun check(elements: List<KumlElement>): List<UmlReferenceFinding> {
        val flat = UmlModelWalk.flatten(elements)
        val activities = flat.filterIsInstance<UmlActivity>()
        val paramNodes = flat.filterIsInstance<UmlActivityNode>().filter { it.kind == UmlActivityNodeKind.ACTIVITY_PARAMETER }
        val strayRoleNodes =
            flat.filterIsInstance<UmlActivityNode>().filter {
                it.kind != UmlActivityNodeKind.ACTIVITY_PARAMETER && it.parameterRole != null
            }
        val callFindings = ActivityCallChecks.check(flat)
        if (activities.isEmpty() && paramNodes.isEmpty() && strayRoleNodes.isEmpty()) return callFindings
        val buckets = linkedMapOf<String, MutableList<UmlReferenceFinding>>()

        fun add(
            code: String,
            subject: String,
            message: String,
        ) {
            buckets.getOrPut(code) { mutableListOf() } +=
                UmlReferenceFinding(code = code, subjectId = subject, message = message, isError = true)
        }
        for (extra in activities.drop(UmlActivity.MAX_PER_DIAGRAM)) {
            add(
                ACTIVITY_LIMIT,
                extra.id,
                "Activity '${extra.id.take(MAX_NAME)}' exceeds the limit of ${UmlActivity.MAX_PER_DIAGRAM} activities per diagram.",
            )
        }
        val parameters = activities.flatMap { it.parameters }.associateBy { it.id }
        for (activity in activities) {
            for (p in activity.parameters) {
                if (p.isStream && p.isException) {
                    add(
                        PARAMETER_STREAM_AND_EXCEPTION,
                        p.id,
                        "Parameter '${p.id.take(MAX_NAME)}' of activity '${activity.id.take(MAX_NAME)}' is both a stream and an exception.",
                    )
                }
            }
        }
        val edges = flat.filterIsInstance<UmlActivityEdge>()
        val seen = mutableSetOf<Pair<String, UmlParameterNodeRole>>()
        for (node in strayRoleNodes) {
            add(
                PARAMETER_ROLE_ON_NON_PARAMETER_NODE,
                node.id,
                "Node '${node.id.take(MAX_NAME)}' has a parameter role but is not a parameter node.",
            )
        }
        for (node in paramNodes) {
            val nodeId = node.id.take(MAX_NAME)
            val parameterId = node.parameterId
            val parameter = parameterId?.let { parameters[it] }
            if (parameterId == null) {
                add(PARAMETER_NODE_UNKNOWN, node.id, "Parameter node '$nodeId' has no parameter ID.")
            } else if (activities.isEmpty()) {
                add(
                    PARAMETER_NODE_UNKNOWN,
                    node.id,
                    "Parameter node '$nodeId' has no activity to take parameter '${parameterId.take(MAX_NAME)}' from.",
                )
            } else if (parameter == null) {
                add(
                    PARAMETER_NODE_UNKNOWN,
                    node.id,
                    "Parameter node '$nodeId' shows parameter '${parameterId.take(MAX_NAME)}' that no activity has.",
                )
            }
            val role = node.effectiveParameterRole(parameter)
            if (parameterId != null && !seen.add(parameterId to role)) {
                add(
                    PARAMETER_NODE_DUPLICATE,
                    node.id,
                    "Parameter node '$nodeId' shows parameter '${parameterId.take(MAX_NAME)}' that another node already shows.",
                )
            }
            if (parameter == null) continue
            val explicit = node.parameterRole
            if ((explicit == UmlParameterNodeRole.INPUT && parameter.direction.isOutOnly()) ||
                (explicit == UmlParameterNodeRole.OUTPUT && parameter.direction == ParameterDirection.IN)
            ) {
                add(
                    PARAMETER_NODE_ROLE_MISMATCH,
                    node.id,
                    "Parameter node '$nodeId' has role $explicit but parameter '${parameterId?.take(MAX_NAME)}' is ${parameter.direction}.",
                )
            }
            val incoming = edges.firstOrNull { it.targetId == node.id }
            val outgoing = edges.firstOrNull { it.sourceId == node.id }
            if ((parameter.direction == ParameterDirection.IN || explicit == UmlParameterNodeRole.INPUT) && incoming != null) {
                add(PARAMETER_FLOW_DIRECTION, incoming.id, "Edge '${incoming.id.take(MAX_NAME)}' ends at input parameter node '$nodeId'.")
            }
            val out = parameter.direction.isOutOnly() || explicit == UmlParameterNodeRole.OUTPUT
            if (out && outgoing != null) {
                add(
                    PARAMETER_FLOW_DIRECTION,
                    outgoing.id,
                    "Edge '${outgoing.id.take(MAX_NAME)}' starts at output parameter node '$nodeId'.",
                )
            }
        }
        return buckets.entries.flatMap { UmlReferenceChecks.capped(findings = it.value, code = it.key) } +
            ActivityOwnershipChecks.check(flat) + callFindings
    }
}

private fun ParameterDirection.isOutOnly(): Boolean = this == ParameterDirection.OUT || this == ParameterDirection.RETURN
