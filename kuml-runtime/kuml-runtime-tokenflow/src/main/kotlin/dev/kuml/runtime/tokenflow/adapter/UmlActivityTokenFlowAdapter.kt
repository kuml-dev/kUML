package dev.kuml.runtime.tokenflow.adapter

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.runtime.tokenflow.GatewayFamily
import dev.kuml.runtime.tokenflow.GatewaySpec
import dev.kuml.runtime.tokenflow.TokenFlowEdge
import dev.kuml.runtime.tokenflow.TokenFlowIssue
import dev.kuml.runtime.tokenflow.TokenFlowNode
import dev.kuml.runtime.tokenflow.TokenFlowRegion
import dev.kuml.runtime.tokenflow.TokenFlowSeverity
import dev.kuml.runtime.tokenflow.TokenFlowSpec
import dev.kuml.runtime.tokenflow.TokenNodeKind
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlExpansionNode
import dev.kuml.uml.UmlInterruptibleRegion
import dev.kuml.uml.isExpansionRegion
import dev.kuml.uml.isStructuredControlKind

/**
 * Builds a [TokenFlowSpec] from a UML Activity [KumlDiagram] (`type ==
 * DiagramType.ACTIVITY`), e.g. one built via `activityDiagram("…") { … }`.
 *
 * A diagram produced by `kuml transform` from a BPMN process (see
 * `dev.kuml.transform.bpmnuml.BpmnToUmlActivityMapper`) carries
 * `metadata["bpmn.gatewayType"] == "INCLUSIVE"` on gateway nodes that were
 * originally BPMN `INCLUSIVE` gateways — this adapter reads that metadata to
 * recover the OR-semantics that the UML metamodel itself cannot express
 * (UML only has Decision/Merge = exclusive, Fork/Join = parallel), so a
 * round-tripped BPMN→UML Activity diagram remains faithfully executable.
 *
 * Interruptible activity regions (UML-0090) become [TokenFlowRegion]s. The members of a region are the nodes that name
 * it in `regionIds`, plus the children of such a node through `parentNodeId` (transitively), so that a structured node
 * takes its content into the region even when the children carry no `regionIds` of their own (hand-built or imported
 * models). There is no region-in-region relation in UML 2.5.1; nesting comes from the node lists only. A structured node
 * stays a plain action for the token flow. The same holds for the structured control nodes of wave D7 (conditional, loop,
 * sequence node), with one warning `STRUCTURED_CONTROL_NOT_SIMULATED` per node.
 *
 * Expansion regions (UML 2.5.1 16.12) are not simulated per element. Each expansion node becomes an object node, so a
 * token flows outside, input node, child, output node, outside; the region itself stays an action for control flows
 * without a pin. Per region one warning `EXPANSION_REGION_NOT_SIMULATED` says so.
 */
public object UmlActivityTokenFlowAdapter {
    private const val META_BPMN_GATEWAY_TYPE = "bpmn.gatewayType"
    private const val MAX_ID_CHARS = 80
    private const val MAX_CONTROL_WARNINGS = 64

