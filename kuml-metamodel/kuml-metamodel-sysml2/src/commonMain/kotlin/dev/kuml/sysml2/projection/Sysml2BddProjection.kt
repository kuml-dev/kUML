package dev.kuml.sysml2.projection

import dev.kuml.sysml2.ActionUsage
import dev.kuml.sysml2.AllocationUsage
import dev.kuml.sysml2.AnalysisCaseDefinition
import dev.kuml.sysml2.BdDiagram
import dev.kuml.sysml2.CalculationDefinition
import dev.kuml.sysml2.ConnectionDefinition
import dev.kuml.sysml2.FlowPropertyUsage
import dev.kuml.sysml2.PartDefinition
import dev.kuml.sysml2.PartUsage
import dev.kuml.sysml2.PortDirection
import dev.kuml.sysml2.PortUsage
import dev.kuml.sysml2.Sysml2Limits
import dev.kuml.sysml2.Sysml2Model

/**
 * [Reference] is a `refPart` (wave 2E-b): a plain open-arrow reference without diamond. [Aggregation] is kept for
 * models that ask for a shared aggregation explicitly.
 */
public enum class BddEdgeKind { Composition, Aggregation, Reference, Association, Allocation, Subject }

/**
 * A relationship edge of a BDD. [sourceId] is the owning end (diamond end for
 * compositions and aggregations). [label] is placed on the line (the role name of a composition / reference since
 * wave 2E-b), [endLabel] is shown next to the target end (the multiplicity of a composition / reference).
 */
public data class BddEdge(
    val id: String,
    val kind: BddEdgeKind,
    val sourceId: String,
    val targetId: String,
    val label: String?,
    val endLabel: String?,
)

public data class BddProjection(
    val edges: List<BddEdge>,
    /** Feature ids drawn as an edge or an own compartment (or not drawn at all, like flows) instead of a feature line. */
    val hiddenFeatureIds: Set<String>,
    val actionsByDef: Map<String, List<String>>,
    /** `<direction> <port>.<flow> : <Type>` lines of the flow properties carried by the ports of a block (`flows` compartment). */
    val flowsByDef: Map<String, List<String>>,
    /** `<analysisId>::<calcName>` of the calcs drawn as a composition edge (wave 2I-b); they leave the `calcs` compartment. */
    val drawnCalcs: Set<String> = emptySet(),
    /** Ids of the analyses whose subject is drawn as a dashed edge (wave 2I-b); they have no `subject` compartment line. */
    val drawnSubjects: Set<String> = emptySet(),
    /** Ids of the definitions whose box is in the diagram (`diagram.elementIds`); an enum type outside shows its literals inline. */
    val drawnDefinitionIds: Set<String> = emptySet(),
) {
    public companion object {
        public const val MAX_COMPARTMENT_LINES: Int = 20
    }
}

