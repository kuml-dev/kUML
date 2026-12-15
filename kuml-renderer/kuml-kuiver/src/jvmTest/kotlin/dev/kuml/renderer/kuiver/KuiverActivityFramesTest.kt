package dev.kuml.renderer.kuiver

import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.uml.UmlActivityFrameGeometry
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlParameterNodeRole
import dev.kuml.uml.UmlTypeRef
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlin.test.Test

/** UML-0081: activity frames and parameter nodes in the Kuiver renderer (adapter, lookup, descriptions). */
class KuiverActivityFramesTest {
    private fun box(
        x: Float,
        y: Float = 10f,
    ) = NodeLayout(bounds = Rect(origin = Point(x = x, y = y), size = Size(width = 100f, height = 40f)))

    private fun layoutOf(vararg nodes: Pair<String, NodeLayout>) =
        LayoutResult(
            engineId = LayoutEngineId("test"),
            seed = 1L,
            canvas = Size(width = 800f, height = 300f),
            nodes = nodes.associate { NodeId(it.first) to it.second },
            edges = mapOf(EdgeId("e") to EdgeRoute.Direct(source = Point(x = 100f, y = 30f), target = Point(x = 200f, y = 30f))),
            groups = emptyMap(),
        )

    private fun param(
        activity: String,
        name: String,
        direction: ParameterDirection = ParameterDirection.IN,
    ) = UmlParameter(id = "$activity.$name", name = name, type = UmlTypeRef(name = "T"), direction = direction)

    private fun pnode(
        id: String,
        activity: String,
        name: String,
        role: UmlParameterNodeRole? = null,
    ) = UmlActivityNode(
        id = id,
        name = name,
        kind = UmlActivityNodeKind.ACTIVITY_PARAMETER,
        parameterId = "$activity.$name",
        parameterRole = role,
    )

    private fun action(
        id: String,
        owner: String? = null,
    ) = UmlActivityNode(id = id, name = id, kind = UmlActivityNodeKind.ACTION, ownerActivityId = owner)

    private fun fit(
        layout: LayoutResult,
        vararg elements: dev.kuml.core.model.KumlElement,
    ) = UmlActivityFrameGeometry.fitAuto(layout = layout, elements = elements.toList(), padding = 0f, frameInsetPx = 0f)!!

    private fun centreX(
        layout: LayoutResult,
        id: String,
    ) = layout.nodes
        .getValue(NodeId(id))
        .bounds
        .let { it.origin.x + it.size.width / 2f }

    @Test
    fun `without frames the adapter output is exactly the old one`() {
        val layout = layoutOf("A" to box(x = 0f), "B" to box(x = 200f), "C" to box(x = 400f))
        val plain = KuiverGraphAdapter.toKuiver(layoutResult = layout)
        val withEmpty = KuiverGraphAdapter.toKuiver(layoutResult = layout, frames = emptyList())
        plain.nodes.keys.toList() shouldBe listOf("A", "B", "C")
        withEmpty.nodes.keys.toList() shouldBe plain.nodes.keys.toList()
        withEmpty.nodes.values.map { it.position to it.dimensions } shouldBe plain.nodes.values.map { it.position to it.dimensions }
    }