    /** @throws IllegalArgumentException if `diagram.type != DiagramType.ACTIVITY`. */
    public fun toSpec(diagram: KumlDiagram): TokenFlowSpec {
        require(diagram.type == DiagramType.ACTIVITY) {
            "UmlActivityTokenFlowAdapter requires a diagram of type ACTIVITY, got ${diagram.type}."
        }

        val allNodes = diagram.elements.filterIsInstance<UmlActivityNode>()
        // Wave D8: an action owned by an action input pin runs inside its owner (the value is on the pin before the owner
        // starts), so it is never a node of its own and no token reaches it.
        val owned =
            dev.kuml.uml.UmlPinExpressions
                .embeddedActionIds(allNodes)
        val umlNodes = allNodes.filter { it.id !in owned }
        val umlEdges = diagram.elements.filterIsInstance<UmlActivityEdge>().filter { it.sourceId !in owned && it.targetId !in owned }

        val nodes =
            umlNodes.map { n ->
                val inclusiveOverride =
                    (n.metadata[META_BPMN_GATEWAY_TYPE] as? dev.kuml.core.model.KumlMetaValue.Text)?.value == "INCLUSIVE"
                when (n.kind) {
                    UmlActivityNodeKind.INITIAL -> TokenFlowNode(id = n.id, kind = TokenNodeKind.INITIAL, name = n.name)
                    UmlActivityNodeKind.ACTION -> TokenFlowNode(id = n.id, kind = TokenNodeKind.ACTION, name = n.name, actionBody = n.name)
                    // UML-0083: a call behavior action runs like an action; the simulation does not enter the called activity.
                    UmlActivityNodeKind.CALL_BEHAVIOR ->
                        TokenFlowNode(id = n.id, kind = TokenNodeKind.ACTION, name = n.name, actionBody = n.name)
                    // Wave 79: the simulation has no events; an event action passes the token on like an action.
                    UmlActivityNodeKind.SEND_SIGNAL,
                    UmlActivityNodeKind.ACCEPT_EVENT,
                    UmlActivityNodeKind.ACCEPT_TIME_EVENT,
                    // Wave D3: the six simple actions pass the token on like an action. A raise exception action does not
                    // end the flow with an exception here (exceptions are not simulated), so its token continues if it has
                    // an outgoing edge; validation warns about that edge (KUML-UML-W035).
                    UmlActivityNodeKind.CREATE_OBJECT,
                    UmlActivityNodeKind.DESTROY_OBJECT,
                    UmlActivityNodeKind.READ_SELF,
                    UmlActivityNodeKind.VALUE_SPECIFICATION,
                    UmlActivityNodeKind.RAISE_EXCEPTION,
                    UmlActivityNodeKind.BROADCAST_SIGNAL,
                    // Wave D4: the four variable actions pass the token on like an action; the variable state is not simulated.
                    UmlActivityNodeKind.READ_VARIABLE,
                    UmlActivityNodeKind.ADD_VARIABLE_VALUE,
                    UmlActivityNodeKind.REMOVE_VARIABLE_VALUE,
                    UmlActivityNodeKind.CLEAR_VARIABLE,
                    // Wave D5: the four structural feature actions pass the token on like an action; no object state is simulated.
                    UmlActivityNodeKind.READ_STRUCTURAL_FEATURE,
                    UmlActivityNodeKind.CLEAR_STRUCTURAL_FEATURE,
                    UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE,
                    UmlActivityNodeKind.REMOVE_STRUCTURAL_FEATURE_VALUE,
                    // Wave D6: the four association actions pass the token on like an action; no link state is simulated.
                    UmlActivityNodeKind.READ_LINK,
                    UmlActivityNodeKind.CREATE_LINK,
                    UmlActivityNodeKind.DESTROY_LINK,
                    UmlActivityNodeKind.CLEAR_ASSOCIATION,
                    // Wave D7: a conditional, loop or sequence node stays a plain action; its sections are not simulated
                    // (one warning per node, see STRUCTURED_CONTROL_NOT_SIMULATED).
                    UmlActivityNodeKind.CONDITIONAL_NODE,
                    UmlActivityNodeKind.LOOP_NODE,
                    UmlActivityNodeKind.SEQUENCE_NODE,
                    -> TokenFlowNode(id = n.id, kind = TokenNodeKind.ACTION, name = n.name, actionBody = n.name)
                    UmlActivityNodeKind.ACTIVITY_FINAL -> TokenFlowNode(id = n.id, kind = TokenNodeKind.TERMINATE_FINAL, name = n.name)
                    UmlActivityNodeKind.FLOW_FINAL -> TokenFlowNode(id = n.id, kind = TokenNodeKind.FLOW_FINAL, name = n.name)
                    // Wave D1: a data store holds tokens like an object node; exception handlers are not simulated.
                    UmlActivityNodeKind.OBJECT,
                    UmlActivityNodeKind.DATA_STORE,
                    UmlActivityNodeKind.ACTIVITY_PARAMETER,
                    -> TokenFlowNode(id = n.id, kind = TokenNodeKind.OBJECT_NODE, name = n.name)
                    UmlActivityNodeKind.DECISION ->
                        TokenFlowNode(
                            id = n.id,
                            kind = TokenNodeKind.GATEWAY,
                            gateway =
                                GatewaySpec(
                                    family = if (inclusiveOverride) GatewayFamily.INCLUSIVE else GatewayFamily.EXCLUSIVE,
                                    converging = false,
                                    diverging = true,
                                ),
                            name = n.name,
                        )
                    UmlActivityNodeKind.MERGE ->
                        TokenFlowNode(
                            id = n.id,
                            kind = TokenNodeKind.GATEWAY,
                            gateway =
                                GatewaySpec(
                                    family = if (inclusiveOverride) GatewayFamily.INCLUSIVE else GatewayFamily.EXCLUSIVE,
                                    converging = true,
                                    diverging = false,
                                ),
                            name = n.name,
                        )
                    UmlActivityNodeKind.FORK ->
                        TokenFlowNode(
                            id = n.id,
                            kind = TokenNodeKind.GATEWAY,
                            gateway = GatewaySpec(family = GatewayFamily.PARALLEL, converging = false, diverging = true),
                            name = n.name,
                        )
                    UmlActivityNodeKind.JOIN ->
                        TokenFlowNode(
                            id = n.id,
                            kind = TokenNodeKind.GATEWAY,
                            gateway = GatewaySpec(family = GatewayFamily.PARALLEL, converging = true, diverging = false),
                            name = n.name,
                        )
                }
            }

        val issues = mutableListOf<TokenFlowIssue>()
        for (control in umlNodes.filter { it.kind.isStructuredControlKind }.take(MAX_CONTROL_WARNINGS)) {
            issues +=
                TokenFlowIssue(
                    severity = TokenFlowSeverity.WARNING,
                    code = "STRUCTURED_CONTROL_NOT_SIMULATED",
                    message =
                        "The ${control.kind.name.lowercase().replace('_', ' ')} '${control.id.take(MAX_ID_CHARS)}' is simulated as one " +
                            "action; its sections and clauses are not executed.",
                    elementId = control.id,
                )
        }
        val expansion = expansionNodes(umlNodes = umlNodes, issues = issues)
        val edges =
            umlEdges.map { e ->
                val weight = e.weight
                val weightAll = weight == UmlActivityEdge.WEIGHT_ALL
                val valid = weight == null || UmlActivityEdge.isValidWeight(weight)
                if (!valid) {
                    // The raw weight text is never repeated (it comes from the model).
                    issues +=
                        TokenFlowIssue(
                            severity = TokenFlowSeverity.WARNING,
                            code = "INVALID_EDGE_WEIGHT",
                            message =
                                "Edge '${e.id.take(MAX_ID_CHARS)}' has a weight that is not '*' or a positive integer up to " +
                                    "${UmlActivityEdge.MAX_WEIGHT}; it is treated as 1.",
                            elementId = e.id,
                        )
                }
                TokenFlowEdge(
                    id = e.id,
                    sourceNodeId = e.sourcePinId?.takeIf { expansion.ownerOf[it] == e.sourceId } ?: e.sourceId,
                    targetNodeId = e.targetPinId?.takeIf { expansion.ownerOf[it] == e.targetId } ?: e.targetId,
                    guard = e.guard,
                    isObjectFlow = e.isObjectFlow,
                    weight = if (weight == null || weightAll || !valid) 1 else weight.toInt(),
                    weightAll = weightAll,
                )
            }

        return TokenFlowSpec.of(
            id = diagram.id,
            name = diagram.name,
            nodes = withoutIdleRegions(nodes = nodes, edges = edges, expansion = expansion) + expansion.nodes,
            edges = edges,
            extraIssues = issues,
            regions = toRegions(diagram = diagram, umlNodes = umlNodes, expansionOwner = expansion.ownerOf),
        )
    }

