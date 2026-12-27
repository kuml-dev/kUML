package dev.kuml.core.model.layout

import kotlinx.serialization.Serializable

/** Main flow direction of a diagram, as written in a `layout { direction = Right }` block. */
@Serializable
public enum class LayoutFlow { Down, Right, Up, Left }

/**
 * Layout steering hints of one diagram (PAL wave 2B: one shared type for all diagram families).
 * Deliberately coarse: no pixel positions, no pairwise relative constraints — only the flow
 * direction, a column wrap, ordering of whole layers and two soft/hard size targets.
 *
 * The serialised form of the first five fields is identical to the former SysML 2 only spec,
 * the new fields are optional with defaults, so old JSON keeps decoding.
 *
 * @property direction main flow direction; `null` keeps the diagram type's default
 * @property wrapColumns at most this many nodes per layer; further nodes of the layer move to the next layers
 * @property sameLayer groups of element ids that are placed in the same layer
 * @property first element ids pinned to the first layer
 * @property last element ids pinned to the last layer
 * @property maxWidth hard upper bound of the diagram width in px
 * @property aspectRatio soft target for width / height
 * @property labelMaxWidth wrap width of edge labels in px (state machines only, 120..400, default 220)
 * @property showSubjectEdges requirement diagrams only (wave 2E-a): draw a «subject» edge for every `subjectRef`;
 *   `null` / `false` (the default) shows the subject as a text line in the card instead
 * @property actorSide use-case diagrams only (wave 2E-b): which side of the subject frame the actors stand on
 *   (`null` = [ActorSide.Auto])
 * @property boundaryDirection C4 container / component diagrams only (Nacharbeit 106): own flow direction of the boundary's
 *   members; applies only when no relationship crosses the boundary (`null` = the diagram direction)
 */
@Serializable
public data class LayoutSpec(
    val direction: LayoutFlow? = null,
    val wrapColumns: Int? = null,
    val sameLayer: List<List<String>> = emptyList(),
    val first: List<String> = emptyList(),
    val last: List<String> = emptyList(),
    val maxWidth: Int? = null,
    val aspectRatio: Double? = null,
    val labelMaxWidth: Int? = null,
    val showSubjectEdges: Boolean? = null,
    val actorSide: ActorSide? = null,
    val boundaryDirection: LayoutFlow? = null,
) {
    /** True if the spec carries no hint at all. */
    val isEmpty: Boolean
        get() =
            direction == null &&
                wrapColumns == null &&
                sameLayer.isEmpty() &&
                first.isEmpty() &&
                last.isEmpty() &&
                maxWidth == null &&
                aspectRatio == null &&
                labelMaxWidth == null &&
                showSubjectEdges == null &&
                actorSide == null &&
                boundaryDirection == null

    /** Merges [next] onto this spec: scalars of [next] win when set, lists are appended. */
    public fun mergedWith(next: LayoutSpec): LayoutSpec =
        LayoutSpec(
            direction = next.direction ?: direction,
            wrapColumns = next.wrapColumns ?: wrapColumns,
            sameLayer = sameLayer + next.sameLayer,
            first = first + next.first,
            last = last + next.last,
            maxWidth = next.maxWidth ?: maxWidth,
            aspectRatio = next.aspectRatio ?: aspectRatio,
            labelMaxWidth = next.labelMaxWidth ?: labelMaxWidth,
            showSubjectEdges = next.showSubjectEdges ?: showSubjectEdges,
            actorSide = next.actorSide ?: actorSide,
            boundaryDirection = next.boundaryDirection ?: boundaryDirection,
        )
}

/** The options of a `layout { }` block; used by the effect matrix and by diagnostics. */
public enum class LayoutOption {
    DIRECTION,
    WRAP_COLUMNS,
    SAME_LAYER,
    FIRST,
    LAST,
    MAX_WIDTH,
    ASPECT_RATIO,
    LABEL_MAX_WIDTH,
    SHOW_SUBJECT_EDGES,
    ACTOR_SIDE,
    BOUNDARY_DIRECTION,
}

/** Where the actors of a use-case diagram stand relative to the subject frame (wave 2E-b). */
@Serializable
public enum class ActorSide { Auto, Left, Right, Both }

/** Hard bounds for [LayoutSpec] values (DoS protection against hostile input). */
public object LayoutLimits {
    public const val WRAP_COLUMNS_MAX: Int = 32
    public const val GROUPS: Int = 32
    public const val IDS_PER_GROUP: Int = 64
    public const val MAX_WIDTH_MIN: Int = 200
    public const val MAX_WIDTH_MAX: Int = 20_000
    public const val LABEL_MAX_WIDTH_MIN: Int = 120
    public const val LABEL_MAX_WIDTH_MAX: Int = 400
    public const val ASPECT_MIN: Double = 0.1
    public const val ASPECT_MAX: Double = 10.0

    /** Pictures inside `1/IMPLICIT_FRAME .. IMPLICIT_FRAME` are never re-wrapped implicitly. */
    public const val IMPLICIT_FRAME: Double = 2.5
    public const val ASPECT_TOLERANCE: Double = 0.15
    public const val MAX_ITERATIONS: Int = 2

    /** Wave 2E-a group grid (requirement diagrams): gap between grid cells in px. */
    public const val GRID_GUTTER_PX: Float = 40f

    /** Gap between the block rail and the grid in px. */
    public const val RAIL_GAP_PX: Float = 48f

    /** Minimum gap between two blocks of the rail in px. */
    public const val RAIL_BLOCK_GAP_PX: Float = 24f

    /** Target width / height of the automatic column count when only `aspectRatio` / `maxWidth` is set. */
    public const val GRID_DEFAULT_ASPECT: Double = 1.6