    @Test
    fun `legacy frame is the first node and the parameters sit at the fitted layout positions`() {
        val act =
            UmlActivity(
                id = "act",
                name = "Process",
                parameters =
                    listOf(
                        param(activity = "act", name = "in"),
                        param(activity = "act", name = "out", direction = ParameterDirection.OUT),
                    ),
            )
        val fit =
            fit(
                layout = layoutOf("pin" to box(x = 0f), "pout" to box(x = 600f), "a" to box(x = 300f)),
                act,
                pnode(id = "pin", activity = "act", name = "in"),
                pnode(id = "pout", activity = "act", name = "out"),
                action(id = "a"),
            )
        fit.plans.size shouldBe 1
        val kuiver = KuiverGraphAdapter.toKuiver(layoutResult = fit.layout, frames = fit.plans)
        kuiver.nodes.keys.first() shouldBe "act#activity-frame"
        kuiver.nodes.size shouldBe 4
        val frame = kuiver.nodes.getValue("act#activity-frame")
        frame.dimensions!!.width.value shouldBe
            fit.plans[0]
                .frame.size.width
        frame.dimensions!!.height.value shouldBe
            fit.plans[0]
                .frame.size.height
        frame.position!!.x.value shouldBe
            fit.plans[0]
                .frame.origin.x
        val pinBounds =
            fit.layout.nodes
                .getValue(NodeId("pin"))
                .bounds
        kuiver.nodes
            .getValue("pin")
            .position!!
            .x.value shouldBe pinBounds.origin.x
        kuiver.nodes
            .getValue("pin")
            .position!!
            .y.value shouldBe pinBounds.origin.y
    }

    @Test
    fun `two top-level frames and a nested one come first, outer before inner, before all element nodes`() {
        val a = UmlActivity(id = "a", name = "A")
        val inner = UmlActivity(id = "inner", name = "Inner", ownerActivityId = "a")
        val b = UmlActivity(id = "b", name = "B")
        val fit =
            fit(
                layout = layoutOf("x" to box(x = 0f), "y" to box(x = 200f), "z" to box(x = 500f)),
                a,
                inner,
                b,
                action(id = "x", owner = "a"),
                action(id = "y", owner = "inner"),
                action(id = "z", owner = "b"),
            )
        fit.plans.size shouldBe 3
        val keys =
            KuiverGraphAdapter
                .toKuiver(layoutResult = fit.layout, frames = fit.plans)
                .nodes.keys
                .toList()
        keys.take(3).toSet() shouldBe setOf("a#activity-frame", "inner#activity-frame", "b#activity-frame")
        (keys.indexOf("a#activity-frame") < keys.indexOf("inner#activity-frame")) shouldBe true
        keys.drop(3).toSet() shouldBe setOf("x", "y", "z")
    }

    @Test
    fun `a split INOUT parameter has its input left and its output right of the frame centre`() {
        val act =
            UmlActivity(
                id = "act",
                name = "F",
                parameters = listOf(param(activity = "act", name = "x", direction = ParameterDirection.INOUT)),
            )
        val fit =
            fit(
                layout = layoutOf("pi" to box(x = 0f), "po" to box(x = 600f), "a" to box(x = 300f)),
                act,
                pnode(id = "pi", activity = "act", name = "x", role = UmlParameterNodeRole.INPUT),
                pnode(id = "po", activity = "act", name = "x", role = UmlParameterNodeRole.OUTPUT),
                action(id = "a"),
                UmlActivityEdge(id = "e1", sourceId = "pi", targetId = "a"),
            )
        val frame = fit.plans[0].frame
        val mid = frame.origin.x + frame.size.width / 2f
        val kuiver = KuiverGraphAdapter.toKuiver(layoutResult = fit.layout, frames = fit.plans)
        val inX =
            kuiver.nodes
                .getValue("pi")
                .position!!
                .x.value + kuiver.nodes
                .getValue("pi")
                .dimensions!!
                .width.value / 2f
        val outX =
            kuiver.nodes
                .getValue("po")
                .position!!
                .x.value + kuiver.nodes
                .getValue("po")
                .dimensions!!
                .width.value / 2f
        (inX < mid) shouldBe true
        (outX > mid) shouldBe true
        centreX(layout = fit.layout, id = "pi") shouldBe inX
    }

    @Test
    fun `an owner cycle and an unknown owner neither crash the fit nor the adapter`() {
        val c1 = UmlActivity(id = "c1", name = "C1", ownerActivityId = "c2")
        val c2 = UmlActivity(id = "c2", name = "C2", ownerActivityId = "c1")
        val u = UmlActivity(id = "u", name = "U", ownerActivityId = "missing")
        val fit =
            fit(
                layout = layoutOf("x" to box(x = 0f), "y" to box(x = 200f)),
                c1,
                c2,
                u,
                action(id = "x", owner = "c1"),
                action(id = "y", owner = "missing"),
            )
        val kuiver = KuiverGraphAdapter.toKuiver(layoutResult = fit.layout, frames = fit.plans)
        (kuiver.nodes.keys.containsAll(listOf("x", "y"))) shouldBe true
        kuiver.nodes.size shouldBe 2 + fit.plans.size
    }