public fun sysml2BddProjection(
    model: Sysml2Model,
    diagram: BdDiagram,
): BddProjection {
    val visible = diagram.elementIds.toSet()
    val edges = mutableListOf<BddEdge>()
    val hidden = mutableSetOf<String>()
    val actions = linkedMapOf<String, List<String>>()
    val flows = linkedMapOf<String, List<String>>()
    val defById = model.definitions.associateBy { it.id }

    for (def in model.definitions) {
        if (def.id !in visible || def !is PartDefinition) continue
        val ownPrefix = "${def.id}::"
        for (u in model.usages) {
            if (!u.id.startsWith(ownPrefix) || u.id.removePrefix(ownPrefix).contains("::")) continue
            when (u) {
                is PartUsage -> {
                    val target = u.definitionId
                    if (target !in visible || target == def.id || defById[target] == null) continue
                    val agg = u.isReference
                    hidden += u.id
                    val mult = u.multiplicity.toSpecForm()
                    edges +=
                        BddEdge(
                            id = (if (agg) "agg:" else "comp:") + u.id,
                            kind = if (agg) BddEdgeKind.Reference else BddEdgeKind.Composition,
                            sourceId = def.id,
                            targetId = target,
                            label = u.name,
                            endLabel = mult,
                        )
                }
                is dev.kuml.sysml2.FlowUsage -> hidden += u.id
                is ActionUsage -> {
                    hidden += u.id
                    actions[def.id] =
                        ((actions[def.id] ?: emptyList()) + u.name).take(BddProjection.MAX_COMPARTMENT_LINES)
                }
                else -> Unit
            }
        }
        // Flows: every flow property carried by a port of this block, e.g. `in fuel : Mass` (the effective direction
        // honours conjugation). There is no separate signal source in the metamodel, so no `signals` compartment exists.
        val lines = linkedSetOf<String>()
        for (p in model.usages.filterIsInstance<PortUsage>()) {
            if (!p.id.startsWith(ownPrefix) || p.id.removePrefix(ownPrefix).contains("::")) continue
            var portHasFlows = false
            for (fp in model.usages.filterIsInstance<FlowPropertyUsage>()) {
                if (!fp.id.startsWith("${p.definitionId}::")) continue
                portHasFlows = true
                val dir =
                    when (effectiveDir(p = p, fp = fp)) {
                        PortDirection.In -> "in"
                        PortDirection.Out -> "out"
                        PortDirection.InOut -> "inout"
                    }
                lines += "$dir ${p.name}.${fp.name} : ${defById[fp.definitionId]?.name ?: fp.definitionId}"
            }
            // The flow lines already carry the port name, so the plain port row would show the port twice.
            if (portHasFlows) hidden += p.id
        }
        if (lines.isNotEmpty()) flows[def.id] = lines.take(BddProjection.MAX_COMPARTMENT_LINES)
    }

    // Association: a connection definition (not itself shown) with two block-typed part features.
    for (cd in model.definitions.filterIsInstance<ConnectionDefinition>()) {
        if (cd.id in visible) continue
        val ends =
            model.usages
                .filterIsInstance<PartUsage>()
                .filter { it.id.startsWith("${cd.id}::") && it.definitionId in visible }
        if (ends.size != 2 || ends[0].definitionId == ends[1].definitionId) continue
        val a = ends[0]
        val b = ends[1]
        edges +=
            BddEdge(
                id = "link:${cd.id}",
                kind = BddEdgeKind.Association,
                sourceId = a.definitionId,
                targetId = b.definitionId,
                label = cd.name,
                endLabel = b.name,
            )
    }

    for (al in model.usages.filterIsInstance<AllocationUsage>()) {
        if (al.sourceId in visible && al.targetId in visible) {
            edges +=
                BddEdge(
                    id = if (al.id.startsWith("alloc:")) al.id else "alloc:${al.id}",
                    kind = BddEdgeKind.Allocation,
                    sourceId = al.sourceId,
                    targetId = al.targetId,
                    label = null,
                    endLabel = null,
                )
        }
    }
    // Wave 2I-b: the calcs of an analysis are compositions to their calculation definitions, the subject is a dashed
    // «subject» edge. Only edges whose ends are both in the diagram are drawn; everything else stays a compartment line.
    val drawnCalcs = linkedSetOf<String>()
    val drawnSubjects = linkedSetOf<String>()
    for (an in model.definitions.filterIsInstance<AnalysisCaseDefinition>()) {
        if (an.id !in visible) continue
        for (ref in an.calculations.take(Sysml2Limits.CALC_ENTRIES)) {
            if (ref.definitionId !in visible || ref.definitionId == an.id || defById[ref.definitionId] !is CalculationDefinition) continue
            drawnCalcs += "${an.id}::${ref.name}"
            edges +=
                BddEdge(
                    id = "comp:${an.id}::${ref.name}",
                    kind = BddEdgeKind.Composition,
                    sourceId = an.id,
                    targetId = ref.definitionId,
                    label = ref.name,
                    endLabel = null,
                )
        }
        val subject = an.subjectId
        if (subject != null && subject in visible && subject != an.id && defById[subject] != null) {
            drawnSubjects += an.id
            edges +=
                BddEdge(
                    id = "subject:${an.id}",
                    kind = BddEdgeKind.Subject,
                    sourceId = an.id,
                    targetId = subject,
                    label = "«subject»",
                    endLabel = null,
                )
        }
    }
    return BddProjection(
        edges = edges,
        hiddenFeatureIds = hidden,
        actionsByDef = actions,
        flowsByDef = flows,
        drawnCalcs = drawnCalcs,
        drawnSubjects = drawnSubjects,
        drawnDefinitionIds = visible,
    )
}

private fun effectiveDir(
    p: PortUsage,
    fp: FlowPropertyUsage,
): PortDirection =
    if (!p.isConjugated) {
        fp.direction
    } else {
        when (fp.direction) {
            PortDirection.In -> PortDirection.Out
            PortDirection.Out -> PortDirection.In
            PortDirection.InOut -> PortDirection.InOut
        }
    }