    /** The token-flow nodes of all expansion nodes, and their ID to the ID of their region. */
    private class Expansion(
        val nodes: List<TokenFlowNode>,
        val ownerOf: Map<String, String>,
    )

    private fun expansionNodes(
        umlNodes: List<UmlActivityNode>,
        issues: MutableList<TokenFlowIssue>,
    ): Expansion {
        val nodes = mutableListOf<TokenFlowNode>()
        val ownerOf = LinkedHashMap<String, String>()
        val taken = umlNodes.mapTo(HashSet()) { it.id }
        for (region in umlNodes) {
            if (!region.isExpansionRegion) continue
            for (node in region.expansionNodes.take(UmlExpansionNode.MAX_EXPANSION_NODES)) {
                // A clashing ID is a model error (validation); the edge then stays at the region.
                if (!taken.add(node.id)) continue
                nodes += TokenFlowNode(id = node.id, kind = TokenNodeKind.OBJECT_NODE, name = node.name)
                ownerOf[node.id] = region.id
            }
            issues +=
                TokenFlowIssue(
                    severity = TokenFlowSeverity.WARNING,
                    code = "EXPANSION_REGION_NOT_SIMULATED",
                    message =
                        "Expansion region '${region.name.take(MAX_ID_CHARS)}' (${region.expansionMode?.name?.lowercase()}) is " +
                            "simulated as a plain structured node: its children run once, flat; each expansion node passes " +
                            "exactly one token through, no per-element iteration.",
                    elementId = region.id,
                )
        }
        return Expansion(nodes = nodes, ownerOf = ownerOf)
    }