    @Test
    fun `a frame with a non-finite or empty size is skipped and a duplicate frame id appears once`() {
        val act = UmlActivity(id = "act", name = "A")

        fun plan(
            w: Float,
            h: Float,
        ) = UmlActivityFrameGeometry.Plan(
            activity = act,
            frame = Rect(origin = Point(x = 0f, y = 0f), size = Size(width = w, height = h)),
            extraLine = null,
        )
        val layout = layoutOf("x" to box(x = 0f))
        KuiverGraphAdapter
            .toKuiver(
                layoutResult = layout,
                frames = listOf(plan(Float.NaN, 10f), plan(0f, 10f), plan(10f, Float.POSITIVE_INFINITY)),
            ).nodes.size shouldBe
            1
        KuiverGraphAdapter.toKuiver(layoutResult = layout, frames = listOf(plan(100f, 50f), plan(200f, 80f))).nodes.size shouldBe 2
    }

    @Test
    fun `the layout config puts frames and elements at their positions`() {
        val act = UmlActivity(id = "act", name = "A", parameters = listOf(param(activity = "act", name = "in")))
        val fit =
            fit(
                layout = layoutOf("pin" to box(x = 0f), "a" to box(x = 300f)),
                act,
                pnode(id = "pin", activity = "act", name = "in"),
                action(id = "a"),
            )
        val kuiver = KuiverGraphAdapter.toKuiver(layoutResult = fit.layout, frames = fit.plans)
        val config = KuiverGraphAdapter.layoutConfig(layoutResult = fit.layout, frames = fit.plans)
        val positioned = config.provider(kuiver, config)
        positioned.nodes
            .getValue("act#activity-frame")
            .position!!
            .x.value shouldBe
            fit.plans[0]
                .frame.origin.x
        positioned.nodes
            .getValue("a")
            .position!!
            .x.value shouldBe
            fit.layout.nodes
                .getValue(NodeId("a"))
                .bounds.origin.x
    }

    @Test
    fun `lookup finds frames only, parameter and other ids take the element dispatch`() {
        val act = UmlActivity(id = "act", name = "A")
        val fit = fit(layout = layoutOf("a" to box(x = 0f)), act, action(id = "a"))
        val index = KuiverActivityFrames.index(fit.plans)
        KuiverActivityFrames.lookup(kuiverNodeId = "act#activity-frame", index = index) shouldNotBe null
        KuiverActivityFrames.lookup(kuiverNodeId = "act", index = index) shouldBe null
        KuiverActivityFrames.lookup(kuiverNodeId = "a", index = index) shouldBe null
        KuiverActivityFrames.lookup(kuiverNodeId = "other#activity-frame", index = index) shouldBe null
    }

    @Test
    fun `parameter nodes get an input or output description and the dispatcher knows the node kind`() {
        val act =
            UmlActivity(
                id = "act",
                name = "A",
                parameters =
                    listOf(
                        param(activity = "act", name = "i"),
                        param(activity = "act", name = "o", direction = ParameterDirection.OUT),
                        param(activity = "act", name = "io", direction = ParameterDirection.INOUT),
                    ),
            )
        val params = KuiverActivityFrames.parameters(listOf(act))
        KuiverActivityFrames.parameterDescription(node = pnode(id = "n1", activity = "act", name = "i"), parameters = params) shouldBe
            "input parameter i"
        KuiverActivityFrames.parameterDescription(node = pnode(id = "n2", activity = "act", name = "o"), parameters = params) shouldBe
            "output parameter o"
        KuiverActivityFrames.parameterDescription(
            node = pnode(id = "n3", activity = "act", name = "io", role = UmlParameterNodeRole.OUTPUT),
            parameters = params,
        ) shouldBe
            "output parameter io"
        KuiverActivityFrames.parameterDescription(node = pnode(id = "n4", activity = "none", name = "q"), parameters = params) shouldBe
            "parameter q"
        NodeContentDispatcher.dispatchKey(pnode(id = "n1", activity = "act", name = "i")) shouldBe "UmlActivityNode"
    }
    // ── UML-0091: swimlanes ─────────────────────────────────────────────────────────────────────

