package dev.kuml.layout.bridge.bpmn

import dev.kuml.bpmn.model.BpmnCollaboration
import dev.kuml.bpmn.model.BpmnEvent
import dev.kuml.bpmn.model.BpmnLane
import dev.kuml.bpmn.model.BpmnModel
import dev.kuml.bpmn.model.BpmnParticipant
import dev.kuml.bpmn.model.BpmnProcess
import dev.kuml.bpmn.model.CollaborationDiagram
import dev.kuml.bpmn.model.EventPosition
import dev.kuml.bpmn.model.SequenceFlow
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.GroupId
import dev.kuml.layout.GroupLayout
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTimedValue

/** Wave L1b: the refinement stays fast for hostile diagrams (many events in many nested lanes). */
class BpmnLayoutRefinementLimitsTest :
    FunSpec({
        fun rect(
            x: Float,
            y: Float,
            w: Float,
            h: Float,
        ) = Rect(origin = Point(x = x, y = y), size = Size(width = w, height = h))

        /** One pool with [stacks] towers of [depth] nested lanes; [events] chained events spread over the innermost ones. */
        fun refineNested(
            events: Int,
            stacks: Int,
            depth: Int,
        ) {
            val laneHeight = 200f
            val width = 200f + events * 60f
            val groups = LinkedHashMap<GroupId, GroupLayout>()
            val nodes = LinkedHashMap<NodeId, NodeLayout>()
            val flowNodes =
                (0 until events).map { BpmnEvent(id = "e$it", name = "Event number $it", position = EventPosition.INTERMEDIATE) }
            val flows = (1 until events).map { SequenceFlow(id = "f$it", sourceRef = "e${it - 1}", targetRef = "e$it") }
            groups[GroupId("p")] = GroupLayout(bounds = rect(0f, 0f, width, stacks * laneHeight))

            fun lane(
                stack: Int,
                level: Int,
            ): BpmnLane {
                val id = "l$stack-$level"
                val inset = level.toFloat()
                groups[GroupId(id)] =
                    GroupLayout(bounds = rect(30f + inset, stack * laneHeight + inset, width - 30f - 2 * inset, laneHeight - 2 * inset))
                val inner = level == depth - 1
                return BpmnLane(
                    id = id,
                    flowNodeRefs = if (inner) (stack until events step stacks).map { "e$it" } else emptyList(),
                    childLanes = if (inner) emptyList() else listOf(lane(stack = stack, level = level + 1)),
                )
            }
            val lanes = (0 until stacks).map { lane(stack = it, level = 0) }
            for (i in 0 until events) {
                nodes[NodeId("e$i")] = NodeLayout(bounds = rect(100f + i * 60f, (i % stacks) * laneHeight + 80f, 36f, 56f))
            }
            val edges =
                (1 until events).associate {
                    val from = nodes.getValue(NodeId("e${it - 1}")).bounds
                    val to = nodes.getValue(NodeId("e$it")).bounds
                    EdgeId("f$it") to
                        EdgeRoute.Direct(
                            source = Point(x = from.origin.x + 36f, y = from.origin.y + 18f),
                            target = Point(x = to.origin.x, y = to.origin.y + 18f),
                        )
                }
            val model =
                BpmnModel(
                    name = "m",
                    processes = listOf(BpmnProcess(id = "proc", flowNodes = flowNodes, sequenceFlows = flows)),
                    collaborations =
                        listOf(
                            BpmnCollaboration(
                                id = "c",
                                participants = listOf(BpmnParticipant(id = "p", name = "P", processRef = "proc", lanes = lanes)),
                            ),
                        ),
                )
            val diagram = CollaborationDiagram(name = "d", collaborationId = "c")
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = null,
                    canvas = Size(width = width, height = stacks * laneHeight),
                    nodes = nodes,
                    edges = edges,
                    groups = groups,
                )

            val (once, elapsed) =
                measureTimedValue { BpmnLayoutRefinement.refineCollaboration(model = model, diagram = diagram, layout = layout) }
            (elapsed < 30.seconds) shouldBe true
            once.nodes.values.count { BpmnLayoutRefinement.NODE_LABEL_KEY in it.labels } shouldBe events
            BpmnLayoutRefinement.refineCollaboration(model = model, diagram = diagram, layout = once) shouldBe once
        }

        test("400 events in 401 nested containers are refined quickly") {
            refineNested(events = 400, stacks = 20, depth = 20)
        }

        test("400 events in 801 nested containers are refined quickly") {
            refineNested(events = 400, stacks = 20, depth = 40)
        }

        test("a diagram just inside the limits is refined quickly") {
            refineNested(events = 200, stacks = 12, depth = 15)
        }

        test("a long flat diagram above the work limit is refined quickly") {
            refineNested(events = 1000, stacks = 20, depth = 1)
        }
    })
