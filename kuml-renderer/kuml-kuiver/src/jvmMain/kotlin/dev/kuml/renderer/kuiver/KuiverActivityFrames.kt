package dev.kuml.renderer.kuiver

import dev.kuml.core.model.KumlElement
import dev.kuml.layout.bridge.uml.UmlActivityFrameGeometry
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlParameterNodeRole
import dev.kuml.uml.effectiveParameterRole

/**
 * UML-0081: activity frames in the Kuiver renderer. A frame is not a model element with a node of its own; the
 * adapter adds a synthetic Kuiver node per frame (ID `"<activityId>#activity-frame"`), in front of all element nodes,
 * so it is drawn below them and pans and zooms with them. These helpers are plain Kotlin and testable without Compose.
 */
internal object KuiverActivityFrames {
    /** Suffix of the synthetic Kuiver node ID of a frame. */
    internal const val FRAME_SUFFIX: String = "#activity-frame"

    internal fun frameNodeId(activity: UmlActivity): String = activity.id + FRAME_SUFFIX

    /** `true` if [plan] can be drawn: finite position, finite and positive size. */
    internal fun isDrawable(plan: UmlActivityFrameGeometry.Plan): Boolean {
        val r = plan.frame
        return r.origin.x.isFinite() &&
            r.origin.y.isFinite() &&
            r.size.width.isFinite() &&
            r.size.height.isFinite() &&
            r.size.width > 0f &&
            r.size.height > 0f
    }

    /** The drawable plans by synthetic node ID, outer before inner, at most [UmlActivity.MAX_PER_DIAGRAM]; first plan wins on a duplicate ID. */
    internal fun index(plans: List<UmlActivityFrameGeometry.Plan>): Map<String, UmlActivityFrameGeometry.Plan> {
        val result = LinkedHashMap<String, UmlActivityFrameGeometry.Plan>()
        for (plan in plans.take(UmlActivity.MAX_PER_DIAGRAM)) {
            if (isDrawable(plan)) result.putIfAbsent(frameNodeId(plan.activity), plan)
        }
        return result
    }

    /** The frame plan for a Kuiver node ID, or `null` when the ID is not a frame (then the element dispatch applies). */
    internal fun lookup(
        kuiverNodeId: String,
        index: Map<String, UmlActivityFrameGeometry.Plan>,
    ): UmlActivityFrameGeometry.Plan? = if (kuiverNodeId.endsWith(FRAME_SUFFIX)) index[kuiverNodeId] else null

    /** Suffix of the synthetic Kuiver node ID of a swimlane (UML-0091): `"<activityId>#lane:<partitionId>"`. */
    internal const val LANE_SUFFIX: String = "#lane:"

    internal fun laneNodeId(
        activity: UmlActivity,
        partitionId: String,
    ): String = activity.id + LANE_SUFFIX + partitionId

    /** Bands per plan: every partition is one band, a super partition may add a column for its own nodes. */
    private const val MAX_LANE_BANDS: Int = 2 * UmlActivity.MAX_PARTITIONS

    /** `true` if [lane] can be drawn: finite position, finite and positive size and header height. */
    internal fun isDrawable(lane: UmlActivityFrameGeometry.LaneBand): Boolean {
        val r = lane.rect
        return r.origin.x.isFinite() &&
            r.origin.y.isFinite() &&
            r.size.width.isFinite() &&
            r.size.height.isFinite() &&
            r.size.width > 0f &&
            r.size.height > 0f &&
            lane.headerHeight.isFinite()
    }

    /** One swimlane with the frame plan it belongs to. */
    internal class LaneEntry(
        val plan: UmlActivityFrameGeometry.Plan,
        val lane: UmlActivityFrameGeometry.LaneBand,
    )

    /**
     * The drawable swimlanes by synthetic node ID, in plan and declaration order, at most twice [UmlActivity.MAX_PARTITIONS]
     * (bands and own columns) per plan and [UmlActivity.MAX_PER_DIAGRAM] plans (DoS guard); the first lane wins on a duplicate ID.
     */
    internal fun laneIndex(plans: List<UmlActivityFrameGeometry.Plan>): Map<String, LaneEntry> {
        val result = LinkedHashMap<String, LaneEntry>()
        for (plan in plans.take(UmlActivity.MAX_PER_DIAGRAM)) {
            for (lane in plan.lanes.take(MAX_LANE_BANDS)) {
                if (isDrawable(
                        lane,
                    )
                ) {
                    result.putIfAbsent(laneNodeId(activity = plan.activity, partitionId = lane.id), LaneEntry(plan = plan, lane = lane))
                }
            }
        }
        return result
    }

    /** The lane for a Kuiver node ID, or `null` when the ID is not a lane. */
    internal fun lookupLane(
        kuiverNodeId: String,
        index: Map<String, LaneEntry>,
    ): LaneEntry? = if (kuiverNodeId.contains(LANE_SUFFIX)) index[kuiverNodeId] else null