    /**
     * An expansion region whose edges all sit on expansion nodes takes no part in the token flow itself; it is left out,
     * so that validation does not report it as unreachable.
     */
    private fun withoutIdleRegions(
        nodes: List<TokenFlowNode>,
        edges: List<TokenFlowEdge>,
        expansion: Expansion,
    ): List<TokenFlowNode> {
        val regions = expansion.ownerOf.values.toSet()
        val used = edges.flatMapTo(HashSet()) { listOf(it.sourceNodeId, it.targetNodeId) }
        return nodes.filter { it.id !in regions || it.id in used }
    }

    private fun toRegions(
        diagram: KumlDiagram,
        umlNodes: List<UmlActivityNode>,
        expansionOwner: Map<String, String>,
    ): List<TokenFlowRegion> {
        val umlRegions =
            diagram.elements
                .filterIsInstance<UmlActivity>()
                .asSequence()
                .flatMap { it.regions.take(UmlActivity.MAX_REGIONS) }
                .take(TokenFlowRegion.MAX_REGIONS_TOTAL)
                .toList()
        if (umlRegions.isEmpty()) return emptyList()

        val nodesById = HashMap<String, UmlActivityNode>()
        umlNodes.forEach { nodesById.putIfAbsent(it.id, it) }
        val membership = umlRegions.associate { it.id to LinkedHashSet<String>() }
        for (node in umlNodes) {
            for (regionId in effectiveRegionIds(node = node, nodesById = nodesById)) membership[regionId]?.add(node.id)
        }
        // Expansion nodes are in the interruptible regions of their expansion region, so an interruption clears them.
        for ((expansionId, ownerId) in expansionOwner) {
            val owner = nodesById[ownerId] ?: continue
            for (regionId in effectiveRegionIds(node = owner, nodesById = nodesById)) membership[regionId]?.add(expansionId)
        }
        return umlRegions.map { region ->
            TokenFlowRegion(
                id = region.id,
                name = region.name,
                memberNodeIds = membership.getValue(region.id),
                interruptingEdgeIds = region.interruptingEdgeIds.take(UmlInterruptibleRegion.MAX_INTERRUPTING_EDGES),
            )
        }
    }

    /** Own `regionIds` of [node] plus those of its structured ancestors; safe against cycles and too deep chains. */
    private fun effectiveRegionIds(
        node: UmlActivityNode,
        nodesById: Map<String, UmlActivityNode>,
    ): Set<String> {
        val result = LinkedHashSet<String>()
        val visited = HashSet<String>()
        var current: UmlActivityNode? = node
        var steps = 0
        while (current != null && steps <= UmlActivityNode.MAX_STRUCTURE_DEPTH && visited.add(current.id)) {
            result += current.regionIds.take(UmlActivityNode.MAX_REGIONS_PER_NODE)
            current = current.parentNodeId?.let { nodesById[it] }
            steps++
        }
        return result
    }
}
