package dev.kuml.io.svg.uml

import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.SvgRenderOptions
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.bridge.UmlContentSizeProvider
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlTemplateParameter
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0041: a specializing template shows only its own parameters; inherited ones are read through the generalization arrow. */
class UmlTemplateSpecializationSvgTest :
    FunSpec(body = {
        test("the template box of a specialization lists own parameters only") {
            val diagram =
                KumlDiagram(
                    name = "Specialization",
                    elements =
                        listOf(
                            UmlClass(id = "Base", name = "Base", templateParameters = listOf(UmlTemplateParameter(name = "Tinherited"))),
                            UmlClass(id = "Sub", name = "Sub", templateParameters = listOf(UmlTemplateParameter(name = "Uown"))),
                            UmlGeneralization(id = "g", specificId = "Sub", generalId = "Base"),
                        ),
                )
            val sizes = UmlContentSizeProvider(diagram = diagram)
            val nodes =
                mapOf("Base" to Point(x = 0f, y = 0f), "Sub" to Point(x = 0f, y = 300f)).entries.associate { (id, origin) ->
                    NodeId(id) to NodeLayout(bounds = Rect(origin = origin, size = sizes.sizeOf(elementId = id, elementKind = "UmlClass")))
                }
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 1L,
                    canvas = dev.kuml.layout.Size(width = 400f, height = 500f),
                    nodes = nodes,
                    edges = mapOf(EdgeId("g") to EdgeRoute.Direct(source = Point(x = 50f, y = 300f), target = Point(x = 50f, y = 100f))),
                    groups = emptyMap(),
                )
            val svg = KumlSvgRenderer.toSvg(diagram = diagram, layoutResult = layout, theme = PlainTheme(), options = SvgRenderOptions())
            val sub = svg.substringAfter("<g id=\"Sub\"").substringBefore("</g>")
            sub shouldContain "Uown"
            sub shouldNotContain "Tinherited"
            svg.substringAfter("<g id=\"Base\"").substringBefore("</g>") shouldContain "Tinherited"
            (svg.split("stroke-dasharray=\"8 4\"").size - 1) shouldBe 2
        }
    })
