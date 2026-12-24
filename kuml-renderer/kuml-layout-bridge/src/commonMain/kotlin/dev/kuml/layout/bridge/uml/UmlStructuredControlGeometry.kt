package dev.kuml.layout.bridge.uml

import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlPinDirection

/**
 * Geometry and text of the three structured control nodes of wave D7 (conditional, loop, sequence node): a structured frame
 * (as [UmlActivityFrameGeometry.StructuredBand]) with a keyword line (`«conditional»`, `«loop»`, `«sequence»`) and the UML
 * flags in braces (only when `true`), optional loop variable line (`vars: a, b`), section bands separated by a thin line
 * (`[n] test`, `[n] body`, `setup`, `test`, `body`) and, for a sequence node, a numbered badge at the top left of each child.
 * The keywords and the section labels are a kUML presentation, not UML notation. One place for layout, SVG, LaTeX and Kuiver.
 */
public object UmlStructuredControlGeometry {
    /** Height of the label row of a section. */
    public const val SECTION_LABEL_H: Float = 14f

    /** Inner padding of a section. */
    public const val SECTION_PAD: Float = 8f

    /** Smallest height of a section. */
    public const val SECTION_MIN_H: Float = 40f

    /** Smallest width of a section. */
    public const val SECTION_MIN_W: Float = 80f

    /** Stroke width of a section divider. */
    public const val SECTION_DIVIDER: Float = 1f

    /** Stroke width of the divider before a further clause. */
    public const val CLAUSE_DIVIDER: Float = 1.5f

    /** Diameter of the ordinal badge of a sequence child. */
    public const val BADGE_DIAMETER: Float = 14f

    /** Distance of the badge from the top left corner of its child. */
    public const val BADGE_OFFSET: Float = 4f

    /** Edge length of the decider pin diamond. */
    public const val DECIDER_PIN_SIZE: Float = 10f

    /** Smallest edge length of the invisible hit area of a pin or badge (desktop). */
    public const val HIT_AREA_MIN: Float = 24f

    /** Height of the loop variable line. */
    public const val VARS_LINE_H: Float = 14f

    /** Longest loop variable line (characters). */
    public const val MAX_VARS_CHARS: Int = 48

    /** Edge length of a pin square on the frame border. */
    public const val FRAME_PIN_SIZE: Float = 10f

    /** Extra left room of a sequence frame for the badges. */
    public const val BADGE_LEFT_ROOM: Float = 6f

    /** The ID prefix of the layout-only ordering edges. */
    public const val ORDER_EDGE_PREFIX: String = "kuml-order::"

    private const val MAX_SECTION_TOTAL = 16 * 2 + 3

    /** The keyword of [kind] with guillemets; empty for other kinds. */
    public fun keyword(kind: UmlActivityNodeKind): String =
        when (kind) {
            UmlActivityNodeKind.CONDITIONAL_NODE -> "«conditional»"
            UmlActivityNodeKind.LOOP_NODE -> "«loop»"
            UmlActivityNodeKind.SEQUENCE_NODE -> "«sequence»"
            else -> ""
        }

    /** The `data-kuml-action` attribute value of [kind]; empty for other kinds. */
    public fun dataAttribute(kind: UmlActivityNodeKind): String =
        when (kind) {
            UmlActivityNodeKind.CONDITIONAL_NODE -> "conditional-node"
            UmlActivityNodeKind.LOOP_NODE -> "loop-node"
            UmlActivityNodeKind.SEQUENCE_NODE -> "sequence-node"
            else -> ""
        }

    /** The UML flags that are `true`, in braces (`{determinate, assured}`, `{test first}`); empty if none. */
    public fun flags(node: UmlActivityNode): String {
        val parts =
            when (node.kind) {
                UmlActivityNodeKind.CONDITIONAL_NODE ->
                    listOfNotNull("determinate".takeIf { node.isDeterminate }, "assured".takeIf { node.isAssured })
                UmlActivityNodeKind.LOOP_NODE -> listOfNotNull("test first".takeIf { node.isTestedFirst })
                else -> emptyList()
            }
        return if (parts.isEmpty()) "" else parts.joinToString(prefix = "{", postfix = "}", separator = ", ")
    }

    /** The first header line: keyword and, if there are flags, the flags. */
    public fun headerKeyword(node: UmlActivityNode): String = (keyword(node.kind) + " " + flags(node)).trim()

    /** The loop variable line `vars: a, b` (names of the input pins), shortened to [MAX_VARS_CHARS]; empty without variables. */
    public fun varsLine(node: UmlActivityNode): String {
        if (node.kind != UmlActivityNodeKind.LOOP_NODE) return ""
        val names = node.pins.filter { it.direction == UmlPinDirection.IN }.map { it.name }
        if (names.isEmpty()) return ""
        val text = "vars: " + names.joinToString(", ")
        return if (text.length <= MAX_VARS_CHARS) text else text.take(MAX_VARS_CHARS - 1) + "…"
    }

    /** Extra room above the children of a frame of [node] (section label row, variable line); 0 for other nodes. */
    public fun topExtra(node: UmlActivityNode): Float =
        if (!node.kind.isControl()) {
            0f
        } else {
            SECTION_LABEL_H + if (varsLine(node).isEmpty()) 0f else VARS_LINE_H
        }

