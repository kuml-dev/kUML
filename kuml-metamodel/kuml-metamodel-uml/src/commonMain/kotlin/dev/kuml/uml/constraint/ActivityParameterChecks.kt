package dev.kuml.uml.constraint

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlParameterNodeRole
import dev.kuml.uml.effectiveParameterRole

/**
 * Checks for activities with parameters (UML-0076). Codes: `KUML-UML-E039` (a parameter node has no parameter ID, there
 * is no activity, or the activity has no such parameter), `E040` (an `IN` parameter node has an incoming edge, or an
 * `OUT`/`RETURN` parameter node has an outgoing edge; `INOUT` allows both), `E041` (more than [UmlActivity.MAX_PER_DIAGRAM]
 * activities in a diagram; several frames are allowed since UML-0077, see [ActivityOwnershipChecks] for `E044`-`E047`, `W022`), `E042` (a parameter is both a stream and an exception, as for pins in `E035`), `E043` (two parameter nodes
 * show the same parameter in the same role; an `INOUT` parameter may have one input and one output node, UML-0078),
 * `E048` (the node role contradicts the parameter direction), `E049` (`parameterRole` on a node that is not a parameter node), `E050` (call behavior action without a valid called activity, see [ActivityCallChecks]), `E051`/`E052`/`W026`/`W030` (activity partitions and edge weight, UML-0082 and UML-0090, see [ActivityPartitionChecks]), `E053`-`E055`/`W027`/`W028` (interruptible regions and structured nodes, UML-0090, see [ActivityRegionChecks]; expansion regions add `E056`-`E060` and `W029`), `E061` (send signal and accept event actions, wave 79, see [ActivityEventActionChecks]), `E065` (data store nodes), `E066` and `W032` (exception handlers, wave D1, see [ActivityDataStoreHandlerChecks]).
 * Warnings (UML-0084): `KUML-UML-W024` (an `INOUT` parameter is shown by one node with an explicit role only, so the
 * other direction is not shown) and `W025` (an `INOUT` parameter is shown by one combined node without a role; this
 * legacy form is deprecated in favor of an input and an output node but stays fully supported). At most one warning
 * per parameter; no warning if the parameter is shown by no node or by two nodes. Pin codes are `E030`-`E038` in [ActivityPinChecks]. Messages name IDs only; names are
 * shortened.
 */
public object ActivityParameterChecks {
    public const val PARAMETER_NODE_UNKNOWN: String = "KUML-UML-E039"
    public const val PARAMETER_FLOW_DIRECTION: String = "KUML-UML-E040"
    public const val ACTIVITY_LIMIT: String = "KUML-UML-E041"
    public const val PARAMETER_STREAM_AND_EXCEPTION: String = "KUML-UML-E042"
    public const val PARAMETER_NODE_DUPLICATE: String = "KUML-UML-E043"
    public const val PARAMETER_NODE_ROLE_MISMATCH: String = "KUML-UML-E048"
    public const val PARAMETER_ROLE_ON_NON_PARAMETER_NODE: String = "KUML-UML-E049"

    public const val PARAMETER_INOUT_SINGLE_ROLE_NODE: String = "KUML-UML-W024"
    public const val PARAMETER_INOUT_COMBINED_NODE: String = "KUML-UML-W025"

    private const val MAX_NAME = 80

    public fun check(elements: List<KumlElement>): List<UmlReferenceFinding> {
        val flat = UmlModelWalk.flatten(elements)
        val activities = flat.filterIsInstance<UmlActivity>()
        val paramNodes = flat.filterIsInstance<UmlActivityNode>().filter { it.kind == UmlActivityNodeKind.ACTIVITY_PARAMETER }
        val strayRoleNodes =
            flat.filterIsInstance<UmlActivityNode>().filter {
                it.kind != UmlActivityNodeKind.ACTIVITY_PARAMETER && it.parameterRole != null
            }
        val callFindings =
            ActivityCallChecks.check(flat) + ActivityPartitionChecks.check(flat) + ActivityRegionChecks.check(flat) +
                ActivityEventActionChecks.check(flat) + ActivitySimpleActionChecks.check(flat) +
                ActivityVariableActionChecks.check(flat) + ActivityDataStoreHandlerChecks.check(flat) +
                ActivityStructuralFeatureActionChecks.check(flat) + ActivityLinkActionChecks.check(flat) +
                ActivityStructuredControlChecks.check(flat) + ActivityPinValueChecks.check(flat)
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
        val inoutFindings = inoutWarnings(paramNodes = paramNodes, parameters = parameters)
        return buckets.entries.flatMap { UmlReferenceChecks.capped(findings = it.value, code = it.key) } +
            UmlReferenceChecks.capped(
                findings = inoutFindings.filter { it.code == PARAMETER_INOUT_SINGLE_ROLE_NODE },
                code = PARAMETER_INOUT_SINGLE_ROLE_NODE,
            ) +
            UmlReferenceChecks.capped(
                findings = inoutFindings.filter { it.code == PARAMETER_INOUT_COMBINED_NODE },
                code = PARAMETER_INOUT_COMBINED_NODE,
            ) +
            ActivityOwnershipChecks.check(flat) + callFindings
    }

    /** W024/W025: an `INOUT` parameter shown by exactly one node. At most one finding per parameter. */
    private fun inoutWarnings(
        paramNodes: List<UmlActivityNode>,
        parameters: Map<String, UmlParameter>,
    ): List<UmlReferenceFinding> {
        val result = mutableListOf<UmlReferenceFinding>()
        val byParameter = paramNodes.filter { it.parameterId != null }.groupBy { it.parameterId!! }
        for ((parameterId, nodes) in byParameter) {
            val parameter = parameters[parameterId] ?: continue
            if (parameter.direction != ParameterDirection.INOUT || nodes.size != 1) continue
            val node = nodes.single()
            val nodeId = node.id.take(MAX_NAME)
            val pid = parameterId.take(MAX_NAME)
            when (node.parameterRole) {
                UmlParameterNodeRole.INPUT, UmlParameterNodeRole.OUTPUT ->
                    result +=
                        UmlReferenceFinding(
                            code = PARAMETER_INOUT_SINGLE_ROLE_NODE,
                            subjectId = node.id,
                            message =
                                "INOUT parameter '$pid' is shown by an " +
                                    "${if (node.parameterRole == UmlParameterNodeRole.INPUT) "input" else "output"} " +
                                    "node only ('$nodeId'); add the other node to show both directions.",
                            isError = false,
                        )
                null ->
                    result +=
                        UmlReferenceFinding(
                            code = PARAMETER_INOUT_COMBINED_NODE,
                            subjectId = node.id,
                            message =
                                "Parameter node '$nodeId' shows INOUT parameter '$pid' as one combined node; " +
                                    "this form is deprecated, use an input and an output node (inoutNodes = SPLIT).",
                            isError = false,
                        )
            }
        }
        return result
    }
}

private fun ParameterDirection.isOutOnly(): Boolean = this == ParameterDirection.OUT || this == ParameterDirection.RETURN