    /** Suffix of the synthetic Kuiver node ID of an interruptible region (UML-0093): `"<activityId>#region:<regionId>"`. */
    internal const val REGION_SUFFIX: String = "#region:"

    /** Suffix of the synthetic Kuiver node ID of the bolt of an interrupting edge (UML-0093): `"<activityId>#bolt:<edgeId>"`. */
    internal const val BOLT_SUFFIX: String = "#bolt:"

    internal fun regionNodeId(
        activity: UmlActivity,
        regionId: String,
    ): String = activity.id + REGION_SUFFIX + regionId

    internal fun boltNodeId(
        activity: UmlActivity,
        edgeId: String,
    ): String = activity.id + BOLT_SUFFIX + edgeId

    private fun finite(r: dev.kuml.layout.Rect): Boolean =
        r.origin.x.isFinite() &&
            r.origin.y.isFinite() &&
            r.size.width.isFinite() &&
            r.size.height.isFinite() &&
            r.size.width > 0f &&
            r.size.height > 0f

    /** The drawable regions by synthetic node ID, in plan and declaration order, at most [UmlActivity.MAX_REGIONS] per plan. */
    internal fun regionIndex(plans: List<UmlActivityFrameGeometry.Plan>): Map<String, UmlActivityFrameGeometry.RegionBand> {
        val result = LinkedHashMap<String, UmlActivityFrameGeometry.RegionBand>()
        for (plan in plans.take(UmlActivity.MAX_PER_DIAGRAM)) {
            for (region in plan.regions.take(UmlActivity.MAX_REGIONS)) {
                if (finite(region.rect)) result.putIfAbsent(regionNodeId(activity = plan.activity, regionId = region.id), region)
            }
        }
        return result
    }

    /** The drawable structured nodes by the ID of the element (the Kuiver node of the element carries the frame), outer before inner. */
    internal fun structuredIndex(plans: List<UmlActivityFrameGeometry.Plan>): Map<String, UmlActivityFrameGeometry.StructuredBand> {
        val result = LinkedHashMap<String, UmlActivityFrameGeometry.StructuredBand>()
        for (plan in plans.take(UmlActivity.MAX_PER_DIAGRAM)) {
            for (s in plan.structured.take(MAX_STRUCTURED)) {
                if (finite(s.rect) && s.headerHeight.isFinite()) result.putIfAbsent(s.id, s)
            }
        }
        return result
    }

    /** The bolts by synthetic node ID, at most [MAX_BOLTS] per plan; finite centres only. */
    internal fun boltIndex(plans: List<UmlActivityFrameGeometry.Plan>): Map<String, UmlActivityFrameGeometry.InterruptMark> {
        val result = LinkedHashMap<String, UmlActivityFrameGeometry.InterruptMark>()
        for (plan in plans.take(UmlActivity.MAX_PER_DIAGRAM)) {
            for (m in plan.interrupts.take(MAX_BOLTS)) {
                if (m.center.x.isFinite() &&
                    m.center.y.isFinite()
                ) {
                    result.putIfAbsent(boltNodeId(activity = plan.activity, edgeId = m.edgeId), m)
                }
            }
        }
        return result
    }

    internal fun lookupRegion(
        kuiverNodeId: String,
        index: Map<String, UmlActivityFrameGeometry.RegionBand>,
    ): UmlActivityFrameGeometry.RegionBand? = if (kuiverNodeId.contains(REGION_SUFFIX)) index[kuiverNodeId] else null

    internal fun lookupBolt(
        kuiverNodeId: String,
        index: Map<String, UmlActivityFrameGeometry.InterruptMark>,
    ): UmlActivityFrameGeometry.InterruptMark? = if (kuiverNodeId.contains(BOLT_SUFFIX)) index[kuiverNodeId] else null

    private const val MAX_STRUCTURED: Int = 1024
    private const val MAX_BOLTS: Int = 1024

    /** All parameters of the activities in [elements] by parameter ID (first wins). */
    internal fun parameters(elements: List<KumlElement>): Map<String, UmlParameter> {
        val result = HashMap<String, UmlParameter>()
        for (activity in elements.filterIsInstance<UmlActivity>()) {
            for (p in activity.parameters) result.putIfAbsent(p.id, p)
        }
        return result
    }

    /** Accessibility text of a parameter node: `input parameter <name>`, `output parameter <name>`, or `parameter <name>` without a known parameter. */
    internal fun parameterDescription(
        node: UmlActivityNode,
        parameters: Map<String, UmlParameter>,
    ): String {
        val parameter = node.parameterId?.let { parameters[it] }
        if (parameter == null && node.parameterRole == null) return "parameter ${node.name}"
        return when (node.effectiveParameterRole(parameter)) {
            UmlParameterNodeRole.INPUT -> "input parameter ${node.name}"
            UmlParameterNodeRole.OUTPUT -> "output parameter ${node.name}"
        }
    }
}
