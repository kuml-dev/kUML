package dev.kuml.io.latex

import dev.kuml.core.model.ClassDiagramConfig
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTypeRef
import dev.kuml.uml.Visibility
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0016: inherited members get a leading (escaped) caret in LaTeX; switch off changes nothing. */
class InheritedMembersLatexTest :
    StringSpec({

        val elements =
            listOf(
                UmlClass(
                    id = "A",
                    name = "A",
                    attributes =
                        listOf(
                            UmlProperty(id = "s", name = "size", visibility = Visibility.PUBLIC, type = UmlTypeRef(name = "Area")),
                        ),
                    operations = listOf(UmlOperation(id = "o", name = "run")),
                ),
                UmlClass(id = "B", name = "B"),
                UmlGeneralization(id = "g", specificId = "B", generalId = "A"),
            )

        fun tex(config: ClassDiagramConfig?): String =
            KumlLatexRenderer.toLatex(
                diagram = KumlDiagram(name = "d", type = DiagramType.CLASS, elements = elements, config = config),
                layoutResult =
                    LayoutResult(
                        engineId = LayoutEngineId("test"),
                        seed = 1L,
                        canvas = Size(width = 600f, height = 200f),
                        nodes =
                            mapOf(
                                NodeId("A") to
                                    NodeLayout(bounds = Rect(origin = Point(x = 0f, y = 0f), size = Size(width = 200f, height = 120f))),
                                NodeId("B") to
                                    NodeLayout(bounds = Rect(origin = Point(x = 300f, y = 0f), size = Size(width = 200f, height = 120f))),
                            ),
                        edges = emptyMap(),
                        groups = emptyMap(),
                    ),
            )

        "switch on: B shows the inherited lines with an escaped caret" {
            val on = tex(ClassDiagramConfig(showInheritedMembers = true))
            on shouldContain "\\textasciicircum{}+ size: Area"
            on shouldContain "\\textasciicircum{}+ run()"
            // B gains two compartments: two more dividers than the switch-off output
            val dividers = { s: String -> "\\\\draw\\[line width=0\\.4pt\\]".toRegex().findAll(s).count() }
            (dividers(on) - dividers(tex(ClassDiagramConfig()))) shouldBe 2
        }

        "switch off: output is identical to a diagram without the switch" {
            val off = tex(ClassDiagramConfig(showInheritedMembers = false))
            off shouldBe tex(ClassDiagramConfig())
            off shouldNotContain "textasciicircum"
        }
    })
