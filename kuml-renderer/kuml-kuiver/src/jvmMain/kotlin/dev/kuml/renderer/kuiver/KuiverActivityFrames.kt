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
     * The drawable swimlanes by synthetic node ID, in plan and declaration order, at most [UmlActivity.MAX_PARTITIONS] per
     * plan and [UmlActivity.MAX_PER_DIAGRAM] plans (DoS guard); the first lane wins on a duplicate ID.
     */
    internal fun laneIndex(plans: List<UmlActivityFrameGeometry.Plan>): Map<String, LaneEntry> {
        val result = LinkedHashMap<String, LaneEntry>()
        for (plan in plans.take(UmlActivity.MAX_PER_DIAGRAM)) {
            for (lane in plan.lanes.take(UmlActivity.MAX_PARTITIONS)) {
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
