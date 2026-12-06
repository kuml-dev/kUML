package dev.kuml.io.latex

import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.latex.uml.UmlEdgeLabels
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTypeRef
import dev.kuml.uml.Visibility
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0032 and UML-0026 in the LaTeX renderer. */
class UmlWave12LatexTest :
    FunSpec(body = {
        fun tex(cls: UmlClass): String {
            val bounds = Rect(origin = Point(x = 10f, y = 10f), size = Size(width = 160f, height = 100f))
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 1L,
                    canvas = Size(width = 300f, height = 200f),
                    nodes = mapOf(NodeId(cls.id) to NodeLayout(bounds = bounds)),
                    edges = emptyMap(),
                    groups = emptyMap(),
                )
            return KumlLatexRenderer.toLatex(diagram = KumlDiagram(name = "d", elements = listOf(cls)), layoutResult = layout)
        }

        fun attr(
            name: String,
            visibility: Visibility,
            multiplicity: Multiplicity = Multiplicity(),
        ) = UmlProperty(id = name, name = name, visibility = visibility, type = UmlTypeRef(name = "Int"), multiplicity = multiplicity)

        test("an unspecified visibility draws no mark in the class box") {
            val out =
                tex(
                    UmlClass(
                        id = "A",
                        name = "A",
                        attributes = listOf(attr("a", Visibility.PUBLIC), attr("b", Visibility.UNSPECIFIED)),
                        operations = listOf(UmlOperation(id = "o", name = "op", visibility = Visibility.UNSPECIFIED)),
                    ),
                )
            out shouldContain "+ a: Int"
            out shouldContain "b: Int"
            out shouldNotContain " b: Int\\"
            out shouldNotContain "- b: Int"
            out shouldContain "op()"
            out shouldNotContain "- op()"
        }

        test("symbolic multiplicities are drawn in attributes and edge labels, with LaTeX special characters escaped") {
            val m = Multiplicity(lower = 0, upper = null, upperSymbol = "a_b%&#")
            val out = tex(UmlClass(id = "A", name = "A", attributes = listOf(attr("x", Visibility.PUBLIC, m))))
            out shouldContain "[0..a\\_b\\%\\&\\#]"

            val labels =
                UmlEdgeLabels.of(
                    UmlAssociation(
                        id = "a",
                        ends =
                            listOf(
                                UmlAssociationEnd(typeId = "X", multiplicity = Multiplicity(lower = 0, upper = null, upperSymbol = "k")),
                                UmlAssociationEnd(
                                    typeId = "Y",
                                    multiplicity = Multiplicity(lower = 0, upper = null, lowerSymbol = "n+1", upperSymbol = "n+1"),
                                ),
                            ),
                    ),
                )
            labels.sourceMultiplicity shouldBe "0..k"
            labels.targetMultiplicity shouldBe "n+1"
        }
    })
