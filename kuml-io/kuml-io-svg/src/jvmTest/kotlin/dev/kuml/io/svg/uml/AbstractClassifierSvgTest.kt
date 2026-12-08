package dev.kuml.io.svg.uml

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
import dev.kuml.uml.UmlActor
import dev.kuml.uml.UmlComponent
import dev.kuml.uml.UmlEnumeration
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlTypeRef
import dev.kuml.uml.UmlUseCase
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0043: an abstract interface, enumeration, component, actor or use case is set in italics. */
class AbstractClassifierSvgTest :
    FunSpec({
        fun svgOf(element: KumlElement): String {
            val diagram = KumlDiagram(name = "T", type = DiagramType.CLASS, elements = listOf(element))
            val id = (element as dev.kuml.uml.UmlNamedElement).id
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 1L,
                    canvas = Size(width = 300f, height = 200f),
                    nodes =
                        mapOf(
                            NodeId(id) to
                                NodeLayout(bounds = Rect(origin = Point(x = 10f, y = 10f), size = Size(width = 200f, height = 120f))),
                        ),
                    edges = emptyMap(),
                    groups = emptyMap(),
                )
            return KumlSvgRenderer.toSvg(diagram = diagram, layoutResult = layout, theme = PlainTheme())
        }

        val abstractMarker = "kuml-title-abstract"

        test("abstract classifiers carry the italic title class and font style") {
            val elements =
                listOf(
                    UmlInterface(id = "i", name = "AbstractIface", isAbstract = true),
                    UmlEnumeration(id = "e", name = "AbstractEnum", isAbstract = true),
                    UmlComponent(id = "c", name = "AbstractComp", isAbstract = true),
                    UmlActor(id = "a", name = "AbstractActor", isAbstract = true),
                    UmlUseCase(id = "u", name = "AbstractUseCase", isAbstract = true),
                )
            for (element in elements) {
                val svg = svgOf(element)
                svg shouldContain "$abstractMarker\""
                svg shouldContain "font-style=\"italic\""
            }
        }

        test("a concrete classifier is not italic") {
            val elements =
                listOf(
                    UmlInterface(id = "i", name = "I"),
                    UmlEnumeration(id = "e", name = "E"),
                    UmlComponent(id = "c", name = "C"),
                    UmlActor(id = "a", name = "A"),
                    UmlUseCase(id = "u", name = "U"),
                    UmlInterface(id = "i", name = "FinalLeaf", isFinalSpecialization = true, isLeaf = true),
                )
            for (element in elements) {
                val svg = svgOf(element)
                // the stylesheet defines the class once; no element uses it
                svg shouldNotContain "class=\"kuml-title kuml-title-abstract\""
                svg shouldNotContain "kuml-body kuml-title-abstract"
                svg shouldNotContain "font-style=\"italic\""
            }
        }

        test("operation and parameter flags are drawn in the feature lines") {
            val op =
                UmlOperation(
                    id = "i.o",
                    name = "size",
                    isQuery = true,
                    parameters =
                        listOf(
                            UmlParameter(id = "p", name = "n", type = UmlTypeRef(name = "Int"), isOrdered = true, isStream = true),
                        ),
                )
            val svg = svgOf(UmlInterface(id = "i", name = "I", operations = listOf(op)))
            svg shouldContain "n: Int {ordered, stream}"
            svg shouldContain "{query}"
        }
    })
