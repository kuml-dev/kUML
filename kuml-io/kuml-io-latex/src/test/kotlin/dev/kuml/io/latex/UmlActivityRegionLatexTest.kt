package dev.kuml.io.latex

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlInterruptibleRegion
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0093: regions, structured nodes and bolts in the TikZ output. */
class UmlActivityRegionLatexTest :
    FunSpec(body = {
        val ids = listOf("s", "c1", "c2", "out")

        fun node(
            id: String,
            name: String = id,
            structured: Boolean = false,
            parent: String? = null,
            regions: List<String> = emptyList(),
        ) = UmlActivityNode(
            id = id,
            name = name,
            kind = UmlActivityNodeKind.ACTION,
            isStructured = structured,
            parentNodeId = parent,
            regionIds = regions,
        )

        fun layout() =
            LayoutResult(
                engineId = LayoutEngineId("test"),
                seed = 1L,
                canvas = Size(width = 300f, height = 700f),
                nodes =
                    ids.withIndex().associate { (i, id) ->
                        NodeId(id) to
                            NodeLayout(bounds = Rect(origin = Point(x = 40f, y = 40f + 140f * i), size = Size(width = 160f, height = 60f)))
                    },
                edges =
                    mapOf(
                        EdgeId("c1-c2") to EdgeRoute.Direct(source = Point(x = 120f, y = 240f), target = Point(x = 120f, y = 320f)),
                        EdgeId("c2-out") to EdgeRoute.Direct(source = Point(x = 120f, y = 380f), target = Point(x = 120f, y = 460f)),
                    ),
                groups = emptyMap(),
            )

        fun tex(elements: List<KumlElement>): String =
            KumlLatexRenderer.toLatex(
                diagram = KumlDiagram(name = "d", type = DiagramType.ACTIVITY, elements = elements),
                layoutResult = layout(),
                options = LatexRenderOptions.DEFAULT,
            )

        val region = UmlInterruptibleRegion(id = "A.region.R", name = "Region <R> & 50%", interruptingEdgeIds = listOf("c2-out"))
        val withNew =
            listOf<KumlElement>(
                UmlActivity(id = "A", name = "A", regions = listOf(region)),
                node("s", name = "Struct #1", structured = true),
                node("c1", parent = "s"),
                node("c2", parent = "s", regions = listOf("A.region.R")),
                node("out"),
                UmlActivityEdge(id = "c1-c2", sourceId = "c1", targetId = "c2"),
                UmlActivityEdge(id = "c2-out", sourceId = "c2", targetId = "out"),
            )

        test("styles, dashed region, structured frame, bolt and headers are written") {
            val out = tex(withNew)
            out shouldContain "kuml-activity-region/.style"
            out shouldContain "dash pattern"
            out shouldContain "kuml-structured-node/.style"
            out shouldContain "\\draw[kuml-activity-region]"
            out shouldContain "\\draw[kuml-structured-node]"
            out shouldContain "\\fill[kuml-interrupt-bolt]"
            out shouldContain "structured"
            // names are escaped, never raw
            out shouldContain "Region \\textless{}R\\textgreater{}"
            out shouldContain "Struct \\#1"
            out shouldNotContain "Region <R>"
        }

        test("a region name crossed on the left is anchored at the right") {
            val elements =
                listOf<KumlElement>(
                    UmlActivity(id = "A", name = "A", regions = listOf(UmlInterruptibleRegion(id = "A.region.R", name = "Guarded"))),
                    node("s"),
                    node("c1"),
                    node("c2", regions = listOf("A.region.R")),
                    node("out"),
                    UmlActivityEdge(id = "c1-c2", sourceId = "c1", targetId = "c2"),
                )

            fun render(vararg xs: Float): String {
                val base = layout()
                val routes =
                    xs.withIndex().associate { (i, x) ->
                        EdgeId(if (i == 0) "c1-c2" else "c2-out") to
                            EdgeRoute.Direct(source = Point(x = x, y = 240f), target = Point(x = x, y = 320f))
                    }
                return KumlLatexRenderer.toLatex(
                    diagram = KumlDiagram(name = "d", type = DiagramType.ACTIVITY, elements = elements),
                    layoutResult = base.copy(edges = routes),
                    options = LatexRenderOptions.DEFAULT,
                )
            }
            render(60f) shouldContain "anchor=north east, align=right"
            render(60f) shouldNotContain "\\fill[white]"
        }

        test("the structured node is not drawn a second time as a box, and regions come before nodes, bolts after edges") {
            val out = tex(withNew)
            out shouldNotContain "(s) at"
            (out.indexOf("\\draw[kuml-activity-region]") < out.indexOf("\\node[kuml-class")) shouldBe true
            (out.indexOf("\\fill[kuml-interrupt-bolt]") > out.indexOf("\\node[kuml-class")) shouldBe true
        }

        test("a diagram without regions and structured nodes gets no cluster styles") {
            val out =
                tex(
                    listOf(
                        UmlActivity(id = "A", name = "A"),
                        node("s"),
                        node("c1"),
                        UmlActivityEdge(id = "c1-c2", sourceId = "s", targetId = "c1"),
                    ),
                )
            out shouldNotContain "kuml-activity-region"
            out shouldNotContain "kuml-structured-node"
            out shouldNotContain "kuml-interrupt-bolt"
        }
    })