    /** At most this many groups take part in the grid (matches the requirement checker's group limit). */
    public const val GRID_MAX_GROUPS: Int = 64
}

/** Diagnostic codes of the `layout { }` block. */
public object LayoutCodes {
    public const val NO_EFFECT: String = "KUML-LAYOUT-W001"
    public const val MAX_WIDTH_UNREACHED: String = "KUML-LAYOUT-W002"
    public const val ASPECT_UNREACHED: String = "KUML-LAYOUT-W003"
    public const val UNKNOWN_ID: String = "KUML-LAYOUT-W004"

    /** A label of a parametric diagram has no free spot and sits on its own line (PAL wave 2C-b3). */
    public const val LABEL_NO_FREE_SPOT: String = "KUML-LAYOUT-W005"

    /** An interruptible-region frame still overlaps a node that is not a member of it (PAL wave 2F). */
    public const val REGION_OVERLAP: String = "KUML-LAYOUT-W006"

    /** A requirement stands in two groups; only the first one in declaration order holds it (Nacharbeit 55). */
    public const val DUPLICATE_GROUP_MEMBERSHIP: String = "KUML-LAYOUT-W007"

    /**
     * A `first()` / `last()` pin sits on a node whose edges contradict it (a `last` node with outgoing edges, a `first` node
     * with incoming ones); the engine draws those edges against the flow direction (Nacharbeit 79). The pin is kept.
     */
    public const val LAYER_PIN_CONFLICT: String = "KUML-LAYOUT-W008"

    /**
     * `boundaryDirection` of a C4 diagram is ignored because a relationship crosses the boundary (the layered engine
     * cannot route it); the boundary keeps the diagram direction (Nacharbeit 106).
     */
    public const val BOUNDARY_DIRECTION_IGNORED: String = "KUML-LAYOUT-W009"

    /**
     * Requirement group grid: a `sameLayer` entry names ids that are not top-level groups (elements or nested groups); the grid
     * only places whole top-level groups in a row, so the entry is ignored (PAL Welle C2).
     */
    public const val SAME_LAYER_ACROSS_GROUPS_IGNORED: String = "KUML-LAYOUT-W010"

    /** Requirement group grid: a `first()` / `last()` pin names a nested group; only top-level groups can be pinned (PAL Welle C2). */
    public const val FIRST_LAST_NESTED_GROUP_IGNORED: String = "KUML-LAYOUT-W011"

    /**
     * Activity diagram with swimlanes: a layout hint the lane column pass does not honour (`wrapColumns`, `maxWidth`,
     * `aspectRatio`) is ignored, because the columns and with them the width are given by the lanes; one finding per
     * option (PAL Welle D2, X3).
     */
    public const val ACTIVITY_HINT_UNSUPPORTED: String = "KUML-LAYOUT-W012"

    /**
     * A transition label of a state machine has no free position: it keeps its best compromise and touches another label or a
     * foreign line (PAL Welle J2).
     */
    public const val STM_LABEL_NO_FREE_SPOT: String = "KUML-LAYOUT-W013"

    /**
     * The members of a `sameLayer` group do not share a layer in the finished layout: an edge between them, a path through
     * other nodes, or a `first()` / `last()` pin forces them apart. The layout is unchanged; the finding names the reason
     * (PAL Welle T).
     */
    public const val SAME_LAYER_NOT_HONOURED: String = "KUML-LAYOUT-W014"

    /**
     * Element layout hints (`col`/`row`, spans, `pinned`, relative placement) have no effect with the engine that lays
     * out the diagram, or in the way they were combined (UML-0021). The layout is unchanged.
     */
    public const val ELEMENT_HINT_IGNORED: String = "KUML-LAYOUT-W015"

    /**
     * An activity diagram declares partitions (swimlanes) that are not drawn (UML-0091): it nests activity frames, has
     * flows between frames or holds other elements next to several frames (several frames side by side each get their own
     * swimlanes, UML-0092). The layout is unchanged; the partitions stay in the model.
     */
    public const val ACTIVITY_PARTITIONS_NOT_DRAWN: String = "KUML-LAYOUT-W016"

    /**
     * An interruptible activity region is drawn as the bounding box of its member nodes, and the box also encloses a node
     * that is not a member (UML-0093). Happens when the members are not side by side, when a node belongs to two regions or
     * when the activity has swimlanes. The region is drawn anyway; the layout of the nodes is unchanged.
     */
    public const val ACTIVITY_REGION_NOT_ENCLOSED: String = "KUML-LAYOUT-W017"

    /**
     * A structured activity node is not drawn as a frame around its children, or only in part (UML-0093): the nesting is
     * deeper than four levels or has a cycle (the node is drawn flat, as an action), or the frame encloses a node that is
     * not its child, or the node has pins (they are not drawn on the frame). The layout of the nodes is unchanged.
     */
    public const val ACTIVITY_STRUCTURED_NOT_NESTED: String = "KUML-LAYOUT-W018"

    /**
     * An edge end at an expansion node could not be moved onto its cells (curved or empty route, or the region is drawn
     * flat because of depth or a cycle). The edge ends at the node or frame.
     */
    public const val ACTIVITY_EXPANSION_EDGE_NOT_SNAPPED: String = "KUML-LAYOUT-W019"
    public const val OUT_OF_RANGE: String = "KUML-LAYOUT-E001"

    /** Informational: a `sameLayer` of groups widens its row beyond the column count (wave 2E-a). Not an error. */
    public const val SAME_LAYER_WIDENS_ROW: String = "KUML-LAYOUT-I001"
}
