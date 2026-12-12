package dev.kuml.io.svg.uml

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlActivityPartition
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** UML-0082 / UML-0091: partitions and edge weight are data only; the SVG is byte-identical with and without them. */
class UmlActivityPartitionDriftTest :
    FunSpec({
        fun render(withExtras: Boolean): String {
            val partitions = if (withExtras) listOf(UmlActivityPartition(id = "A.Lane", name = "Lane")) else emptyList()
            val members = if (withExtras) listOf("A.Lane") else emptyList()
            val elements: List<KumlElement> =
                listOf(
                    UmlActivity(id = "A", name = "A", partitions = partitions),
                    UmlActivityNode(id = "a", name = "a", kind = UmlActivityNodeKind.ACTION, partitionIds = members),
                    UmlActivityNode(id = "b", name = "b", kind = UmlActivityNodeKind.ACTION, partitionIds = members),
                    UmlActivityEdge(id = "e", sourceId = "a", targetId = "b", weight = if (withExtras) "3" else null),
                )
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = null,
                    canvas = Size(width = 300f, height = 300f),
                    nodes =
                        mapOf(
                            NodeId("a") to
                                NodeLayout(bounds = Rect(origin = Point(x = 40f, y = 40f), size = Size(width = 160f, height = 60f))),
                            NodeId("b") to
                                NodeLayout(bounds = Rect(origin = Point(x = 40f, y = 200f), size = Size(width = 160f, height = 60f))),
                        ),
                    edges = mapOf(EdgeId("e") to EdgeRoute.Direct(source = Point(x = 120f, y = 100f), target = Point(x = 120f, y = 200f))),
                    groups = emptyMap(),
                )
            return KumlSvgRenderer.toSvg(
                diagram = KumlDiagram(name = "D", type = DiagramType.ACTIVITY, elements = elements),
                layoutResult = layout,
                theme = PlainTheme(),
            )
        }

        test("the SVG does not change with partitions and weight") {
            render(withExtras = true) shouldBe render(withExtras = false)
        }
    })
