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
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlParameterSet
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0050: detail lines in LaTeX are indented, small and muted; braces and bars are escaped. */
class OperationDetailsLatexTest :
    StringSpec({
        val op =
            UmlOperation(
                id = "o",
                name = "find",
                parameters = listOf(UmlParameter(id = "p1", name = "a_b", type = UmlTypeRef(name = "Int"))),
                parameterSets = listOf(UmlParameterSet(id = "s", name = "byA", parameterIds = listOf("p1"))),
                methodIds = listOf("m#1"),
            )

        fun tex(
            config: ClassDiagramConfig?,
            operation: UmlOperation,
        ): String =
            KumlLatexRenderer.toLatex(
                diagram =
                    KumlDiagram(
                        name = "d",
                        type = DiagramType.CLASS,
                        elements = listOf(UmlClass(id = "A", name = "A", operations = listOf(operation))),
                        config = config,
                    ),
                layoutResult =
                    LayoutResult(
                        engineId = LayoutEngineId("test"),
                        seed = 1L,
                        canvas = Size(width = 300f, height = 200f),
                        nodes =
                            mapOf(
                                NodeId("A") to
                                    NodeLayout(bounds = Rect(origin = Point(x = 0f, y = 0f), size = Size(width = 200f, height = 120f))),
                            ),
                        edges = emptyMap(),
                        groups = emptyMap(),
                    ),
            )

        "the detail lines are small, muted and escaped" {
            val out = tex(null, op)
            out shouldContain "\\scriptsize, text=black!60"
            out shouldContain "\\{parameterSets: byA(a\\_b)\\}"
            out shouldContain "\\{method: m\\#1\\}"
        }

        "a bar and the ellipsis are written as safe macros" {
            val many = op.copy(parameterSets = (1..9).map { UmlParameterSet(id = "s$it", name = "s$it", parameterIds = listOf("p1")) })
            val out = tex(null, many)
            out shouldContain "\\textbar{}"
            out shouldContain "\\ldots{}"
        }

        "switched off, the output equals that of an operation without sets and methods" {
            val off = tex(ClassDiagramConfig(showOperationDetails = false), op)
            off shouldBe tex(null, op.copy(parameterSets = emptyList(), methodIds = emptyList()))
            off shouldNotContain "text=black!60"
        }
    })
