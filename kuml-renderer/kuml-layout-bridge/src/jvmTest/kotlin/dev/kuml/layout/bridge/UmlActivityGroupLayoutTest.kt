package dev.kuml.layout.bridge

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.NodeId
import dev.kuml.layout.Rect
import dev.kuml.layout.bridge.uml.UmlActivityFrameGeometry
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** UML-0077: several and nested activity frames become layout groups; the frames do not overlap and hold their nodes. */
class UmlActivityGroupLayoutTest :
    FunSpec({
        fun p(
            owner: String,
            name: String,
            dir: ParameterDirection = ParameterDirection.IN,
        ) = UmlParameter(id = "$owner.$name", name = name, type = UmlTypeRef(name = "T"), direction = dir)

        fun act(
            id: String,
            owner: String? = null,
            vararg params: UmlParameter,
        ) = UmlActivity(id = id, name = id, ownerActivityId = owner, parameters = params.toList())

        fun node(
            id: String,
            owner: String?,
            kind: UmlActivityNodeKind = UmlActivityNodeKind.ACTION,
            parameterId: String? = null,
        ) = UmlActivityNode(id = id, name = id, kind = kind, ownerActivityId = owner, parameterId = parameterId)

        fun edge(
            a: String,
            b: String,
        ) = UmlActivityEdge(id = "$a-$b", sourceId = a, targetId = b)

        fun diagram(vararg elements: KumlElement) = KumlDiagram(name = "D", type = DiagramType.ACTIVITY, elements = elements.toList())

        fun fit(d: KumlDiagram): UmlActivityFrameGeometry.FitGrouped {
            val graph = UmlLayoutBridge.toLayoutGraph(diagram = d)
            val raw =
                LayoutSpecRunner
                    .layout(
                        engine = ElkLayoutEngine(),
                        graph = graph,
                        hints = LayoutHints.DEFAULT,
                        spec = null,
                        kind = SpecDiagramKind.UML_ACTIVITY,
                    ).result
            return UmlActivityFrameGeometry.fitAuto(layout = raw, elements = d.elements, padding = 0f, frameInsetPx = 0f)!!
        }

        fun overlaps(
            a: Rect,
            b: Rect,
            gap: Float,
        ) = a.origin.x < b.origin.x + b.size.width + gap &&
            b.origin.x < a.origin.x + a.size.width + gap &&
            a.origin.y < b.origin.y + b.size.height + gap &&
            b.origin.y < a.origin.y + a.size.height + gap

        fun inside(
            inner: Rect,
            outer: Rect,
        ) = inner.origin.x >= outer.origin.x - 0.01f &&
            inner.origin.y >= outer.origin.y - 0.01f &&
            inner.origin.x + inner.size.width <= outer.origin.x + outer.size.width + 0.01f &&
            inner.origin.y + inner.size.height <= outer.origin.y + outer.size.height + 0.01f

        val side =
            diagram(
                act("A", null, p("A", "in"), p("A", "out", ParameterDirection.OUT)),
                act("B", null, p("B", "in")),
                node("A.in", null, UmlActivityNodeKind.ACTIVITY_PARAMETER, "A.in"),
                node("A.out", null, UmlActivityNodeKind.ACTIVITY_PARAMETER, "A.out"),
                node("a1", "A"),
                node("a2", "A"),
                node("B.in", null, UmlActivityNodeKind.ACTIVITY_PARAMETER, "B.in"),
                node("b1", "B"),
                edge("A.in", "a1"),
                edge("a1", "a2"),
                edge("a2", "A.out"),
                edge("B.in", "b1"),
            )

        test("legacy diagram makes no groups; several frames make one group each") {
            val legacy =
                diagram(act("A", null, p("A", "in")), node("a1", null), node("A.in", null, UmlActivityNodeKind.ACTIVITY_PARAMETER, "A.in"))
            UmlLayoutBridge.toLayoutGraph(diagram = legacy).groups.size shouldBe 0
            UmlLayoutBridge.toLayoutGraph(diagram = side).groups.size shouldBe 2
        }

        test("side by side frames keep 16 px apart, including their parameter nodes, and hold their nodes") {
            val f = fit(side)
            f.plans.size shouldBe 2
            val (a, b) = f.plans.map { it.frame }
            overlaps(a, b, 16f) shouldBe false
            val pa = f.plans[0]
            for (id in listOf("a1", "a2")) {
                inside(
                    f.layout.nodes
                        .getValue(NodeId(id))
                        .bounds,
                    pa.frame,
                ) shouldBe true
            }
            inside(
                f.layout.nodes
                    .getValue(NodeId("b1"))
                    .bounds,
                f.plans[1].frame,
            ) shouldBe true
            // Parameter node sits on the frame edge of its own frame.
            val inB =
                f.layout.nodes
                    .getValue(NodeId("A.in"))
                    .bounds
            (inB.origin.x + inB.size.width / 2f) shouldBe pa.frame.origin.x
            val outB =
                f.layout.nodes
                    .getValue(NodeId("A.out"))
                    .bounds
            (outB.origin.x + outB.size.width / 2f) shouldBe (pa.frame.origin.x + pa.frame.size.width)
            // Parameter node bounds also keep away from the neighbour frame.
            for (id in listOf("A.in", "A.out")) {
                overlaps(
                    f.layout.nodes
                        .getValue(NodeId(id))
                        .bounds,
                    f.plans[1].frame,
                    16f,
                ) shouldBe false
            }
        }

        test("a nested frame lies inside its outer frame, outer comes first") {
            val d =
                diagram(
                    act("Outer"),
                    act("Inner", "Outer"),
                    act("Sibling", "Outer"),
                    node("o1", "Outer"),
                    node("i1", "Inner"),
                    node("s1", "Sibling"),
                )
            val f = fit(d)
            f.plans.map { it.activity.id } shouldBe listOf("Outer", "Inner", "Sibling")
            val outer = f.plans[0].frame
            inside(f.plans[1].frame, outer) shouldBe true
            inside(f.plans[2].frame, outer) shouldBe true
            overlaps(f.plans[1].frame, f.plans[2].frame, 16f) shouldBe false
            inside(
                f.layout.nodes
                    .getValue(NodeId("i1"))
                    .bounds,
                f.plans[1].frame,
            ) shouldBe true
            inside(
                f.layout.nodes
                    .getValue(NodeId("o1"))
                    .bounds,
                outer,
            ) shouldBe true
        }

        test("hostile owners (unknown, cycle, too deep) degrade without failing") {
            val d =
                diagram(
                    act("X", "Y"),
                    act("Y", "X"),
                    act("Z", "nope"),
                    node("x1", "X"),
                    node("y1", "Y"),
                    node("z1", "Z"),
                    node("q", "missing"),
                    edge("x1", "y1"),
                    edge("y1", "q"),
                )
            val f = fit(d)
            f.plans.size shouldBe 3
            val chain: List<KumlElement> =
                listOf(act("d1")) + (2..7).map { act("d$it", "d${it - 1}") } + (1..7).map { node("n$it", "d$it") }
            val deep = diagram(*chain.toTypedArray())
            fit(deep).plans.size shouldBe 7
        }
    })
