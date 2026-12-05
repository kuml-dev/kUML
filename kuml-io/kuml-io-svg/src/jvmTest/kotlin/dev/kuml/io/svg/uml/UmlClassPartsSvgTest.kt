package dev.kuml.io.svg.uml

import dev.kuml.core.dsl.compositeStructureDiagram
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.layout.LayoutFlow
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.SampleOutput
import dev.kuml.layout.NodeId
import dev.kuml.layout.bridge.DiagramLayoutSetup
import dev.kuml.layout.bridge.UmlContentSizeProvider
import dev.kuml.layout.bridge.UmlLayoutBridge
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlPart
import dev.kuml.uml.dsl.classOf
import dev.kuml.uml.dsl.connectByIds
import dev.kuml.uml.dsl.dependency
import dev.kuml.uml.dsl.interfaceOf
import dev.kuml.uml.dsl.layout
import dev.kuml.uml.dsl.part
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.floats.shouldBeGreaterThan
import io.kotest.matchers.floats.shouldBeGreaterThanOrEqual
import io.kotest.matchers.floats.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0009: classes with parts through DSL, layout bridge, ELK and the SVG renderer. */
class UmlClassPartsSvgTest :
    FunSpec(body = {
        data class Box(
            val x: Float,
            val y: Float,
            val w: Float,
            val h: Float,
        )

        fun greenhouse(
            flow: LayoutFlow?,
            bracket: Boolean = false,
            dependency: Boolean = true,
        ): KumlDiagram =
            compositeStructureDiagram(name = "Greenhouse") {
                if (flow != null) layout { direction = flow }
                lateinit var sensor: UmlPart
                lateinit var ctrl: UmlPart
                lateinit var pump: UmlPart
                val house =
                    classOf(name = "Greenhouse") {
                        sensor = part(name = "sensor", type = "Hygrometer", multiplicity = Multiplicity(lower = 2, upper = 2))
                        ctrl = part(name = "ctrl", type = "Controller")
                        pump = part(type = "Pump")
                    }
                connectByIds(end1Id = sensor.id, end2Id = ctrl.id)
                connectByIds(end1Id = ctrl.id, end2Id = pump.id)
                if (bracket) connectByIds(end1Id = pump.id, end2Id = sensor.id, name = "feed")
                if (dependency) dependency(client = house, supplier = interfaceOf(name = "Watering"))
            }

        fun layoutOf(diagram: KumlDiagram) =
            DiagramLayoutSetup.derive(diagram = diagram).layout(diagram = diagram, engine = ElkLayoutEngine()).result

        fun render(
            diagram: KumlDiagram,
            sample: String,
        ): String {
            val svg = KumlSvgRenderer.toSvg(diagram = diagram, layoutResult = layoutOf(diagram), theme = PlainTheme())
            SampleOutput.write(filename = "uml-parts/$sample.svg", content = svg)
            return svg
        }

        fun attr(
            element: String,
            name: String,
        ) = Regex(" $name=\"([^\"]+)\"").find(element)!!.groupValues[1].toFloat()

        fun partBoxes(svg: String): List<Box> =
            Regex("<rect[^>]*class=\"kuml-class kuml-part\"[^>]*>")
                .findAll(svg)
                .map { Box(attr(it.value, "x"), attr(it.value, "y"), attr(it.value, "width"), attr(it.value, "height")) }
                .toList()

        fun classSize(svg: String): Pair<Float, Float> {
            val rect = Regex("<g id=\"Greenhouse\"[^>]*>\\s*(<rect[^>]*>)").find(svg)!!.groupValues[1]
            return attr(rect, "width") to attr(rect, "height")
        }

        fun polylines(svg: String): List<List<Pair<Float, Float>>> =
            Regex("<polyline points=\"([^\"]+)\" class=\"kuml-connector\"")
                .findAll(svg)
                .map { match ->
                    match.groupValues[1].split(" ").map { it.substringBefore(",").toFloat() to it.substringAfter(",").toFloat() }
                }.toList()

        listOf(null, LayoutFlow.Right).forEach { flow ->
            test("parts are nested inside the class box, direction $flow") {
                val diagram = greenhouse(flow = flow)
                val svg = render(diagram = diagram, sample = "greenhouse-$flow")
                val body = svg.substringAfter("</defs>")
                body shouldContain "sensor : Hygrometer [2]"
                body shouldContain ": Pump"
                body shouldNotContain "«component»"
                body shouldNotContain "kuml-component"
                body shouldNotContain "underline"

                val (w, h) = classSize(svg)
                val parts = partBoxes(svg)
                parts.size shouldBe 3
                parts.forEach { part ->
                    part.x shouldBeGreaterThan 0f
                    (part.x + part.w) shouldBeLessThanOrEqual w
                    (part.y + part.h) shouldBeLessThanOrEqual h
                }
                parts.zipWithNext().forEach { (a, b) -> (a.y + a.h) shouldBeLessThanOrEqual b.y }
                val lines = polylines(svg)
                lines.size shouldBe 2
                lines.flatten().forEach { (x, y) ->
                    x shouldBeGreaterThanOrEqual 0f
                    x shouldBeLessThanOrEqual w
                    y shouldBeGreaterThanOrEqual 0f
                    y shouldBeLessThanOrEqual h
                }
                h shouldBe (
                    layoutOf(diagram)
                        .nodes
                        .getValue(NodeId("Greenhouse"))
                        .bounds.size.height plusOrMinus 0.5f
                )
            }
        }

        test("without edges the space below the last part matches the measured height") {
            val svg = render(diagram = greenhouse(flow = null, dependency = false), sample = "no-edges")
            val last = partBoxes(svg).last()
            val gap = classSize(svg).second - (last.y + last.h)
            gap shouldBeGreaterThanOrEqual 12f
            gap shouldBeLessThanOrEqual 20f
        }

        test("parts that are not neighbours are joined by an orthogonal bracket on the right") {
            val svg = render(diagram = greenhouse(flow = null, bracket = true), sample = "bracket")
            val bracket = polylines(svg).single { it.size == 4 }
            val parts = partBoxes(svg)
            bracket[1].first shouldBe bracket[2].first
            bracket[1].first shouldBeGreaterThan parts.maxOf { it.x + it.w }
            bracket[1].first shouldBeLessThanOrEqual classSize(svg).first
            bracket[0].second shouldBe bracket[1].second
            bracket[2].second shouldBe bracket[3].second
            svg shouldContain "feed"
        }

        test("connectors that touch a part never become layout edges, and parts are never nodes") {
            val diagram =
                compositeStructureDiagram(name = "d") {
                    lateinit var a: UmlPart
                    lateinit var b: UmlPart
                    classOf(name = "Greenhouse") {
                        a = part(name = "a", type = "A")
                        b = part(name = "b", type = "B")
                    }
                    val outside = classOf(name = "Outside")
                    connectByIds(end1Id = a.id, end2Id = b.id)
                    connectByIds(end1Id = "${a.id}::p", end2Id = b.id)
                    connectByIds(end1Id = a.id, end2Id = outside.id)
                }
            val graph = UmlLayoutBridge.toLayoutGraph(diagram = diagram)
            graph.edges.shouldBeEmpty()
            graph.nodes.map { it.id.value }.toSet() shouldBe setOf("Greenhouse", "Outside")
            polylines(render(diagram = diagram, sample = "undrawable")).size shouldBe 1
        }

        test("parts enlarge the box; a class without parts keeps its size") {
            fun size(diagram: KumlDiagram) = UmlContentSizeProvider(diagram = diagram).sizeOf(elementId = "A", elementKind = "UmlClass")
            val base = size(KumlDiagram(name = "d", elements = listOf(UmlClass(id = "A", name = "A"))))
            base.width shouldBe UmlContentSizeProvider.DEFAULT_W
            base.height shouldBe UmlContentSizeProvider.DEFAULT_H
            val withParts =
                size(
                    compositeStructureDiagram(name = "d") {
                        classOf(name = "A") {
                            part(name = "averylongpartname", type = "AVeryLongPartTypeName")
                            part(name = "b", type = "B")
                        }
                    },
                )
            withParts.width shouldBeGreaterThan base.width
            withParts.height shouldBeGreaterThan base.height
        }
    })
