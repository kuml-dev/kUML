package dev.kuml.io.svg.uml

import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.SampleOutput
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
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlSubstitution
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0016, UML-0017, UML-0018 in SVG. The layout is hand-built; no layout engine is involved. */
class UmlSubstitutionSvgTest :
    FunSpec(body = {
        test("substitution edge, end multiplicities and escaped redefinition") {
            val attribute =
                UmlProperty(
                    id = "A::x",
                    name = "x",
                    type = UmlTypeRef(name = "Long"),
                    isDerived = true,
                    redefinedProperty = "<y&\"}",
                )
            val diagram =
                KumlDiagram(
                    name = "d",
                    elements =
                        listOf(
                            UmlClass(id = "A", name = "A", attributes = listOf(attribute)),
                            UmlClass(id = "B", name = "B"),
                            UmlSubstitution(id = "s", clientId = "A", supplierId = "B"),
                            UmlAssociation(
                                id = "a",
                                ends =
                                    listOf(
                                        UmlAssociationEnd(
                                            typeId = "A",
                                            multiplicity = Multiplicity(lower = 0, upper = null, starShorthand = true),
                                        ),
                                        UmlAssociationEnd(typeId = "B", multiplicity = Multiplicity(lower = 0, upper = null)),
                                    ),
                            ),
                        ),
                )

            fun node(y: Float) = NodeLayout(bounds = Rect(origin = Point(x = 0f, y = y), size = Size(width = 260f, height = 80f)))
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 1L,
                    canvas = Size(width = 300f, height = 380f),
                    nodes = mapOf(NodeId("A") to node(0f), NodeId("B") to node(300f)),
                    edges =
                        mapOf(
                            EdgeId("s") to EdgeRoute.Direct(source = Point(x = 60f, y = 80f), target = Point(x = 60f, y = 300f)),
                            EdgeId("a") to EdgeRoute.Direct(source = Point(x = 200f, y = 80f), target = Point(x = 200f, y = 300f)),
                        ),
                    groups = emptyMap(),
                )
            val svg = KumlSvgRenderer.toSvg(diagram = diagram, layoutResult = layout, theme = PlainTheme())
            SampleOutput.write(filename = "uml-wave9/substitution.svg", content = svg)
            svg shouldContain "kuml-edge-dashed"
            svg shouldContain "«substitute»"
            val texts = Regex("<text[^>]*>\\s*(.*?)\\s*</text>").findAll(svg).map { it.groupValues[1] }.toList()
            texts shouldContain "*"
            texts shouldContain "0..*"
            svg shouldContain "/x: Long {redefines &lt;y&amp;"
            svg shouldNotContain "<y&"
            svg shouldNotContain "&amp;lt;"
        }
    })
