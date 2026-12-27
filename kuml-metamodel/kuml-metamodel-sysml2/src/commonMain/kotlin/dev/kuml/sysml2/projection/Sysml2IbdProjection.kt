package dev.kuml.sysml2.projection

import dev.kuml.kerml.KermlFeature
import dev.kuml.sysml2.BindingConnectorUsage
import dev.kuml.sysml2.ConnectionUsage
import dev.kuml.sysml2.FlowUsage
import dev.kuml.sysml2.IbdDiagram
import dev.kuml.sysml2.PartDefinition
import dev.kuml.sysml2.PartUsage
import dev.kuml.sysml2.PortUsage
import dev.kuml.sysml2.Sysml2Model

/** A connection end that could not be resolved; the wire is omitted from the diagram. */
public data class IbdUnresolvedEnd(
    val usageId: String,
    val endpointId: String,
)

/** A connection-like edge of an IBD with both ends resolved. */
public data class IbdWire<T>(
    val usage: T,
    val source: ResolvedEnd,
    val target: ResolvedEnd,
)

/**
 * What an IBD of one owner shows. Single source of truth for layout bridge,
 * edge adapter and SVG renderer.
 *
 * @property showFrame `true` whenever the owner resolves (Nacharbeit 47): the owner frame with its name tab is always
 *   drawn. Only an unresolvable owner yields `false` (no frame, no boundary ports).
 * @property carrierOf flow id to carrying connection id; see [flowCarriers].
 */
public data class IbdProjection(
    val partNodes: List<KermlFeature>,
    val boundaryPorts: List<PortUsage>,
    val connections: List<IbdWire<ConnectionUsage>>,
    val flows: List<IbdWire<FlowUsage>>,
    val bindings: List<IbdWire<BindingConnectorUsage>>,
    val showFrame: Boolean,
    val unresolvedEnds: List<IbdUnresolvedEnd> = emptyList(),
    /** Parts nested inside the visible parts, as path ids (`Owner::a::b`), parents before children (PAL wave 2C-b2). */
    val nestedPartPaths: List<String> = emptyList(),
    /** Parent path (or visible node id) of every nested part path. */
    val parentOf: Map<String, String> = emptyMap(),
    /** Flow usage id to the id of the visible connection that carries it (explicit `via`, or derived from equal ends). */
    val carrierOf: Map<String, String> = emptyMap(),
) {
    /** Flows carried by a visible connection (drawn as a mid-arrow on it). */
    val carriedFlows: List<IbdWire<FlowUsage>>
        get() = flows.filter { it.usage.id in carrierOf }

    /** Flows without a visible connector: drawn as an own line. */
    val ownLineFlows: List<IbdWire<FlowUsage>> get() = flows - carriedFlows.toSet()
}

