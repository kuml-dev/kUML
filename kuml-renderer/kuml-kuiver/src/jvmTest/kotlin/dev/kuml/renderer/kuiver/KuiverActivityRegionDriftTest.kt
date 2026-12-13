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
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlInterruptibleRegion
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** UML-0090 / UML-0093: regions and structured nodes are not drawn; the Kuiver graph and frame plans do not change. */
class KuiverActivityRegionDriftTest {
    private val ids = listOf("s", "c1", "c2", "out")

    private fun layout() =
        LayoutResult(
            engineId = LayoutEngineId("test"),
            seed = 1L,
            canvas = Size(width = 800f, height = 300f),
            nodes =
                ids.withIndex().associate { (i, id) ->
                    NodeId(id) to NodeLayout(bounds = Rect(origin = Point(x = 150f * i, y = 10f), size = Size(width = 100f, height = 40f)))
                },
            edges = mapOf(EdgeId("e") to EdgeRoute.Direct(source = Point(x = 100f, y = 30f), target = Point(x = 200f, y = 30f))),
            groups = emptyMap(),
        )

    private fun elements(withNew: Boolean): List<dev.kuml.core.model.KumlElement> {
        val regions = if (withNew) listOf("A.region.R") else emptyList()

        fun node(
            id: String,
            structured: Boolean = false,
            parent: String? = null,
        ) = UmlActivityNode(
            id = id,
            name = id,
            kind = UmlActivityNodeKind.ACTION,
            ownerActivityId = "A",
            isStructured = structured && withNew,
            parentNodeId = if (withNew) parent else null,
            regionIds = if (id == "out") emptyList() else regions,
        )
        return listOf(
            UmlActivity(
                id = "A",
                name = "A",
                regions =
                    if (withNew) {
                        listOf(
                            UmlInterruptibleRegion(id = "A.region.R", name = "R", interruptingEdgeIds = listOf("e")),
                        )
                    } else {
                        emptyList()
                    },
            ),
            node("s", structured = true),
            node("c1", parent = "s"),
            node("c2", parent = "s"),
            node("out"),
            UmlActivityEdge(id = "e", sourceId = "c2", targetId = "out"),
        )
    }

    private fun fit(withNew: Boolean) =
        UmlActivityFrameGeometry.fitAuto(layout = layout(), elements = elements(withNew), padding = 0f, frameInsetPx = 0f)!!

    @Test
    fun `frame plans and kuiver graph are identical with and without regions and structured nodes`() {
        val a = fit(withNew = true)
        val b = fit(withNew = false)
        a.plans.map { it.frame } shouldBe b.plans.map { it.frame }
        val ka = KuiverGraphAdapter.toKuiver(layoutResult = a.layout, frames = a.plans)
        val kb = KuiverGraphAdapter.toKuiver(layoutResult = b.layout, frames = b.plans)
        ka.nodes.keys.toList() shouldBe kb.nodes.keys.toList()
        ka.nodes.values.map { it.position to it.dimensions } shouldBe kb.nodes.values.map { it.position to it.dimensions }
    }

    @Test
    fun `structured nodes use the plain action shape and description`() {
        val structured = elements(true).filterIsInstance<UmlActivityNode>().first { it.isStructured }
        val plain = structured.copy(isStructured = false, parentNodeId = null, regionIds = emptyList())
        KuiverActivityNodes.shapeOf(structured.kind) shouldBe KuiverActivityNodes.shapeOf(plain.kind)
        KuiverActivityNodes.description(node = structured, activitiesById = emptyMap()) shouldBe
            KuiverActivityNodes.description(node = plain, activitiesById = emptyMap())
    }
}
