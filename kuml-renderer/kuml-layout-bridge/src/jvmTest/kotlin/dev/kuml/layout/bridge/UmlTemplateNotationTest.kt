package dev.kuml.layout.bridge

import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlMetaValue
import dev.kuml.core.model.layout.LayoutMetaKeys
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EndpointRef
import dev.kuml.layout.LayoutEdge
import dev.kuml.layout.LayoutGraph
import dev.kuml.layout.LayoutNode
import dev.kuml.layout.NodeId
import dev.kuml.layout.Size
import dev.kuml.uml.MAX_BOUND_NAME_CHARS
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlTemplateBinding
import dev.kuml.uml.UmlTemplateParameter
import dev.kuml.uml.UmlTemplateSubstitution
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.shouldBe

/** UML-0027 view, UML-0034 orientation and row geometry. */
class UmlTemplateNotationTest :
    FunSpec(body = {
        fun cls(id: String) = LayoutNode(id = NodeId(id), intrinsicSize = Size(width = 120f, height = 60f))

        fun diagram(boundName: Boolean) =
            KumlDiagram(
                name = "m",
                elements =
                    listOf(
                        UmlClass(id = "Store", name = "Store", templateParameters = listOf(UmlTemplateParameter(name = "T"))),
                        UmlClass(id = "B", name = "B"),
                        UmlTemplateBinding(
                            id = "bind::B-->Store",
                            boundId = "B",
                            templateId = "Store",
                            substitutions =
                                listOf(
                                    UmlTemplateSubstitution(formal = "T", actual = "Item"),
                                    UmlTemplateSubstitution(formal = "U", actual = "Y"),
                                ),
                            metadata =
                                if (boundName) {
                                    mapOf(
                                        LayoutMetaKeys.TEMPLATE_BINDING_STYLE to KumlMetaValue.Text("boundName"),
                                    )
                                } else {
                                    emptyMap()
                                },
                        ),
                    ),
            )

        test("UML-0034: bind:: edges are reversed like generalisations, others keep their direction") {
            fun edge(id: String) =
                LayoutEdge(id = EdgeId(id), source = EndpointRef(nodeId = NodeId("B")), target = EndpointRef(nodeId = NodeId("T")))
            val g = LayoutGraph(nodes = listOf(cls("B"), cls("T")), edges = listOf(edge("bind::B-->T"), edge("assoc::B-T"), edge("own")))
            val rev = LayoutSpecRunner.reverseGeneralizations(g).edges.associateBy { it.id.value }
            rev.getValue("bind::B-->T").source.nodeId shouldBe NodeId("T")
            rev.getValue("assoc::B-T").source.nodeId shouldBe NodeId("B")
            rev.getValue("own").source.nodeId shouldBe NodeId("B")
        }

        test("UML-0027: the view titles the bound class and hides the template and the binding") {
            val d = diagram(boundName = true)
            val view = UmlBoundNameView.apply(d)
            view.elements.size shouldBe 1
            (view.elements.single() as UmlClass).name shouldBe "B : Store<T -> Item, U -> Y>"
            UmlBoundNameView.isBoundTitle(view.elements.single() as UmlClass) shouldBe true
            // UML-0037: a second apply does not title the class twice.
            (UmlBoundNameView.apply(view).elements.single() as UmlClass).name shouldBe "B : Store<T -> Item, U -> Y>"
            // The model keeps everything.
            d.elements.size shouldBe 3
            UmlBoundNameView.apply(view) shouldBe view
        }

        test("UML-0037: a bound class without an own name keeps the short title, a long name is cut") {
            val d = diagram(boundName = true)
            val anonymous = d.copy(elements = d.elements.map { if (it.id == "B") (it as UmlClass).copy(name = "  ") else it })
            (UmlBoundNameView.apply(anonymous).elements.single() as UmlClass).name shouldBe "Store<T -> Item, U -> Y>"
            val long = d.copy(elements = d.elements.map { if (it.id == "B") (it as UmlClass).copy(name = "N".repeat(500)) else it })
            val title = (UmlBoundNameView.apply(long).elements.single() as UmlClass).name
            title.startsWith("N".repeat(MAX_BOUND_NAME_CHARS) + " : Store<") shouldBe true
        }

        test("UML-0037: a bound class without features is as high as its title, an arrow binding keeps the default") {
            val bound = UmlContentSizeProvider(diagram = diagram(boundName = true)).sizeOf(elementId = "B", elementKind = "class")
            val arrow = UmlContentSizeProvider(diagram = diagram(boundName = false)).sizeOf(elementId = "B", elementKind = "class")
            bound.height shouldBe 32f
            arrow.height shouldBe 80f
            check(bound.width > arrow.width) { "the title widens the box: ${bound.width} vs ${arrow.width}" }
        }

        test("UML-0027: an arrow binding or a template with another relationship is left as it is") {
            val arrow = diagram(boundName = false)
            UmlBoundNameView.apply(arrow) shouldBe arrow
        }

        test("UML-0034: row geometry, gaps follow the connector names") {
            val widths = listOf(60f, 80f, 60f)
            val plain = UmlPartsRowGeometry.layout(widths = widths, spans = emptyList())
            plain.xs shouldBe listOf(0f, 90f, 200f)
            plain.contentWidth shouldBe 260f
            plain.bracketDepth shouldBe 0f
            val named =
                UmlPartsRowGeometry.layout(
                    widths = widths,
                    spans =
                        listOf(
                            UmlPartsRowGeometry.Span(from = 0, to = 1, nameLength = 10),
                            UmlPartsRowGeometry.Span(from = 2, to = 1, nameLength = 0),
                        ),
                )
            named.xs[1] shouldBe (60f + 10 * 6.6f + 8f).plusOrMinus(0.001f)
            val bracket =
                UmlPartsRowGeometry.layout(
                    widths = widths,
                    spans = listOf(UmlPartsRowGeometry.Span(from = 0, to = 2, nameLength = 0)),
                )
            bracket.bracketDepth shouldBe 12f
            UmlPartsRowGeometry.bracketOffset(10) shouldBe 26f
        }
    })