    private fun lanePlan(vararg lanes: UmlActivityFrameGeometry.LaneBand) =
        UmlActivityFrameGeometry.Plan(
            activity = UmlActivity(id = "act", name = "A"),
            frame = Rect(origin = Point(x = 0f, y = 0f), size = Size(width = 600f, height = 400f)),
            extraLine = null,
            lanes = lanes.toList(),
        )

    private fun lane(
        id: String,
        x: Float = 10f,
        w: Float = 200f,
        h: Float = 300f,
    ) = UmlActivityFrameGeometry.LaneBand(
        id = id,
        title = id,
        rect = Rect(origin = Point(x = x, y = 20f), size = Size(width = w, height = h)),
        headerHeight = 28f,
    )

    @Test
    fun `a lane is a node between the frame and the elements`() {
        val plan = lanePlan(lane(id = "act.L1"), lane(id = "act.L2", x = 210f))
        val kuiver = KuiverGraphAdapter.toKuiver(layoutResult = layoutOf("a" to box(x = 20f)), frames = listOf(plan))
        kuiver.nodes.keys.toList() shouldBe listOf("act#activity-frame", "act#lane:act.L1", "act#lane:act.L2", "a")
        kuiver.nodes
            .getValue("act#lane:act.L2")
            .position!!
            .x.value shouldBe 210f
    }

    @Test
    fun `the layout config keeps the lane positions`() {
        val plan = lanePlan(lane(id = "act.L1", x = 33f))
        val layout = layoutOf("a" to box(x = 20f))
        val kuiver = KuiverGraphAdapter.toKuiver(layoutResult = layout, frames = listOf(plan))
        val config = KuiverGraphAdapter.layoutConfig(layoutResult = layout, frames = listOf(plan))
        config
            .provider(kuiver, config)
            .nodes
            .getValue("act#lane:act.L1")
            .position!!
            .x.value shouldBe 33f
    }

    @Test
    fun `a lane that cannot be drawn is skipped, a duplicate id appears once, the number is capped`() {
        val bad =
            lanePlan(
                lane(id = "a", w = Float.NaN),
                lane(id = "b", w = 0f),
                lane(id = "c", h = Float.POSITIVE_INFINITY),
                lane(id = "d", x = Float.NaN),
            )
        KuiverActivityFrames.laneIndex(listOf(bad)).size shouldBe 0
        KuiverActivityFrames.laneIndex(listOf(lanePlan(lane(id = "x"), lane(id = "x", x = 99f)))).size shouldBe 1
        val many = lanePlan(*(1..100).map { lane(id = "p$it") }.toTypedArray())
        KuiverActivityFrames.laneIndex(listOf(many)).size shouldBe 2 * UmlActivity.MAX_PARTITIONS
    }

    @Test
    fun `lane lookup finds lanes only`() {
        val index = KuiverActivityFrames.laneIndex(listOf(lanePlan(lane(id = "act.L1"))))
        KuiverActivityFrames.lookupLane(kuiverNodeId = "act#lane:act.L1", index = index) shouldNotBe null
        KuiverActivityFrames.lookupLane(kuiverNodeId = "act#activity-frame", index = index) shouldBe null
        KuiverActivityFrames.lookupLane(kuiverNodeId = "act.L1", index = index) shouldBe null
        KuiverActivityFrames.lookupLane(kuiverNodeId = "other#lane:x", index = index) shouldBe null
    }

