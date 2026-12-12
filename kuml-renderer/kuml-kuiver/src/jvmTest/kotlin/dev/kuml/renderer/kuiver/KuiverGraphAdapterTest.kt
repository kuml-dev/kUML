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
import io.kotest.matchers.maps.shouldContainKey
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlin.test.Test

class KuiverGraphAdapterTest {
    private fun layoutResult(
        nodes: Map<NodeId, NodeLayout> = emptyMap(),
        edges: Map<EdgeId, EdgeRoute> = emptyMap(),
    ) = LayoutResult(
        engineId = LayoutEngineId("test"),
        seed = null,
        canvas = Size(width = 800f, height = 600f),
        nodes = nodes,
        edges = edges,
        groups = emptyMap(),
    )

    private fun nodeLayout(
        x: Float,
        y: Float,
        w: Float,
        h: Float,
    ) = NodeLayout(
        bounds = Rect(origin = Point(x = x, y = y), size = Size(width = w, height = h)),
    )

    @Test
    fun `KuiverGraphAdapter copies all nodes from LayoutResult`() {
        val result =
            layoutResult(
                nodes =
                    mapOf(
                        NodeId("A") to nodeLayout(x = 0f, y = 0f, w = 100f, h = 40f),
                        NodeId("B") to nodeLayout(x = 200f, y = 0f, w = 100f, h = 40f),
                        NodeId("C") to nodeLayout(x = 400f, y = 0f, w = 100f, h = 40f),
                    ),
            )
        val kuiver = KuiverGraphAdapter.toKuiver(layoutResult = result)
        kuiver.nodes.size shouldBe 3
        kuiver.nodes shouldContainKey "A"
        kuiver.nodes shouldContainKey "B"
        kuiver.nodes shouldContainKey "C"
    }

    @Test
    fun `KuiverGraphAdapter copies all edges from LayoutResult`() {
        val nodeMap =
            mapOf(
                NodeId("X") to nodeLayout(x = 0f, y = 0f, w = 80f, h = 30f),
                NodeId("Y") to nodeLayout(x = 100f, y = 0f, w = 80f, h = 30f),
            )
        val edgeMap =
            mapOf(
                EdgeId("X--Y") to EdgeRoute.Direct(source = Point(x = 80f, y = 15f), target = Point(x = 100f, y = 15f)),
            )
        val result = layoutResult(nodes = nodeMap, edges = edgeMap)
        val kuiver = KuiverGraphAdapter.toKuiver(layoutResult = result)
        kuiver.edges.size shouldBe 1
        val edge = kuiver.edges.first()
        edge.fromId shouldBe "X"
        edge.toId shouldBe "Y"
    }

    @Test
    fun `KuiverGraphAdapter preserves node dimensions and positions`() {
        val result =
            layoutResult(
                nodes =
                    mapOf(
                        NodeId("N1") to nodeLayout(x = 10f, y = 20f, w = 120f, h = 60f),
                    ),
            )
        val kuiver = KuiverGraphAdapter.toKuiver(layoutResult = result)
        val node = kuiver.nodes["N1"]
        node shouldNotBe null
        node!!.position.x.value shouldBe 10f
        node.position.y.value shouldBe 20f
        node.dimensions shouldNotBe null
        node.dimensions!!.width.value shouldBe 120f
        node.dimensions!!.height.value shouldBe 60f
    }

    @Test
    fun `Custom LayoutConfig returns LayoutResult positions for each node`() {
        val result =
            layoutResult(
                nodes =
                    mapOf(
                        NodeId("P1") to nodeLayout(x = 50f, y = 75f, w = 80f, h = 40f),
                        NodeId("P2") to nodeLayout(x = 200f, y = 75f, w = 80f, h = 40f),
                    ),
            )
        val config = KuiverGraphAdapter.layoutConfig(layoutResult = result)
        // Build the same Kuiver as toKuiver() would, then apply the provider
        val original = KuiverGraphAdapter.toKuiver(layoutResult = result)
        val positioned = config.provider.invoke(original, config)
        positioned.nodes["P1"] shouldNotBe null
        positioned.nodes["P1"]!!
            .position.x.value shouldBe 50f
        positioned.nodes["P1"]!!
            .position.y.value shouldBe 75f
        positioned.nodes["P2"]!!
            .position.x.value shouldBe 200f
        positioned.nodes["P2"]!!
            .position.y.value shouldBe 75f
    }

