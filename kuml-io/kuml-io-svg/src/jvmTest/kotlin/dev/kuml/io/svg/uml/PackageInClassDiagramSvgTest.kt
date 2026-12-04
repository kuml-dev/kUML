package dev.kuml.io.svg.uml
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.layout.GroupId
import dev.kuml.layout.GroupLayout
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlPackage
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain

/** UML-0013: a package frame carries its name and folder tab in every diagram type, not only in package diagrams. */
class PackageInClassDiagramSvgTest :
    FunSpec({

        fun render(type: DiagramType): String {
            val a = UmlClass(id = "a", name = "A")
            val pkg = UmlPackage(id = "billing", name = "billing", members = listOf(a))
            val canvas = Size(width = 240f, height = 200f)
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 1L,
                    canvas = canvas,
                    nodes =
                        mapOf(
                            NodeId("a") to
                                NodeLayout(bounds = Rect(origin = Point(x = 20f, y = 48f), size = Size(width = 120f, height = 60f))),
                        ),
                    edges = emptyMap(),
                    groups = mapOf(GroupId("billing") to GroupLayout(bounds = Rect(origin = Point(x = 0f, y = 0f), size = canvas))),
                )
            val diagram = KumlDiagram(name = "m", type = type, elements = listOf(pkg))
            return KumlSvgRenderer
                .toSvg(diagram = diagram, layoutResult = layout, theme = PlainTheme())
                .lines()
                .joinToString("") { it.trim() }
        }

        test("class diagram draws the name and folder tab of a package") {
            val svg = render(DiagramType.CLASS)
            svg shouldContain "id=\"package-billing\""
            svg shouldContain ">billing<"
        }

        test("object diagram draws the package name") {
            render(DiagramType.OBJECT) shouldContain ">billing<"
        }

        test("package diagram draws the same package group as before") {
            fun group(svg: String): String = svg.substringAfter("id=\"package-billing\"").substringBefore("</g>")

            group(render(DiagramType.PACKAGE)) shouldContain ">billing<"
            check(group(render(DiagramType.PACKAGE)) == group(render(DiagramType.CLASS)))
        }
    })