    @Test
    fun `the fit gives lanes for partitions that the adapter turns into nodes`() {
        val act = UmlActivity(id = "act", name = "A", partitions = listOf(dev.kuml.uml.UmlActivityPartition(id = "act.L", name = "L")))
        val fit =
            fit(
                layout = layoutOf("a" to box(x = 0f), "b" to box(x = 300f)),
                act,
                action(id = "a").copy(partitionIds = listOf("act.L")),
                action(id = "b").copy(partitionIds = listOf("act.L")),
            )
        fit.plans[0].lanes.size shouldBe 1
        KuiverGraphAdapter.toKuiver(layoutResult = fit.layout, frames = fit.plans).nodes.containsKey("act#lane:act.L") shouldBe true
    }

    @Test
    fun `two frames side by side index the lanes of both with unique keys`() {
        fun activity(id: String) =
            UmlActivity(
                id = id,
                name = id,
                partitions = listOf(dev.kuml.uml.UmlActivityPartition(id = "K", name = "K")),
            )
        val fit =
            fit(
                // Without the synthetic edge of layoutOf: every layout entry must belong to a frame.
                layout = layoutOf("a" to box(x = 0f), "b" to box(x = 500f)).copy(edges = emptyMap()),
                activity("p"),
                activity("q"),
                action(id = "a", owner = "p").copy(partitionIds = listOf("K")),
                action(id = "b", owner = "q").copy(partitionIds = listOf("K")),
            )
        fit.plans.map { it.lanes.size } shouldBe listOf(1, 1)
        KuiverActivityFrames.laneIndex(fit.plans).keys.toList() shouldBe listOf("p#lane:p::K", "q#lane:q::K")
        val kuiver = KuiverGraphAdapter.toKuiver(layoutResult = fit.layout, frames = fit.plans)
        kuiver.nodes.keys.containsAll(listOf("p#lane:p::K", "q#lane:q::K", "a", "b")) shouldBe true
    }

    @Test
    fun `bands of sub-partitions and their columns all become lane nodes`() {
        val act =
            UmlActivity(
                id = "act",
                name = "A",
                partitions =
                    listOf(
                        dev.kuml.uml.UmlActivityPartition(id = "act.G", name = "G"),
                        dev.kuml.uml.UmlActivityPartition(id = "act.K", name = "K", superPartitionId = "act.G"),
                    ),
            )
        val plan = lanePlan(lane(id = "act.G"), lane(id = "act.G#own"), lane(id = "act.K", x = 210f))
        KuiverActivityFrames.laneIndex(listOf(plan.copy(activity = act))).keys.toList() shouldBe
            listOf("act#lane:act.G", "act#lane:act.G#own", "act#lane:act.K")
    }

    @Test
    fun `a horizontal flow gives drawable rows that the adapter turns into nodes`() {
        val act = UmlActivity(id = "act", name = "A", partitions = listOf(dev.kuml.uml.UmlActivityPartition(id = "act.L", name = "L")))
        val fit =
            UmlActivityFrameGeometry.fitAuto(
                layout = layoutOf("a" to box(x = 0f), "b" to box(x = 300f)),
                elements =
                    listOf(
                        act,
                        action(id = "a").copy(partitionIds = listOf("act.L")),
                        action(id = "b").copy(partitionIds = listOf("act.L")),
                    ),
                padding = 0f,
                frameInsetPx = 0f,
                layoutSpec =
                    dev.kuml.core.model.layout
                        .LayoutSpec(direction = dev.kuml.core.model.layout.LayoutFlow.Right),
            )!!
        val band = fit.plans[0].lanes.single()
        band.orientation shouldBe UmlActivityFrameGeometry.LaneOrientation.ROW
        KuiverActivityFrames.isDrawable(band) shouldBe true
        KuiverGraphAdapter.toKuiver(layoutResult = fit.layout, frames = fit.plans).nodes.containsKey("act#lane:act.L") shouldBe true
    }
}
