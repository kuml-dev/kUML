package dev.kuml.io.svg.uml

import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/**
 * UML-0009: a class without parts renders byte-identically to the output before parts existed.
 * The golden file was produced by the renderer before the change. The layout is hand-built, so no
 * layout engine and no font metrics are involved. The version comment is removed before comparing.
 */
class UmlClassNoPartsGoldenTest :
    FunSpec(body = {
        test("class without parts renders as before") {
            val cls =
                UmlClass(
                    id = "Order",
                    name = "Order",
                    stereotypes = listOf("entity"),
                    attributes = listOf(UmlProperty(id = "Order::total", name = "total", type = UmlTypeRef(name = "Money"))),
                    operations = listOf(UmlOperation(id = "Order::pay", name = "pay")),
                )
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 1L,
                    canvas = Size(width = 260f, height = 160f),
                    nodes =
                        mapOf(
                            NodeId("Order") to
                                NodeLayout(bounds = Rect(origin = Point(x = 10f, y = 10f), size = Size(width = 200f, height = 110f))),
                        ),
                    edges = emptyMap(),
                    groups = emptyMap(),
                )
            val svg =
                KumlSvgRenderer.toSvg(
                    diagram = KumlDiagram(name = "Golden", elements = listOf(cls)),
                    layoutResult = layout,
                    theme = PlainTheme(),
                )
            val expected =
                checkNotNull(javaClass.getResourceAsStream("/uml-parts/class-without-parts.svg")) { svg }
                    .use { it.readBytes().decodeToString() }

            fun normalise(text: String) = text.replace(Regex("<!--.*?-->"), "")
            normalise(svg) shouldBe normalise(expected)
        }
    })
