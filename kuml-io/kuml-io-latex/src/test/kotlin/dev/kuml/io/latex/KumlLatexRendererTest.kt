package dev.kuml.io.latex

import dev.kuml.core.model.ClassDiagramConfig
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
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
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlInstanceValue
import dev.kuml.uml.UmlLink
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlSlot
import dev.kuml.uml.UmlTypeRef
import dev.kuml.uml.Visibility
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.string.shouldStartWith

/**
 * End-to-end behaviour for [KumlLatexRenderer] — the V2.0.2 MVP entry point.
 *
 * The strategy is two-pronged:
 *   1. **Structural assertions** on the produced TikZ source — every node
 *      lands at the expected coordinate, every relationship style is picked
 *      correctly, escaping survives stereotypes, etc.
 *   2. A **determinism check** — the same input must produce byte-identical
 *      output, mirroring the existing `KumlSvgRendererTest` invariant. This
 *      is what makes the LaTeX backend goldfile-testable.
 */
class KumlLatexRendererTest :
    StringSpec({

        "single class produces a tikzpicture block" {
            val diagram =
                KumlDiagram(
                    name = "Test",
                    elements = listOf(UmlClass(id = "cls1", name = "Order")),
                )
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 1L,
                    canvas = Size(width = 300f, height = 200f),
                    nodes =
                        mapOf(
                            NodeId("cls1") to
                                NodeLayout(bounds = Rect(origin = Point(x = 10f, y = 10f), size = Size(width = 120f, height = 80f))),
                        ),
                    edges = emptyMap(),
                    groups = emptyMap(),
                )

            val tex = KumlLatexRenderer.toLatex(diagram = diagram, layoutResult = layout)

            tex shouldContain "\\begin{tikzpicture}"
            tex shouldContain "\\end{tikzpicture}"
            tex shouldContain "Order"
            // Layout origin (10,10) → TikZ (10pt, -10pt). Hard-coded so a drifting
            // axis-flip would fail loudly.
            tex shouldContain "at (10.000pt, -10.000pt)"
            // Snippet mode by default — no \documentclass.
            tex shouldNotContain "\\documentclass"

            SampleOutput.write(filename = "uml/single-class-snippet.tex", content = tex)
        }

        "standalone mode wraps the picture in a complete document" {
            val diagram =
                KumlDiagram(
                    name = "Test",
                    elements = listOf(UmlClass(id = "cls1", name = "Order")),
                )
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 1L,
                    canvas = Size(width = 300f, height = 200f),
                    nodes =
                        mapOf(
                            NodeId("cls1") to
                                NodeLayout(bounds = Rect(origin = Point(x = 10f, y = 10f), size = Size(width = 120f, height = 80f))),
                        ),
                    edges = emptyMap(),
                    groups = emptyMap(),
                )

            val tex =
                KumlLatexRenderer.toLatex(
                    diagram = diagram,
                    layoutResult = layout,
                    options = LatexRenderOptions(standalone = true),
                )

            tex shouldStartWith "\\documentclass[border=10pt]{standalone}"
            tex shouldContain "\\usepackage{tikz}"
            tex shouldContain "\\usetikzlibrary{arrows.meta"
            tex shouldContain "\\begin{document}"
            tex shouldContain "\\end{document}"

            SampleOutput.write(filename = "uml/single-class-standalone.tex", content = tex)
        }

        "deterministic — same input yields byte-identical output" {
            val diagram =
                KumlDiagram(
                    name = "Test",
                    elements =
                        listOf(
                            UmlClass(id = "a", name = "A"),
                            UmlClass(id = "b", name = "B"),
                        ),
                )
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 7L,
                    canvas = Size(width = 500f, height = 400f),
                    nodes =
                        mapOf(
                            NodeId("a") to
                                NodeLayout(bounds = Rect(origin = Point(x = 10f, y = 10f), size = Size(width = 100f, height = 60f))),
                            NodeId("b") to
                                NodeLayout(bounds = Rect(origin = Point(x = 150f, y = 10f), size = Size(width = 100f, height = 60f))),
                        ),
                    edges = emptyMap(),
                    groups = emptyMap(),
                )

            val one = KumlLatexRenderer.toLatex(diagram = diagram, layoutResult = layout)
            val two = KumlLatexRenderer.toLatex(diagram = diagram, layoutResult = layout)
            one shouldBe two
        }

        "class with attributes and operations emits all three compartments" {
            val cls =
                UmlClass(
                    id = "Order",
                    name = "Order",
                    attributes =
                        listOf(
                            UmlProperty(
                                id = "orderId",
                                name = "orderId",
                                visibility = Visibility.PRIVATE,
                                type = UmlTypeRef(name = "String"),
                            ),
                            UmlProperty(
                                id = "total",
                                name = "total",
                                visibility = Visibility.PUBLIC,
                                type = UmlTypeRef(name = "Money"),
                            ),
                        ),
                    operations =
                        listOf(
                            UmlOperation(
                                id = "place",
                                name = "place",
                                visibility = Visibility.PUBLIC,
                                parameters = listOf(UmlParameter(id = "p1", name = "customer", type = UmlTypeRef(name = "Customer"))),
                                returnType = UmlTypeRef(name = "Receipt"),
                            ),
                        ),
                )
            val diagram = KumlDiagram(name = "T", elements = listOf(cls))
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 1L,
                    canvas = Size(width = 400f, height = 300f),
                    nodes =
                        mapOf(
                            NodeId("Order") to
                                NodeLayout(bounds = Rect(origin = Point(x = 0f, y = 0f), size = Size(width = 200f, height = 180f))),
                        ),
                    edges = emptyMap(),
                    groups = emptyMap(),
                )

            val tex = KumlLatexRenderer.toLatex(diagram = diagram, layoutResult = layout)

            // Header name. Inside the compartmented variant the name is wrapped
            // in the tabular env, so we just check that the literal name appears
            // somewhere in the output.
            tex shouldContain "Order"
            // Attributes — with visibility glyphs.
            tex shouldContain "- orderId: String"
            tex shouldContain "+ total: Money"
            // Operation with parameter and return type.
            tex shouldContain "+ place(customer: Customer): Receipt"
            // Two compartment dividers (between header/attrs and attrs/ops).
            val dividerCount = "\\\\draw\\[line width=0\\.4pt\\]".toRegex().findAll(tex).count()
            dividerCount shouldBe 2

            SampleOutput.write(filename = "uml/class-with-attributes-and-operations.tex", content = tex)
        }

        "multiplicity, readOnly, blank types and showVisibility = false reach the TikZ output" {
            val cls =
                UmlClass(
                    id = "C",
                    name = "C",
                    attributes =
                        listOf(
                            UmlProperty(
                                id = "a",
                                name = "optional",
                                type = UmlTypeRef(name = "Int"),
                                multiplicity = Multiplicity(lower = 0, upper = 1),
                                isReadOnly = true,
                            ),
                            UmlProperty(id = "b", name = "untyped", type = UmlTypeRef(name = "")),
                        ),
                    operations = listOf(UmlOperation(id = "o", name = "run")),
                )
            val tex =
                KumlLatexRenderer.toLatex(
                    diagram =
                        KumlDiagram(
                            name = "d",
                            type = DiagramType.CLASS,
                            elements = listOf(cls),
                            config = ClassDiagramConfig(showVisibility = false),
                        ),
                    layoutResult =
                        LayoutResult(
                            engineId = LayoutEngineId("test"),
                            seed = 1L,
                            canvas = Size(width = 300f, height = 200f),
                            nodes =
                                mapOf(
                                    NodeId("C") to
                                        NodeLayout(bounds = Rect(origin = Point(x = 0f, y = 0f), size = Size(width = 200f, height = 120f))),
                                ),
                            edges = emptyMap(),
                            groups = emptyMap(),
                        ),
                )

            tex shouldContain "{optional: Int [0..1] \\{readOnly\\}}"
            tex shouldContain "{untyped}"
            tex shouldContain "{run()}"
            tex shouldNotContain "untyped:"
            tex shouldNotContain "untyped :"
        }

        "association edge picks the kuml-association style and direct route" {
            val a = UmlClass(id = "A", name = "A")
            val b = UmlClass(id = "B", name = "B")
            val assoc =
                UmlAssociation(
                    id = "assoc1",
                    ends =
                        listOf(
                            UmlAssociationEnd(typeId = "A", multiplicity = Multiplicity()),
                            UmlAssociationEnd(typeId = "B", multiplicity = Multiplicity()),
                        ),
                )
            val diagram = KumlDiagram(name = "T", elements = listOf(a, b, assoc))
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 1L,
                    canvas = Size(width = 500f, height = 300f),
                    nodes =
                        mapOf(
                            NodeId(
                                "A",
                            ) to NodeLayout(bounds = Rect(origin = Point(x = 0f, y = 0f), size = Size(width = 80f, height = 60f))),
                            NodeId("B") to
                                NodeLayout(bounds = Rect(origin = Point(x = 200f, y = 0f), size = Size(width = 80f, height = 60f))),
                        ),
                    edges =
                        mapOf(
                            EdgeId("assoc1") to EdgeRoute.Direct(source = Point(x = 80f, y = 30f), target = Point(x = 200f, y = 30f)),
                        ),
                    groups = emptyMap(),
                )

            val tex = KumlLatexRenderer.toLatex(diagram = diagram, layoutResult = layout)

            tex shouldContain "\\draw[kuml-association, -]"
            tex shouldContain "(80.000pt, -30.000pt) -- (200.000pt, -30.000pt)"

            SampleOutput.write(filename = "uml/association.tex", content = tex)
        }

        "generalization edge picks the kuml-generalization style with hollow triangle" {
            val child = UmlClass(id = "Child", name = "Child")
            val parent = UmlClass(id = "Parent", name = "Parent")
            val gen = UmlGeneralization(id = "gen1", specificId = "Child", generalId = "Parent")
            val diagram = KumlDiagram(name = "T", elements = listOf(child, parent, gen))
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 1L,
                    canvas = Size(width = 300f, height = 400f),
                    nodes =
                        mapOf(
                            NodeId("Child") to
                                NodeLayout(bounds = Rect(origin = Point(x = 50f, y = 200f), size = Size(width = 80f, height = 50f))),
                            NodeId("Parent") to
                                NodeLayout(bounds = Rect(origin = Point(x = 50f, y = 50f), size = Size(width = 80f, height = 50f))),
                        ),
                    edges =
                        mapOf(
                            EdgeId("gen1") to
                                EdgeRoute.OrthogonalRounded(
                                    source = Point(x = 90f, y = 200f),
                                    target = Point(x = 90f, y = 100f),
                                    waypoints = emptyList(),
                                    cornerRadiusPx = 4f,
                                ),
                        ),
                    groups = emptyMap(),
                )

            val tex = KumlLatexRenderer.toLatex(diagram = diagram, layoutResult = layout)
            tex shouldContain "\\draw[kuml-generalization]"
            // Hollow triangle (open Triangle) comes from the picture-level style block.
            tex shouldContain "Triangle[length=3mm, open]"

            SampleOutput.write(filename = "uml/generalization.tex", content = tex)
        }

        "stereotypes survive the escape and end up in the header line" {
            val cls =
                UmlClass(
                    id = "Brake",
                    name = "BrakeAssist",
                    stereotypes = listOf("SoftwareComponent"),
                )
            val diagram = KumlDiagram(name = "T", elements = listOf(cls))
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 1L,
                    canvas = Size(width = 300f, height = 200f),
                    nodes =
                        mapOf(
                            NodeId("Brake") to
                                NodeLayout(bounds = Rect(origin = Point(x = 0f, y = 0f), size = Size(width = 160f, height = 100f))),
                        ),
                    edges = emptyMap(),
                    groups = emptyMap(),
                )

            val tex = KumlLatexRenderer.toLatex(diagram = diagram, layoutResult = layout)

            tex shouldContain "\\guillemotleft{}SoftwareComponent\\guillemotright{}"
            tex shouldContain "BrakeAssist"
        }

        "TikZ node IDs are sanitised — dots and slashes become underscores" {
            val cls = UmlClass(id = "pkg.sub/A", name = "A")
            val diagram = KumlDiagram(name = "T", elements = listOf(cls))
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 1L,
                    canvas = Size(width = 200f, height = 100f),
                    nodes =
                        mapOf(
                            NodeId("pkg.sub/A") to
                                NodeLayout(bounds = Rect(origin = Point(x = 0f, y = 0f), size = Size(width = 80f, height = 40f))),
                        ),
                    edges = emptyMap(),
                    groups = emptyMap(),
                )

            val tex = KumlLatexRenderer.toLatex(diagram = diagram, layoutResult = layout)
            // Node id became `n_pkg_sub_A`.
            tex shouldContain "(n_pkg_sub_A)"
            tex shouldNotContain "(n_pkg.sub/A)"
        }

        "scale option flows through to the tikzpicture scale attribute" {
            val diagram = KumlDiagram(name = "T", elements = listOf(UmlClass(id = "a", name = "A")))
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 1L,
                    canvas = Size(width = 100f, height = 100f),
                    nodes =
                        mapOf(
                            NodeId(
                                "a",
                            ) to NodeLayout(bounds = Rect(origin = Point(x = 0f, y = 0f), size = Size(width = 80f, height = 40f))),
                        ),
                    edges = emptyMap(),
                    groups = emptyMap(),
                )

            val tex =
                KumlLatexRenderer.toLatex(
                    diagram = diagram,
                    layoutResult = layout,
                    options = LatexRenderOptions(scale = 0.5),
                )

            tex shouldContain "\\begin{tikzpicture}[scale=0.500"
        }

        // UML-0005/0006: LaTeX output is not extended; it must keep working and draw no arrowhead for a navigable link.
        "an object diagram with an instance value and a navigable link renders" {
            val a =
                UmlInstanceSpecification(
                    id = "a",
                    name = "first",
                    classifierIds = listOf("Item"),
                    classifierNames = listOf("Item"),
                    specification = UmlInstanceValue.Literal("42"),
                )
            val b = UmlInstanceSpecification(id = "b", name = "second", classifierIds = listOf("Item"), classifierNames = listOf("Item"))

            fun tex(navigable: Boolean): String {
                val link = UmlLink(id = "l", associationId = "", sourceInstanceId = "a", targetInstanceId = "b", navigable = navigable)
                val size = Size(width = 120f, height = 80f)
                val layout =
                    LayoutResult(
                        engineId = LayoutEngineId("test"),
                        seed = 1L,
                        canvas = Size(width = 400f, height = 100f),
                        nodes =
                            mapOf(
                                NodeId("a") to NodeLayout(bounds = Rect(origin = Point(x = 0f, y = 0f), size = size)),
                                NodeId("b") to NodeLayout(bounds = Rect(origin = Point(x = 240f, y = 0f), size = size)),
                            ),
                        edges =
                            mapOf(
                                EdgeId("l") to EdgeRoute.Direct(source = Point(x = 120f, y = 40f), target = Point(x = 240f, y = 40f)),
                            ),
                        groups = emptyMap(),
                    )
                val diagram = KumlDiagram(name = "o", type = DiagramType.OBJECT, elements = listOf(a, b, link))
                return KumlLatexRenderer.toLatex(diagram = diagram, layoutResult = layout)
            }

            tex(navigable = true) shouldContain "first"
            // UML-0073: a navigable link has the open head at its target, a plain link none.
            tex(navigable = true) shouldContain "\\draw[kuml-edge-link, -{Straight Barb"
            tex(navigable = false) shouldContain "\\draw[kuml-edge-link]"
        }

        // UML-0033: LaTeX draws no slots, so a slot type does not appear either.
        "an object diagram with a typed slot draws no slot text in LaTeX" {
            val a =
                UmlInstanceSpecification(
                    id = "a",
                    name = "first",
                    classifierIds = listOf("Item"),
                    classifierNames = listOf("Item"),
                    slots =
                        listOf(
                            UmlSlot(
                                definingFeatureId = "f",
                                featureName = "count",
                                values = listOf(UmlInstanceValue.Literal("42")),
                                featureType = "Integer",
                            ),
                        ),
                )
            val size = Size(width = 120f, height = 80f)
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 1L,
                    canvas = Size(width = 200f, height = 100f),
                    nodes = mapOf(NodeId("a") to NodeLayout(bounds = Rect(origin = Point(x = 0f, y = 0f), size = size))),
                    edges = emptyMap(),
                    groups = emptyMap(),
                )
            val tex =
                KumlLatexRenderer.toLatex(
                    diagram = KumlDiagram(name = "o", type = DiagramType.OBJECT, elements = listOf(a)),
                    layoutResult = layout,
                )
            tex shouldContain "first"
            tex shouldNotContain "Integer"
        }
    })
