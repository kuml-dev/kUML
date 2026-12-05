package dev.kuml.layout.bridge

import dev.kuml.core.model.layout.LayoutCodes
import dev.kuml.layout.LayoutCapabilities
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutGraph
import dev.kuml.layout.LayoutNode
import dev.kuml.layout.NodeHints
import dev.kuml.layout.NodeId
import dev.kuml.layout.RelativeConstraint

/**
 * UML-0021: reports element layout hints that have no effect (`KUML-LAYOUT-W015`). It only reads the graph, the layout
 * itself is not changed.
 *
 * Only the hints an author can write count: `gridCol`, `gridRow`, spans other than 1, `pinned` and `relative`. The
 * hints the bridges set themselves (`rail`, `initialState`, `bandable`, layer hints) never warn.
 */
public object ElementLayoutHintCheck {
    private const val GRID_ENGINE = "kuml.grid"
    private const val MAX_IDS = 10

    /** One warning per reason (never an error); empty when every element hint of [graph] is honoured. */
    public fun findings(
        graph: LayoutGraph,
        engineId: LayoutEngineId,
        capabilities: LayoutCapabilities,
        kind: SpecDiagramKind,
    ): List<LayoutSpecFinding> {
        if (graph.nodes.none { hasElementHints(it.hints) }) return emptyList()
        val out = mutableListOf<LayoutSpecFinding>()
        if (!capabilities.respectsGridHints || !capabilities.respectsRelativeConstraints) {
            out += listOfNotNull(unsupported(graph = graph, engineId = engineId, capabilities = capabilities, kind = kind))
        }
        if (engineId.value == GRID_ENGINE) out += gridFindings(graph = graph, kind = kind)
        return out
    }

    /** `true` when [hints] carries at least one hint an author can write on an element. */
    public fun hasElementHints(hints: NodeHints): Boolean =
        hints.gridCol != null ||
            hints.gridRow != null ||
            hints.gridColSpan != 1 ||
            hints.gridRowSpan != 1 ||
            hints.pinned ||
            hints.relative.isNotEmpty()

    private fun unsupported(
        graph: LayoutGraph,
        engineId: LayoutEngineId,
        capabilities: LayoutCapabilities,
        kind: SpecDiagramKind,
    ): LayoutSpecFinding? {
        val grid = !capabilities.respectsGridHints
        val relative = !capabilities.respectsRelativeConstraints
        val colRow = { h: NodeHints -> grid && (h.gridCol != null || h.gridRow != null) }
        val span = { h: NodeHints -> grid && (h.gridColSpan != 1 || h.gridRowSpan != 1) }
        val pinned = { h: NodeHints -> grid && h.pinned }
        val rel = { h: NodeHints -> relative && h.relative.isNotEmpty() }
        val affected = graph.nodes.filter { colRow(it.hints) || span(it.hints) || pinned(it.hints) || rel(it.hints) }
        if (affected.isEmpty()) return null
        val kinds =
            listOfNotNull(
                "col/row".takeIf { affected.any { colRow(it.hints) } },
                "colSpan/rowSpan".takeIf { affected.any { span(it.hints) } },
                "pinned".takeIf { affected.any { pinned(it.hints) } },
                "relative".takeIf { affected.any { rel(it.hints) } },
            ).joinToString(", ")
        val ids = idList(affected.map { it.id })
        if (kind == SpecDiagramKind.C4) {
            return warning(
                "C4 diagrams are always laid out with '${engineId.value}', which ignores element layout hints " +
                    "($kinds) on: $ids; there is currently no way to have them honoured.",
            )
        }
        val pinnedNote = if (affected.any { pinned(it.hints) }) " pinned alone has no effect; set col and row." else ""
        return warning(
            "layout engine '${engineId.value}' ignores element layout hints ($kinds) on: $ids. To have them honoured " +
                "use layoutEngine = \"$GRID_ENGINE\" in the diagram (where the diagram offers it, else render with " +
                "--layout grid); $GRID_ENGINE needs col and row together, and a relative hint needs its referenced " +
                "element placed by col and row.$pinnedNote",
        )
    }

    /** The parts of the hints `kuml.grid` does not honour, mirroring the order of its placement. */
    private fun gridFindings(
        graph: LayoutGraph,
        kind: SpecDiagramKind,
    ): List<LayoutSpecFinding> {
        // Class diagrams take classifiers without a relationship out of the graph before the engine runs.
        val split = if (kind == SpecDiagramKind.UML_CLASS) UmlEdgelessBand.split(graph) else null
        val nodes = split?.first?.nodes ?: graph.nodes
        val band = split?.second?.filter { hasElementHints(it.hints) }.orEmpty()

        fun placedByHint(n: LayoutNode) = n.hints.gridCol != null && n.hints.gridRow != null
        val partial = nodes.filter { (it.hints.gridCol == null) != (it.hints.gridRow == null) }
        val pinned = nodes.filter { it.hints.pinned && !placedByHint(it) }
        val shadowed = nodes.filter { placedByHint(it) && it.hints.relative.isNotEmpty() }

        val placed = nodes.filter { placedByHint(it) }.mapTo(HashSet()) { it.id }
        val unanchored = mutableListOf<NodeId>()
        for (node in nodes.filter { it.id !in placed && it.hints.relative.isNotEmpty() }.sortedBy { it.id.value }) {
            if (node.hints.relative.any { anchorOf(it) !in placed }) unanchored += node.id
            placed += node.id
        }

        fun finding(
            ids: List<NodeId>,
            reason: String,
        ): LayoutSpecFinding? = if (ids.isEmpty()) null else warning("$reason: ${idList(ids)}.")

        return listOfNotNull(
            finding(
                ids = band.map { it.id },
                reason =
                    "element layout hints are ignored on an element that has no relationship and is drawn in the band " +
                        "below the diagram",
            ),
            finding(
                ids = partial.map { it.id },
                reason = "layout engine '$GRID_ENGINE' needs both col and row; a single one is ignored on",
            ),
            finding(ids = pinned.map { it.id }, reason = "pinned alone has no effect; set col and row. Ignored on"),
            finding(
                ids = shadowed.map { it.id },
                reason = "relative layout hints are ignored on elements that already have col and row",
            ),
            finding(
                ids = unanchored,
                reason =
                    "a relative layout hint has no effect because the referenced element is not placed before it " +
                        "(give the referenced element col and row); affected",
            ),
        )
    }

    private fun anchorOf(constraint: RelativeConstraint): NodeId =
        when (constraint) {
            is RelativeConstraint.Above -> constraint.other
            is RelativeConstraint.Below -> constraint.other
            is RelativeConstraint.LeftOf -> constraint.other
            is RelativeConstraint.RightOf -> constraint.other
            is RelativeConstraint.SameRowAs -> constraint.other
            is RelativeConstraint.SameColAs -> constraint.other
        }

    private fun idList(ids: List<NodeId>): String {
        val shown = ids.take(MAX_IDS).joinToString(", ") { it.value }
        return if (ids.size > MAX_IDS) "$shown and ${ids.size - MAX_IDS} more" else shown
    }

    private fun warning(message: String): LayoutSpecFinding =
        LayoutSpecFinding(code = LayoutCodes.ELEMENT_HINT_IGNORED, message = message, isError = false)
}
