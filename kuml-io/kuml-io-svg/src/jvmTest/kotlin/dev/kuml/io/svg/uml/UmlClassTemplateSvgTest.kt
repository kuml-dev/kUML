package dev.kuml.io.svg.uml

import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.SampleOutput
import dev.kuml.io.svg.SvgRenderOptions
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.UmlContentSizeProvider
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlPart
import dev.kuml.uml.UmlTemplateBinding
import dev.kuml.uml.UmlTemplateParameter
import dev.kuml.uml.UmlTemplateSubstitution
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.floats.shouldBeGreaterThanOrEqual
import io.kotest.matchers.floats.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0003: template parameter box and binding edge. The layout is hand-built; no layout engine is involved. */
class UmlClassTemplateSvgTest :
    FunSpec(body = {
        fun attr(
            element: String,
            name: String,
        ) = Regex(" $name=\"([^\"]+)\"").find(element)!!.groupValues[1].toFloat()

        fun render(
            elements: List<dev.kuml.core.model.KumlElement>,
            positions: Map<String, Point>,
            edges: Map<EdgeId, EdgeRoute> = emptyMap(),
            padding: Float = SvgRenderOptions().paddingPx,
            sample: String,
        ): String {
            val diagram = KumlDiagram(name = "Templates", elements = elements)
            val sizes = UmlContentSizeProvider(diagram = diagram)
            val nodes =
                positions.entries.associate { (id, origin) ->
                    NodeId(id) to NodeLayout(bounds = Rect(origin = origin, size = sizes.sizeOf(elementId = id, elementKind = "UmlClass")))
                }
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 1L,
                    canvas =
                        Size(
                            width = nodes.values.maxOf { it.bounds.origin.x + it.bounds.size.width },
                            height = nodes.values.maxOf { it.bounds.origin.y + it.bounds.size.height },
                        ),
                    nodes = nodes,
                    edges = edges,
                    groups = emptyMap(),
                )
            val svg =
                KumlSvgRenderer.toSvg(
                    diagram = diagram,
                    layoutResult = layout,
                    theme = PlainTheme(),
                    options = SvgRenderOptions(paddingPx = padding),
                )
            SampleOutput.write(filename = "uml-templates/$sample.svg", content = svg)
            return svg
        }

        val three =
            listOf(
                UmlTemplateParameter(name = "Element", constrainingType = "Comparable<in Element>"),
                UmlTemplateParameter(name = "K"),
                UmlTemplateParameter(name = "V", default = "String"),
            )

        val variants =
            mapOf(
                "plain" to UmlClass(id = "Box", name = "Box", templateParameters = listOf(UmlTemplateParameter(name = "E"))),
                "long" to UmlClass(id = "Box", name = "AVeryLongTemplateContainerClassName", templateParameters = three),
                "stereotype" to
                    UmlClass(id = "Box", name = "Container", stereotypes = listOf("entity"), templateParameters = three),
                "parts" to
                    UmlClass(
                        id = "Box",
                        name = "Container",
                        templateParameters = three,
                        parts = listOf(UmlPart(id = "Box::p", name = "p", type = UmlTypeRef(name = "Part"))),
                    ),
            )

        variants.forEach { (label, cls) ->
            listOf(SvgRenderOptions().paddingPx, 0f).forEach { padding ->
                test("box position, title clearance and viewBox: $label, padding $padding") {
                    val svg =
                        render(
                            elements = listOf(cls),
                            positions = mapOf("Box" to Point(x = 0f, y = 0f)),
                            padding = padding,
                            sample = "$label-${padding.toInt()}",
                        )
                    val group = svg.substringAfter("<g id=\"Box\"")
                    val (tx, ty) =
                        Regex("translate\\(([^,]+),([^)]+)\\)").find(group)!!.destructured.let { (a, b) -> a.toFloat() to b.toFloat() }
                    val classRect = Regex("<rect[^>]*>").find(group)!!.value
                    val box = Regex("<rect[^>]*stroke-dasharray=\"8 4\"[^>]*>").find(group)!!.value
                    val width = attr(classRect, "width")
                    attr(box, "x") + attr(box, "width") shouldBe (width + 10f).plusOrMinus(0.1f)
                    attr(box, "y") shouldBe -10f

                    val title = Regex("<text[^>]*class=\"kuml-title\"[^>]*>").find(group)!!.value
                    val titleRight = width / 2f + cls.name.length * UmlContentSizeProvider.TITLE_CHAR_PX / 2f
                    attr(box, "x") shouldBeGreaterThanOrEqual titleRight
                    val divider = Regex("<line[^>]*class=\"kuml-divider\"[^>]*>").find(group)?.value
                    if (divider != null) {
                        attr(divider, "y1") shouldBeGreaterThanOrEqual attr(box, "y") + attr(box, "height")
                        attr(title, "y") shouldBeLessThanOrEqual attr(divider, "y1")
                    }
                    attr(classRect, "height") shouldBeGreaterThanOrEqual attr(box, "y") + attr(box, "height")

                    val view =
                        Regex("viewBox=\"([^\"]+)\"")
                            .find(svg)!!
                            .groupValues[1]
                            .split(" ")
                            .map { it.toFloat() }
                    tx + attr(box, "x") + attr(box, "width") shouldBeLessThanOrEqual view[2]
                    ty + attr(box, "y") shouldBeGreaterThanOrEqual 0f
                }
            }
        }

        fun bound(substitutions: List<UmlTemplateSubstitution>): String =
            render(
                elements =
                    listOf(
                        UmlClass(id = "Box", name = "Box", templateParameters = listOf(UmlTemplateParameter(name = "E"))),
                        UmlClass(id = "IntBox", name = "IntBox"),
                        UmlTemplateBinding(id = "b", boundId = "IntBox", templateId = "Box", substitutions = substitutions),
                    ),
                positions = mapOf("Box" to Point(x = 0f, y = 0f), "IntBox" to Point(x = 0f, y = 220f)),
                edges =
                    mapOf(
                        EdgeId("b") to EdgeRoute.Direct(source = Point(x = 80f, y = 220f), target = Point(x = 80f, y = 80f)),
                    ),
                sample = "binding-${substitutions.size}",
            )

        test("the binding edge is dashed and labelled") {
            val svg = bound(listOf(UmlTemplateSubstitution(formal = "E", actual = "Int")))
            svg shouldContain "kuml-edge-dashed"
            svg shouldContain "«bind»"
            svg shouldContain "&lt;E -&gt; Int&gt;"
        }

        test("without substitutions only the keyword is drawn") {
            val svg = bound(emptyList())
            svg shouldContain "«bind»"
            svg shouldNotContain "-&gt;"
        }

        test("parameter texts are escaped") {
            val svg =
                render(
                    elements =
                        listOf(
                            UmlClass(
                                id = "Box",
                                name = "Box",
                                templateParameters = listOf(UmlTemplateParameter(name = "<a&b>", default = "\"}")),
                            ),
                        ),
                    positions = mapOf("Box" to Point(x = 0f, y = 0f)),
                    sample = "escaped",
                )
            svg shouldContain "&lt;a&amp;b&gt;"
            svg shouldNotContain "<a&b>"
        }
    })
