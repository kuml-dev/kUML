package dev.kuml.io.latex

import dev.kuml.core.model.KumlDiagram
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlPart
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** UML-0009 limit: TikZ ignores parts. */
class UmlClassPartsLatexTest :
    FunSpec(body = {
        test("parts do not change the TikZ output") {
            val bounds = Rect(origin = Point(x = 10f, y = 10f), size = Size(width = 120f, height = 80f))
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 1L,
                    canvas = Size(width = 300f, height = 200f),
                    nodes = mapOf(NodeId("G") to NodeLayout(bounds = bounds)),
                    edges = emptyMap(),
                    groups = emptyMap(),
                )

            fun tex(cls: UmlClass) =
                KumlLatexRenderer.toLatex(diagram = KumlDiagram(name = "d", elements = listOf(cls)), layoutResult = layout)
            val plain = UmlClass(id = "G", name = "G")
            val part = UmlPart(id = "G::p", name = "p", type = UmlTypeRef(name = "P"))
            tex(plain.copy(parts = listOf(part))) shouldBe tex(plain)
        }
    })
