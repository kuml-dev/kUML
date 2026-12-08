package dev.kuml.io.latex

import dev.kuml.core.model.KumlDiagram
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlPart
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0069: the parts compartment of a class in TikZ (the UML-0009 limit "LaTeX draws no parts" is lifted). */
class UmlClassPartsLatexTest :
    FunSpec(body = {
        fun tex(cls: UmlClass): String {
            val bounds = Rect(origin = Point(x = 10f, y = 10f), size = Size(width = 160f, height = 120f))
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 1L,
                    canvas = Size(width = 300f, height = 200f),
                    nodes = mapOf(NodeId("G") to NodeLayout(bounds = bounds)),
                    edges = emptyMap(),
                    groups = emptyMap(),
                )
            return KumlLatexRenderer.toLatex(diagram = KumlDiagram(name = "d", elements = listOf(cls)), layoutResult = layout)
        }

        val plain = UmlClass(id = "G", name = "G")

        test("a part is drawn as a box labelled name : Type [multiplicity] below a divider") {
            val part =
                UmlPart(
                    id = "G::contents",
                    name = "contents",
                    type = UmlTypeRef(name = "T"),
                    multiplicity = Multiplicity(lower = 0, upper = null),
                )
            val out = tex(plain.copy(parts = listOf(part)))
            out shouldContain "{contents : T [0..*]};"
            val partLine = out.lines().first { it.contains("{contents : T") }
            partLine shouldContain "draw, line width=0.6pt"
            // box 4 pt below the divider, which sits at the top of the parts block: 10 + 120 - (10 + 28 + 12) = 80
            out shouldContain "\\draw[line width=0.4pt] (10.000pt, -80.000pt) -- (170.000pt, -80.000pt);"
            partLine shouldContain "at (24.000pt, -90.000pt)"
        }

        test("an anonymous part and a part with the default multiplicity show no empty fragments") {
            val out = tex(plain.copy(parts = listOf(UmlPart(id = "G::p", type = UmlTypeRef(name = "P")))))
            out shouldContain "{: P};"
            out shouldNotContain "[]"
        }

        test("several parts are stacked with the layout gap") {
            val parts = listOf("a", "b").map { UmlPart(id = "G::$it", name = it, type = UmlTypeRef(name = "X")) }
            val out = tex(plain.copy(parts = parts))
            out shouldContain "{a : X};"
            out shouldContain "{b : X};"
            val ys =
                out
                    .lines()
                    .filter {
                        it.contains("{a : X}") || it.contains("{b : X}")
                    }.map { Regex("-(\\d+\\.\\d+)pt\\)").find(it)!!.groupValues[1].toFloat() }
            (ys[1] - ys[0]) shouldBe 38f
        }

        test("a class without parts produces the same TikZ as before") {
            val out = tex(plain)
            out shouldNotContain "line width=0.6pt, anchor=north west"
            out shouldNotContain "\\draw[line width=0.4pt]"
        }

        test("hostile part names are escaped") {
            val part = UmlPart(id = "G::p", name = "a_b & #1 \\input{x}", type = UmlTypeRef(name = "T_\$"))
            val out = tex(plain.copy(parts = listOf(part)))
            out shouldNotContain "\\input{x}"
            out shouldContain "a\\_b \\& \\#1 "
        }
    })
