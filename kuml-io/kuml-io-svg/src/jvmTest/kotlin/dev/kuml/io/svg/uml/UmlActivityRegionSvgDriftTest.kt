package dev.kuml.io.svg.uml

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.UmlContentSizeProvider
import dev.kuml.layout.bridge.UmlLayoutBridge
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlInterruptibleRegion
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/**
 * UML-0090 / UML-0093: interruptible regions and structured nodes are not drawn yet. A model with the new fields renders
 * byte-identically to the same model without them (and lays out identically).
 */
class UmlActivityRegionSvgDriftTest :
    FunSpec({
        val ids = listOf("s", "c1", "c2", "out")

        /** The same diagram with ([withNew] = true) or without the wave-54 fields. */
        fun elements(withNew: Boolean): List<KumlElement> {
            val region = UmlInterruptibleRegion(id = "A.region.R", name = "R", interruptingEdgeIds = listOf("c2-out"))
            return listOf<KumlElement>(
                UmlActivity(id = "A", name = "A", regions = if (withNew) listOf(region) else emptyList()),
                UmlActivityNode(
                    id = "s",
                    name = "s",
                    kind = UmlActivityNodeKind.ACTION,
                    isStructured = withNew,
                    regionIds = if (withNew) listOf("A.region.R") else emptyList(),
                ),
                UmlActivityNode(
                    id = "c1",
                    name = "c1",
                    kind = UmlActivityNodeKind.ACTION,
                    parentNodeId = if (withNew) "s" else null,
                    regionIds = if (withNew) listOf("A.region.R") else emptyList(),
                ),
                UmlActivityNode(
                    id = "c2",
                    name = "c2",
                    kind = UmlActivityNodeKind.ACTION,
                    parentNodeId = if (withNew) "s" else null,
                    regionIds = if (withNew) listOf("A.region.R") else emptyList(),
                ),
                UmlActivityNode(id = "out", name = "out", kind = UmlActivityNodeKind.ACTION),
                UmlActivityEdge(id = "s-c1", sourceId = "s", targetId = "c1"),
                UmlActivityEdge(id = "c1-c2", sourceId = "c1", targetId = "c2"),
                UmlActivityEdge(id = "c2-out", sourceId = "c2", targetId = "out"),
            )
        }

        fun handLayout(): LayoutResult =
            LayoutResult(
                engineId = LayoutEngineId("test"),
                seed = null,
                canvas = Size(width = 400f, height = 100f + 140f * ids.size),
                nodes =
                    ids.withIndex().associate { (i, id) ->
                        NodeId(id) to
                            NodeLayout(bounds = Rect(origin = Point(x = 40f, y = 40f + 140f * i), size = Size(width = 160f, height = 60f)))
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

        fun diagram(withNew: Boolean) = KumlDiagram(name = "D", type = DiagramType.ACTIVITY, elements = elements(withNew))

        test("a hand-built layout renders byte-identically with and without regions and structured nodes") {
            val a = KumlSvgRenderer.toSvg(diagram = diagram(true), layoutResult = handLayout(), theme = PlainTheme())
            val b = KumlSvgRenderer.toSvg(diagram = diagram(false), layoutResult = handLayout(), theme = PlainTheme())
            a shouldBe b
        }

        test("through the layout bridge and ELK both the node positions and the SVG are identical") {
            fun run(withNew: Boolean): Pair<LayoutResult, String> {
                val d = diagram(withNew)
                val graph = UmlLayoutBridge.toLayoutGraph(diagram = d, sizeProvider = UmlContentSizeProvider(diagram = d))
                val layout = ElkLayoutEngine().layout(graph = graph, hints = LayoutHints.DEFAULT)
                return layout to KumlSvgRenderer.toSvg(diagram = d, layoutResult = layout, theme = PlainTheme())
            }
            val (layoutA, svgA) = run(true)
            val (layoutB, svgB) = run(false)
            layoutA.nodes.mapValues { it.value.bounds } shouldBe layoutB.nodes.mapValues { it.value.bounds }
            svgA shouldBe svgB
        }
    })