    /** Extra room at the left of the children of a frame of [node]; the badges of a sequence node sit there. */
    public fun leftExtra(node: UmlActivityNode): Float = if (node.kind == UmlActivityNodeKind.SEQUENCE_NODE) BADGE_LEFT_ROOM else 0f

    /** One section of a structured control node: [memberIds] in declaration order, [label] as drawn, [title] as tooltip. */
    public data class Section(
        public val id: String,
        public val label: String,
        public val title: String,
        public val memberIds: List<String>,
        /** `true` for the first section of a clause after the first (a heavier divider is drawn before it). */
        public val clauseStart: Boolean,
    )

    /** The sections of [node] in flow order; empty for a sequence node and for other kinds. At most [MAX_SECTION_TOTAL]. */
    public fun sections(node: UmlActivityNode): List<Section> =
        when (node.kind) {
            UmlActivityNodeKind.CONDITIONAL_NODE ->
                node.clauses
                    .take(16)
                    .withIndex()
                    .flatMap { (i, c) ->
                        val n = i + 1
                        listOf(
                            Section(
                                id = "${node.id}#s$n.test",
                                label = "[$n] test",
                                title = "Clause $n, test",
                                memberIds = c.testNodeIds,
                                clauseStart =
                                    i > 0,
                            ),
                            Section(
                                id = "${node.id}#s$n.body",
                                label = "[$n] body",
                                title = "Clause $n, body",
                                memberIds = c.bodyNodeIds,
                                clauseStart = false,
                            ),
                        )
                    }.take(MAX_SECTION_TOTAL)
            UmlActivityNodeKind.LOOP_NODE -> {
                val setup =
                    Section(
                        id = "${node.id}#setup",
                        label = "setup",
                        title = "Loop setup",
                        memberIds = node.setupNodeIds,
                        clauseStart = false,
                    )
                val test =
                    Section(id = "${node.id}#test", label = "test", title = "Loop test", memberIds = node.testNodeIds, clauseStart = false)
                val body =
                    Section(id = "${node.id}#body", label = "body", title = "Loop body", memberIds = node.bodyNodeIds, clauseStart = false)
                if (node.isTestedFirst) listOf(setup, test, body) else listOf(setup, body, test)
            }
            else -> emptyList()
        }

    /** The children of the sequence [node] in execution order that exist in [childIds], without duplicates. */
    public fun sequenceOrder(
        node: UmlActivityNode,
        childIds: Set<String>,
    ): List<String> =
        node.executableNodeIds
            .take(64)
            .filter { it in childIds }
            .distinct()

    /** The IDs of all decider pins of [nodes] (clause deciders and loop deciders); drawn as a diamond. */
    public fun deciderPinIds(nodes: Collection<UmlActivityNode>): Set<String> {
        val out = HashSet<String>()
        for (n in nodes) {
            if (n.kind == UmlActivityNodeKind.CONDITIONAL_NODE) n.clauses.take(16).forEach { out += it.deciderPinId }
            if (n.kind == UmlActivityNodeKind.LOOP_NODE) n.deciderPinId?.let { out += it }
        }
        return out
    }

    /** The IDs of the pins that are not drawn on the border: the loop variable output pins of loop nodes. */
    public fun hiddenPinIds(nodes: Collection<UmlActivityNode>): Set<String> =
        nodes.filter { it.kind == UmlActivityNodeKind.LOOP_NODE }.flatMap { it.loopVariablePinIds.take(32) }.toSet()

    /**
     * Edges that only exist for the layout: they keep the sections of a conditional or loop node, and the children of a
     * sequence node, in their order along the flow. They are never drawn (the renderers draw the edges of the model).
     * [entry] and [exit] map a child that is itself a frame to its first and last inner node.
     */
    public fun orderingEdges(
        clusters: Map<String, List<String>>,
        byId: Map<String, UmlActivityNode>,
        existing: List<UmlActivityEdge>,
        entry: (String) -> String,
        exit: (String) -> String,
    ): List<UmlActivityEdge> {
        val out = ArrayList<UmlActivityEdge>()
        val linked = existing.mapTo(HashSet()) { it.sourceId to it.targetId }
        for ((id, kids) in clusters) {
            val node = byId[id] ?: continue
            if (!node.kind.isControl()) continue
            val kidSet = kids.toSet()
            val groups: List<List<String>> =
                if (node.kind == UmlActivityNodeKind.SEQUENCE_NODE) {
                    sequenceOrder(node = node, childIds = kidSet).map { listOf(it) }
                } else {
                    sections(node).map { s -> s.memberIds.take(64).filter { it in kidSet } }.filter { it.isNotEmpty() }
                }
            for (i in 0 until groups.size - 1) {
                val from = exit(groups[i].last())
                val to = entry(groups[i + 1].first())
                if (from == to || (from to to) in linked) continue
                out += UmlActivityEdge(id = "$ORDER_EDGE_PREFIX$id::${out.size}", sourceId = from, targetId = to)
            }
        }
        return out
    }

    private fun UmlActivityNodeKind.isControl(): Boolean =
        this == UmlActivityNodeKind.CONDITIONAL_NODE || this == UmlActivityNodeKind.LOOP_NODE || this == UmlActivityNodeKind.SEQUENCE_NODE
}
