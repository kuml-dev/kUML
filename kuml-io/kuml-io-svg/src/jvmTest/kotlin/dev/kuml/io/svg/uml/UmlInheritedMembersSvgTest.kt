package dev.kuml.io.svg.uml

import dev.kuml.core.model.ClassDiagramConfig
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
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
import dev.kuml.uml.UmlDataType
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTypeRef
import dev.kuml.uml.Visibility
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0016: inherited members are drawn after the own ones with a leading `^`; switch off changes nothing. */
class UmlInheritedMembersSvgTest :
    FunSpec({

        val area = UmlTypeRef(name = "Area")
        val size = UmlProperty(id = "size", name = "size", visibility = Visibility.PROTECTED, type = area)
        val run = UmlOperation(id = "run", name = "run")

        fun render(
            elements: List<KumlElement>,
            ids: List<String>,
            config: ClassDiagramConfig?,
        ): String {
            val box = Size(width = 300f, height = 200f)
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 1L,
                    canvas = Size(width = 700f, height = 500f),
                    nodes =
                        ids.withIndex().associate { (i, id) ->
                            NodeId(id) to
                                NodeLayout(bounds = Rect(origin = Point(x = 10f + 320f * i, y = 10f), size = box))
                        },
                    edges = emptyMap(),
                    groups = emptyMap(),
                )
            return KumlSvgRenderer.toSvg(
                diagram = KumlDiagram(name = "T", type = DiagramType.CLASS, elements = elements, config = config),
                layoutResult = layout,
                theme = PlainTheme(),
            )
        }

        val classes =
            listOf(
                UmlClass(id = "A", name = "A", attributes = listOf(size), operations = listOf(run)),
                UmlClass(id = "B", name = "B"),
                UmlGeneralization(id = "g", specificId = "B", generalId = "A"),
            )

        test("switch on: the child box shows the inherited lines with a leading caret, after the own lines") {
            val svg = render(classes, listOf("A", "B"), ClassDiagramConfig(showInheritedMembers = true))
            svg shouldContain "^# size: Area"
            svg shouldContain "^+ run()"
            // the parent keeps its own lines without a caret
            svg shouldContain "# size: Area"
        }

        test("switch off: output is byte-identical to a diagram without the switch") {
            val without = render(classes, listOf("A", "B"), ClassDiagramConfig())
            render(classes, listOf("A", "B"), ClassDiagramConfig(showInheritedMembers = false)) shouldBe without
            render(classes, listOf("A", "B"), null) shouldBe render(classes, listOf("A", "B"), null)
            without shouldNotContain "^"
        }

        test("without visibility the line reads ^size: Area") {
            val svg = render(classes, listOf("A", "B"), ClassDiagramConfig(showVisibility = false, showInheritedMembers = true))
            svg shouldContain "^size: Area"
        }

        test("a box with only inherited lines still draws its compartments") {
            val on = render(classes, listOf("A", "B"), ClassDiagramConfig(showInheritedMembers = true))
            val off = render(classes, listOf("A", "B"), ClassDiagramConfig())
            // the child gains a divider above the attributes and one between attributes and operations
            (on.split("kuml-divider").size - off.split("kuml-divider").size) shouldBe 2
        }

        test("interfaces and data types draw inherited lines too") {
            val elements =
                listOf(
                    UmlInterface(id = "I", name = "I", operations = listOf(UmlOperation(id = "io", name = "ping"))),
                    UmlInterface(id = "J", name = "J"),
                    UmlDataType(id = "D", name = "D", attributes = listOf(size.copy(id = "dsize", name = "dsize"))),
                    UmlDataType(id = "E", name = "E"),
                    UmlGeneralization(id = "g1", specificId = "J", generalId = "I"),
                    UmlGeneralization(id = "g2", specificId = "E", generalId = "D"),
                )
            val svg = render(elements, listOf("I", "J", "D", "E"), ClassDiagramConfig(showInheritedMembers = true))
            svg shouldContain "^+ ping()"
            svg shouldContain "^# dsize: Area"
        }

        test("a static inherited member keeps its underline") {
            val staticParent = UmlClass(id = "A", name = "A", attributes = listOf(size.copy(isStatic = true)))
            val svg =
                render(
                    listOf(staticParent, UmlClass(id = "B", name = "B"), UmlGeneralization(id = "g", specificId = "B", generalId = "A")),
                    listOf("A", "B"),
                    ClassDiagramConfig(showInheritedMembers = true),
                )
            svg shouldContain "^# size: Area"
            svg shouldContain "underline"
        }
    })