public fun sysml2IbdProjection(
    model: Sysml2Model,
    diagram: IbdDiagram,
): IbdProjection {
    val owner =
        model.definitions.filterIsInstance<PartDefinition>().firstOrNull { it.id == diagram.ownerId }
            ?: return IbdProjection(
                partNodes = emptyList(),
                boundaryPorts = emptyList(),
                connections = emptyList(),
                flows = emptyList(),
                bindings = emptyList(),
                showFrame = false,
            )
    val partDefIds =
        model.definitions
            .filterIsInstance<PartDefinition>()
            .map { it.id }
            .toSet()
    val ownerParts =
        owner.features.filter { f ->
            f.typeId != null &&
                f.typeId in partDefIds &&
                (model.usages.none { it.id == f.id } || model.usages.any { it.id == f.id && it is PartUsage })
        }
    val filter = diagram.elementIds.takeIf { it.isNotEmpty() }?.toSet()
    val nodes = if (filter == null) ownerParts else ownerParts.filter { it.id in filter }
    val nodeIds = nodes.map { it.id }.toSet()
    val prefix = "${owner.id}::"

    fun resolve(id: String) = Sysml2PathResolver.resolve(model = model, ownerId = owner.id, endpointId = id, visibleNodeIds = nodeIds)

    val (nestedPaths, parents) = nestedPartPaths(model = model, nodes = nodes, partDefIds = partDefIds)
    val ownerConnections =
        model.usages.filterIsInstance<ConnectionUsage>().filter { it.id.startsWith(prefix) }.mapNotNull {
            val s = resolve(it.sourceEndId) ?: return@mapNotNull null
            val t = resolve(it.targetEndId) ?: return@mapNotNull null
            IbdWire(usage = it, source = s, target = t)
        }
    // Nacharbeit 46 (N-IBD-B): connections declared inside the definition of a nested part, once per instance.
    val connections =
        ownerConnections +
            nestedInstanceConnections(model = model, nestedPaths = nestedPaths, visibleNodeIds = nodeIds) { resolve(it) }
    val flows =
        model.usages.filterIsInstance<FlowUsage>().filter { it.id.startsWith(prefix) }.mapNotNull {
            val s = resolve(it.sourceEndId) ?: return@mapNotNull null
            val t = resolve(it.targetEndId) ?: return@mapNotNull null
            IbdWire(usage = it, source = s, target = t)
        }
    // Bindings of a PAR model are not IBD content: both ends must resolve here.
    val bindings =
        model.usages.filterIsInstance<BindingConnectorUsage>().mapNotNull {
            if (!it.sourceEndId.startsWith(prefix) || !it.targetEndId.startsWith(prefix)) return@mapNotNull null
            val s = resolve(it.sourceEndId) ?: return@mapNotNull null
            val t = resolve(it.targetEndId) ?: return@mapNotNull null
            IbdWire(usage = it, source = s, target = t)
        }
    // Ends that only fail because the diagram filters their part out (elementIds) are deliberately hidden, not unresolved.
    val allPartIds = ownerParts.map { it.id }.toSet()

    fun resolveUnfiltered(id: String) =
        Sysml2PathResolver.resolve(model = model, ownerId = owner.id, endpointId = id, visibleNodeIds = allPartIds)
    val unresolved = mutableListOf<IbdUnresolvedEnd>()
    for (u in model.usages.filter { it.id.startsWith(prefix) }) {
        val ends =
            when (u) {
                is ConnectionUsage -> listOf(u.sourceEndId, u.targetEndId)
                is FlowUsage -> listOf(u.sourceEndId, u.targetEndId)
                else -> continue
            }
        for (e in ends) {
            if (resolve(e) == null && resolveUnfiltered(e) == null) unresolved += IbdUnresolvedEnd(usageId = u.id, endpointId = e)
        }
    }
    val ends = (
        connections.flatMap { listOf(it.source, it.target) } +
            flows.flatMap { listOf(it.source, it.target) } +
            bindings.flatMap { listOf(it.source, it.target) }
    )
    val boundary = ends.mapNotNull { it.ownerPort }.distinctBy { it.id }
    // Nacharbeit 47 (N-IBD-F c): the owner frame is always drawn, so the owner name is visible and notes can point at it.
    val showFrame = true
    return IbdProjection(
        nestedPartPaths = nestedPaths,
        parentOf = parents,
        partNodes = nodes,
        boundaryPorts = boundary,
        connections = connections,
        flows = flows,
        bindings = bindings,
        showFrame = showFrame,
        unresolvedEnds = unresolved,
        carrierOf = flowCarriers(flows = flows, connections = connections),
    )
}

/** Upper bound for the number of nested part paths of one IBD (denial-of-service guard against huge or recursive types). */
internal const val MAX_NESTED_PARTS: Int = 256

/**
 * Nested part paths below the visible [nodes]: for every part usage of a node's definition, `node::sub`, recursively up
 * to [Sysml2PathResolver.MAX_SEGMENTS] levels and [MAX_NESTED_PARTS] paths in total. Breadth first, ordered by the
 * definition order, so the result is deterministic; recursive types end at the depth limit.
 */
internal fun nestedPartPaths(
    model: Sysml2Model,
    nodes: List<KermlFeature>,
    partDefIds: Set<String>,
): Pair<List<String>, Map<String, String>> {
    val paths = ArrayList<String>()
    val parents = LinkedHashMap<String, String>()
    var level = nodes.mapNotNull { n -> n.typeId?.let { n.id to it } }
    var depth = 1
    while (level.isNotEmpty() && depth < Sysml2PathResolver.MAX_SEGMENTS && paths.size < MAX_NESTED_PARTS) {
        val next = ArrayList<Pair<String, String>>()
        for ((path, defId) in level) {
            val def = model.definitions.filterIsInstance<PartDefinition>().firstOrNull { it.id == defId } ?: continue
            for (f in def.features) {
                if (paths.size >= MAX_NESTED_PARTS) break
                val typeId = f.typeId ?: continue
                if (typeId !in partDefIds) continue
                if (model.usages.none { it.id == f.id && it is PartUsage }) continue
                val childPath = "$path::${f.id.substringAfterLast("::")}"
                paths += childPath
                parents[childPath] = path
                next += childPath to typeId
            }
        }
        level = next
        depth++
    }
    return paths to parents
}

