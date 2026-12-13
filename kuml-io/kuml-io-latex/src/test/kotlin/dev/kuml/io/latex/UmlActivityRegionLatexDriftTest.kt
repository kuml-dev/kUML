package dev.kuml.io.latex

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlInterruptibleRegion
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** UML-0090 / UML-0093: regions and structured nodes are not drawn yet; the LaTeX output does not change because of them. */
class UmlActivityRegionLatexDriftTest :
    FunSpec(body = {
        fun tex(withNew: Boolean): String {
            val ids = listOf("s", "c1", "c2", "out")
            val region = UmlInterruptibleRegion(id = "A.region.R", name = "R", interruptingEdgeIds = listOf("c2-out"))
            val regionIds = if (withNew) listOf("A.region.R") else emptyList()
            val elements: List<KumlElement> =
                listOf(
                    UmlActivity(id = "A", name = "A", regions = if (withNew) listOf(region) else emptyList()),
                    UmlActivityNode(id = "s", name = "s", kind = UmlActivityNodeKind.ACTION, isStructured = withNew, regionIds = regionIds),
                    UmlActivityNode(
                        id = "c1",
                        name = "c1",
                        kind = UmlActivityNodeKind.ACTION,
                        parentNodeId = if (withNew) "s" else null,
                        regionIds = regionIds,
                    ),
                    UmlActivityNode(
                        id = "c2",
                        name = "c2",
                        kind = UmlActivityNodeKind.ACTION,
                        parentNodeId = if (withNew) "s" else null,
                        regionIds = regionIds,
                    ),
                    UmlActivityNode(id = "out", name = "out", kind = UmlActivityNodeKind.ACTION),
                    UmlActivityEdge(id = "s-c1", sourceId = "s", targetId = "c1"),
                    UmlActivityEdge(id = "c1-c2", sourceId = "c1", targetId = "c2"),
                    UmlActivityEdge(id = "c2-out", sourceId = "c2", targetId = "out"),
                )
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 1L,
                    canvas = Size(width = 300f, height = 700f),
                    nodes =
                        ids.withIndex().associate { (i, id) ->
                            NodeId(id) to
                                NodeLayout(
                                    bounds = Rect(origin = Point(x = 40f, y = 40f + 140f * i), size = Size(width = 160f, height = 60f)),
                                )
                        },
                    edges =
                        ids.zipWithNext().associate { (a, b) ->
                            val i = ids.indexOf(a)
                            EdgeId("$a-$b") to
                                EdgeRoute.Direct(
                                    source = Point(x = 120f, y = 100f + 140f * i),
                                    target = Point(x = 120f, y = 40f + 140f * (i + 1)),
                                )
                        },
                    groups = emptyMap(),
                )
            return KumlLatexRenderer.toLatex(
                diagram = KumlDiagram(name = "d", type = DiagramType.ACTIVITY, elements = elements),
                layoutResult = layout,
                options = LatexRenderOptions.DEFAULT,
            )
        }

        test("the TikZ output is identical with and without regions and structured nodes") {
            tex(withNew = true) shouldBe tex(withNew = false)
        }
    })
