package dev.kuml.io.svg.uml

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.UmlContentSizeProvider
import dev.kuml.layout.bridge.UmlLayoutBridge
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.UmlComponent
import dev.kuml.uml.UmlConnector
import dev.kuml.uml.constraint.UmlFindingCodes
import dev.kuml.uml.constraint.UmlReferenceChecks
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.math.abs

/** UML-0008: parts without ports are connected from border to border. */
class PortlessConnectorSvgTest :
    FunSpec({

        fun part(id: String) = UmlComponent(id = id, name = id)

        fun composite(vararg parts: String) =
            UmlComponent(id = "Outer", name = "Outer", nestedComponents = parts.map { part("Outer::$it") })

        fun connector(
            end1: String,
            end2: String,
        ) = UmlConnector(id = "c1", end1Id = end1, end2Id = end2)

        fun render(vararg elements: dev.kuml.core.model.KumlElement): String {
            val diagram = KumlDiagram(name = "m", type = DiagramType.COMPOSITE_STRUCTURE, elements = elements.toList())
            val graph = UmlLayoutBridge.toLayoutGraph(diagram = diagram, sizeProvider = UmlContentSizeProvider(diagram = diagram))
            val layout = ElkLayoutEngine().layout(graph = graph, hints = LayoutHints.DEFAULT)
            return KumlSvgRenderer.toSvg(diagram = diagram, layoutResult = layout, theme = PlainTheme())
        }

        fun points(svg: String): List<Pair<Float, Float>> =
            Regex("<polyline\\s+points=\"([^\"]+)\"")
                .find(svg)!!
                .groupValues[1]
                .split(" ")
                .map { it.substringBefore(",").toFloat() to it.substringAfter(",").toFloat() }

        fun assertOrthogonal(route: List<Pair<Float, Float>>) {
            route.zipWithNext().forEach { (a, b) -> check(abs(a.first - b.first) < 0.01f || abs(a.second - b.second) < 0.01f) { "$route" } }
        }

        test("a connector between two portless parts is drawn once, orthogonally and without port symbols") {
            val svg = render(composite("p1", "p2"), connector("Outer::p1", "Outer::p2"))
            Regex("<polyline[^>]*class=\"kuml-connector\"").findAll(svg).count() shouldBe 1
            assertOrthogonal(points(svg))
            svg shouldNotContain "class=\"kuml-port\""
        }

        test("a connector that skips a part runs beside it") {
            val svg = render(composite("p1", "p2", "p3"), connector("Outer::p1", "Outer::p3"))
            val route = points(svg)
            assertOrthogonal(route)
            check(route[1].first > route.first().first) { "corridor must leave to the side: $route" }
        }

        fun box(
            x: Float,
            y: Float,
        ) = Rect(origin = Point(x = x, y = y), size = Size(width = 100f, height = 50f))

        val components = mapOf("a" to part("a"), "b" to part("b"))

        test("stacked parts dock on bottom and top borders") {
            val rects = mapOf("a" to box(0f, 0f), "b" to box(0f, 80f))
            val (first, second) = resolveAnchors(end1Id = "a", end2Id = "b", partRects = rects, componentById = components)!!
            buildInternalRoute(p1 = first, p2 = second, partRects = rects).first() shouldBe (50f to 50f)
            buildInternalRoute(p1 = first, p2 = second, partRects = rects).last() shouldBe (50f to 80f)
        }

        test("parts side by side dock on facing side borders") {
            val rects = mapOf("a" to box(0f, 0f), "b" to box(200f, 0f))
            val (first, second) = resolveAnchors(end1Id = "a", end2Id = "b", partRects = rects, componentById = components)!!
            first.side shouldBe AnchorSide.RIGHT
            second.side shouldBe AnchorSide.LEFT
            assertOrthogonal(buildInternalRoute(p1 = first, p2 = second, partRects = rects))
        }

        test("unknown ends are reported as KUML-UML-W002") {
            listOf("missing", "Outer::p1::nope").forEach { end ->
                val findings =
                    UmlReferenceChecks.undrawableConnectors(
                        elements = listOf(composite("p1"), connector("Outer::p1", end)),
                        diagramType = DiagramType.COMPOSITE_STRUCTURE,
                    )
                findings shouldHaveSize 1
                findings.single().code shouldBe UmlFindingCodes.CONNECTOR_NOT_DRAWN
                findings.single().message shouldContain "c1"
            }
        }

        test("a nested part connected to a component outside is reported") {
            UmlReferenceChecks.undrawableConnectors(
                elements = listOf(composite("p1"), part("Other"), connector("Outer::p1", "Other")),
                diagramType = DiagramType.COMPOSITE_STRUCTURE,
            ) shouldHaveSize 1
        }

        test("a drawable connector is not reported") {
            UmlReferenceChecks.undrawableConnectors(
                elements = listOf(composite("p1", "p2"), connector("Outer::p1", "Outer::p2")),
                diagramType = DiagramType.COMPOSITE_STRUCTURE,
            ) shouldHaveSize 0
        }
    })