/** Upper bound for the synthetic wires of connections declared in nested part definitions (denial-of-service guard). */
internal const val MAX_NESTED_WIRES: Int = 512

/**
 * One synthetic [IbdWire] per instance and per connection declared directly in the definition of a nested part
 * (Nacharbeit 46, N-IBD-B). The connection `Logik::l1` of the instance `Anlage::steuerung::logik` becomes
 * `Anlage::steuerung::logik::l1` with its ends rewritten from the definition to the instance path, so a definition
 * used twice yields two wires. Wires with an end that does not resolve to a visible part or port are skipped.
 * Flows and bindings declared in nested definitions are not collected.
 */
internal fun nestedInstanceConnections(
    model: Sysml2Model,
    nestedPaths: List<String>,
    visibleNodeIds: Set<String>,
    resolve: (String) -> ResolvedEnd?,
): List<IbdWire<ConnectionUsage>> {
    val wires = ArrayList<IbdWire<ConnectionUsage>>()
    val connectionsOf =
        model.usages
            .filterIsInstance<ConnectionUsage>()
            .groupBy { it.id.substringBeforeLast("::", missingDelimiterValue = "") }
    for (path in nestedPaths) {
        val defId = Sysml2PathResolver.definitionOfPath(model = model, path = path, visibleNodeIds = visibleNodeIds) ?: continue
        for (c in connectionsOf[defId].orEmpty()) {
            if (wires.size >= MAX_NESTED_WIRES) return wires
            val localName = c.id.removePrefix("$defId::")
            val src = instanceEnd(end = c.sourceEndId, defId = defId, path = path)
            val dst = instanceEnd(end = c.targetEndId, defId = defId, path = path)
            val s = resolve(src) ?: continue
            val t = resolve(dst) ?: continue
            val id = "$path::$localName"
            wires +=
                IbdWire(
                    usage = c.copy(id = id, qualifiedName = id, sourceEndId = src, targetEndId = dst),
                    source = s,
                    target = t,
                )
        }
    }
    return wires
}

/** Rewrites an end declared in the definition [defId] (`Def::x::y`, or a bare `x`) to the instance [path]. */
private fun instanceEnd(
    end: String,
    defId: String,
    path: String,
): String {
    val qualified = if (end.contains("::") || end.contains('.')) end else "$defId::$end"
    return if (qualified.startsWith("$defId::")) "$path::${qualified.removePrefix("$defId::")}" else qualified
}

/**
 * Which visible connection carries which flow (Nacharbeit 47, N-IBD-F b). A flow with an explicit `via` that names a
 * visible connection is carried by it. A flow without `via` is carried by the one visible connection joining the same
 * two ends (same node and owner port, either direction); with none or several such connections it has no carrier
 * and is drawn as an own line.
 */
internal fun flowCarriers(
    flows: List<IbdWire<FlowUsage>>,
    connections: List<IbdWire<ConnectionUsage>>,
): Map<String, String> {
    val ids = connections.map { it.usage.id }.toSet()

    fun same(
        a: ResolvedEnd,
        b: ResolvedEnd,
    ) = a.nodeId == b.nodeId && a.ownerPort?.id == b.ownerPort?.id
    val result = LinkedHashMap<String, String>()
    for (f in flows) {
        val via = f.usage.viaConnectionId
        if (via != null) {
            if (via in ids) result[f.usage.id] = via
            continue
        }
        val matches =
            connections.filter { c ->
                (same(a = c.source, b = f.source) && same(a = c.target, b = f.target)) ||
                    (same(a = c.source, b = f.target) && same(a = c.target, b = f.source))
            }
        if (matches.size == 1) result[f.usage.id] = matches.single().usage.id
    }
    return result
}