    @Test
    fun `an n-ary association diamond and its end edges are left out without a crash`() {
        val result =
            layoutResult(
                nodes =
                    mapOf(
                        NodeId("A") to nodeLayout(x = 0f, y = 0f, w = 100f, h = 40f),
                        NodeId("T#nary") to nodeLayout(x = 200f, y = 100f, w = 32f, h = 32f),
                    ),
                edges = mapOf(EdgeId("T#end0") to EdgeRoute.Direct(source = Point(x = 0f, y = 0f), target = Point(x = 200f, y = 100f))),
            )
        val kuiver = KuiverGraphAdapter.toKuiver(layoutResult = result)
        kuiver.nodes.keys shouldBe setOf("A")
        kuiver.edges.size shouldBe 0
    }

    @Test
    fun `activity edge with a plain id gets a Kuiver edge only through the endpoint map`() {
        val result =
            layoutResult(
                nodes =
                    mapOf(
                        NodeId("A") to nodeLayout(x = 0f, y = 0f, w = 100f, h = 40f),
                        NodeId("B") to nodeLayout(x = 0f, y = 100f, w = 100f, h = 40f),
                    ),
                edges = mapOf(EdgeId("e1") to EdgeRoute.Direct(source = Point(x = 0f, y = 0f), target = Point(x = 0f, y = 100f))),
            )
        KuiverGraphAdapter.toKuiver(layoutResult = result).edges.size shouldBe 0
        val kuiver = KuiverGraphAdapter.toKuiver(layoutResult = result, edgeEndpoints = mapOf("e1" to ("A" to "B")))
        kuiver.edges.map { it.fromId to it.toId } shouldBe listOf("A" to "B")
    }

    @Test
    fun `activity edges with the same ends are added once and unknown ends are skipped`() {
        val result =
            layoutResult(
                nodes =
                    mapOf(
                        NodeId("A") to nodeLayout(x = 0f, y = 0f, w = 100f, h = 40f),
                        NodeId("B") to nodeLayout(x = 0f, y = 100f, w = 100f, h = 40f),
                    ),
                edges =
                    mapOf(
                        EdgeId("e1") to EdgeRoute.Direct(source = Point(x = 0f, y = 0f), target = Point(x = 0f, y = 100f)),
                        EdgeId("e2") to EdgeRoute.Direct(source = Point(x = 0f, y = 0f), target = Point(x = 0f, y = 100f)),
                        EdgeId("e3") to EdgeRoute.Direct(source = Point(x = 0f, y = 0f), target = Point(x = 0f, y = 100f)),
                    ),
            )
        val kuiver =
            KuiverGraphAdapter.toKuiver(
                layoutResult = result,
                edgeEndpoints = mapOf("e1" to ("A" to "B"), "e2" to ("A" to "B"), "e3" to ("A" to "Missing")),
            )
        kuiver.edges.size shouldBe 1
    }

    @Test
    fun `edges with a source-target id are unchanged by the endpoint map`() {
        val result =
            layoutResult(
                nodes =
                    mapOf(
                        NodeId("A") to nodeLayout(x = 0f, y = 0f, w = 100f, h = 40f),
                        NodeId("B") to nodeLayout(x = 0f, y = 100f, w = 100f, h = 40f),
                    ),
                edges = mapOf(EdgeId("A--B") to EdgeRoute.Direct(source = Point(x = 0f, y = 0f), target = Point(x = 0f, y = 100f))),
            )
        val plain = KuiverGraphAdapter.toKuiver(layoutResult = result)
        val withMap = KuiverGraphAdapter.toKuiver(layoutResult = result, edgeEndpoints = mapOf("other" to ("A" to "B")))
        plain.edges.map { it.fromId to it.toId } shouldBe listOf("A" to "B")
        withMap.edges.map { it.fromId to it.toId } shouldBe plain.edges.map { it.fromId to it.toId }
    }
}
