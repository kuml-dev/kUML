package dev.kuml.io.svg.uml

import dev.kuml.core.dsl.objectDiagram
import dev.kuml.core.model.layout.LayoutFlow
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.DiagramLayoutSetup
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.UmlClass
import dev.kuml.uml.dsl.layout
import dev.kuml.uml.dsl.literal
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe

/** UML-0006: two opposite navigable links laid out for real stay two lines, and no role name covers an arrowhead. */
class ObjectDiagramOppositeLinksLayoutTest :
    FunSpec({

        fun overlap(
            a: Rect,
            b: Rect,
        ): Boolean =
            a.origin.x < b.origin.x + b.size.width &&
                b.origin.x < a.origin.x + a.size.width &&
                a.origin.y < b.origin.y + b.size.height &&
                b.origin.y < a.origin.y + a.size.height

        for (flow in listOf(LayoutFlow.Right, LayoutFlow.Down)) {
            test("flow $flow") {
                val item = UmlClass(id = "Item", name = "Item")
                val diagram =
                    objectDiagram(name = "pair") {
                        layout { direction = flow }
                        val a = instanceOf(classifier = item, name = "a") { value(literal("1")) }
                        val b = instanceOf(classifier = item, name = "b")
                        link(from = a, to = b, targetRole = "next", navigable = true)
                        link(from = b, to = a, targetRole = "previous", navigable = true)
                    }
                val layout = DiagramLayoutSetup.derive(diagram = diagram).layout(diagram = diagram, engine = ElkLayoutEngine()).result
                val svg = KumlSvgRenderer.toSvg(diagram = diagram, layoutResult = layout, theme = PlainTheme())

                val routes = layout.edges.values.toList()
                routes shouldHaveSize 2
                withClue(routes) {
                    // Not the same line drawn in two directions.
                    (setOf(routes[0].source, routes[0].target) == setOf(routes[1].source, routes[1].target)) shouldBe false
                }

                val heads =
                    Regex("""<path d="M ([\d.-]+),([\d.-]+) L ([\d.-]+),([\d.-]+) L ([\d.-]+),([\d.-]+)"""")
                        .findAll(svg)
                        .map { m ->
                            val v = m.groupValues.drop(1).map { it.toFloat() }
                            val xs = listOf(v[0], v[2], v[4])
                            val ys = listOf(v[1], v[3], v[5])
                            Rect(
                                origin = Point(x = xs.min(), y = ys.min()),
                                size = Size(width = xs.max() - xs.min(), height = ys.max() - ys.min()),
                            )
                        }.toList()
                heads shouldHaveSize 2

                val labels =
                    Regex("""<text class="kuml-small" x="([\d.-]+)" y="([\d.-]+)" text-anchor="middle">\s*(next|previous)""")
                        .findAll(svg)
                        .map { m ->
                            val width = m.groupValues[3].length * 6f + 6f
                            Rect(
                                origin = Point(x = m.groupValues[1].toFloat() - width / 2f, y = m.groupValues[2].toFloat() - 10f),
                                size = Size(width = width, height = 13f),
                            )
                        }.toList()
                labels shouldHaveSize 2
                withClue("labels=$labels heads=$heads routes=$routes") {
                    labels.any { label -> heads.any { overlap(label, it) } } shouldBe false
                }
            }
        }
    })
