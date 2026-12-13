package dev.kuml.renderer.kuiver

import androidx.compose.ui.unit.dp
import com.dk.kuiver.model.NodeDimensions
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
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlInterruptibleRegion
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlin.test.Test

/** UML-0093: regions, structured nodes and bolts become synthetic Kuiver nodes with the geometry of the plan. */
class KuiverActivityRegionTest {
    private val ids = listOf("s", "c1", "c2", "out")

    private fun layout() =
        LayoutResult(
            engineId = LayoutEngineId("test"),
            seed = 1L,
            canvas = Size(width = 300f, height = 700f),
            nodes =
                ids.withIndex().associate { (i, id) ->
                    NodeId(id) to
                        NodeLayout(bounds = Rect(origin = Point(x = 40f, y = 40f + 140f * i), size = Size(width = 160f, height = 60f)))
                },
            edges =
                mapOf(
                    EdgeId("c1-c2") to EdgeRoute.Direct(source = Point(x = 120f, y = 240f), target = Point(x = 120f, y = 320f)),
                    EdgeId("c2-out") to EdgeRoute.Direct(source = Point(x = 120f, y = 380f), target = Point(x = 120f, y = 460f)),
                ),
            groups = emptyMap(),
        )

    private fun node(
        id: String,
        structured: Boolean = false,
        parent: String? = null,
        regions: List<String> = emptyList(),
    ) = UmlActivityNode(
        id = id,
        name = id,
        kind = UmlActivityNodeKind.ACTION,
        isStructured = structured,
        parentNodeId = parent,
        regionIds = regions,
    )

    private val elements =
        listOf(
            UmlActivity(
                id = "A",
                name = "A",
                regions = listOf(UmlInterruptibleRegion(id = "A.region.R", name = "R", interruptingEdgeIds = listOf("c2-out"))),
            ),
            node(id = "s", structured = true),
            node(id = "c1", parent = "s"),
            node(id = "c2", parent = "s", regions = listOf("A.region.R")),
            node(id = "out"),
            UmlActivityEdge(id = "c1-c2", sourceId = "c1", targetId = "c2"),
            UmlActivityEdge(id = "c2-out", sourceId = "c2", targetId = "out"),
        )

    @Test
    fun `plans carry region, structured node and bolt and the graph draws them`() {
        val fit = UmlActivityFrameGeometry.fitAuto(layout = layout(), elements = elements, padding = 0f, frameInsetPx = 0f)!!
        val plan = fit.plans.single()
        plan.regions.size shouldBe 1
        plan.structured.size shouldBe 1
        plan.interrupts.size shouldBe 1
        val k = KuiverGraphAdapter.toKuiver(layoutResult = fit.layout, frames = fit.plans)
        val region = KuiverActivityFrames.regionIndex(fit.plans).keys.single()
        val bolt = KuiverActivityFrames.boltIndex(fit.plans).keys.single()
        k.nodes[region] shouldNotBe null
        k.nodes[bolt] shouldNotBe null
        // the node of the structured element carries the frame size
        val s = k.nodes.getValue("s")
        val r = plan.structured.single().rect
        s.dimensions shouldBe NodeDimensions(width = r.size.width.dp, height = r.size.height.dp)
        // outer before inner: the frame node comes before its children
        val order = k.nodes.keys.toList()
        (order.indexOf("s") < order.indexOf("c1")) shouldBe true
        // bolt is not rotated (no rotation state in the node) and lies over the element nodes
        (order.indexOf(bolt) > order.indexOf("out")) shouldBe true
    }

    @Test
    fun `a diagram without regions and structured nodes has no synthetic cluster nodes`() {
        val plain = listOf(UmlActivity(id = "A", name = "A"), node(id = "s"), node(id = "c1"))
        val fit = UmlActivityFrameGeometry.fitAuto(layout = layout(), elements = plain, padding = 0f, frameInsetPx = 0f)!!
        KuiverActivityFrames.regionIndex(fit.plans).keys.shouldBeEmpty()
        KuiverActivityFrames.structuredIndex(fit.plans).keys.shouldBeEmpty()
        KuiverActivityFrames.boltIndex(fit.plans).keys.shouldBeEmpty()
    }
}
