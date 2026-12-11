package dev.kuml.layout.bridge

import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.uml.UmlActivityFrameGeometry
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlParameterNodeRole
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.shouldBe

/** UML-0078: the side of a parameter node follows its role; an edgeless partner takes the height of its partner. */
class UmlActivityParameterRoleGeometryTest :
    FunSpec({
        fun box(
            x: Float,
            y: Float,
        ) = NodeLayout(bounds = Rect(origin = Point(x = x, y = y), size = Size(width = 100f, height = 28f)))

        fun layoutOf(vararg nodes: Pair<String, NodeLayout>) =
            LayoutResult(
                engineId = LayoutEngineId("test"),
                seed = 1L,
                canvas = Size(width = 600f, height = 400f),
                nodes = nodes.associate { NodeId(it.first) to it.second },
                edges = mapOf(EdgeId("e") to EdgeRoute.Direct(source = Point(x = 0f, y = 0f), target = Point(x = 1f, y = 1f))),
                groups = emptyMap(),
            )

        val inout = UmlParameter(id = "act.io", name = "io", type = UmlTypeRef(name = "T"), direction = ParameterDirection.INOUT)

        fun pnode(
            id: String,
            role: UmlParameterNodeRole?,
        ) = UmlActivityNode(
            id = id,
            name = "io",
            kind = UmlActivityNodeKind.ACTIVITY_PARAMETER,
            parameterId = "act.io",
            parameterRole = role,
        )

        val action = UmlActivityNode(id = "a", name = "A", kind = UmlActivityNodeKind.ACTION)
        val activity = UmlActivity(id = "act", name = "P", parameters = listOf(inout))

        fun fit(
            nodes: List<UmlActivityNode>,
            edges: List<UmlActivityEdge> = emptyList(),
            layout: LayoutResult,
        ) = UmlActivityFrameGeometry.fit(
            layout = layout,
            elements = listOf(activity, action) + nodes + edges,
            padding = 0f,
            frameInsetPx = 0f,
        )!!

        fun Rect.cx() = origin.x + size.width / 2f

        fun Rect.cy() = origin.y + size.height / 2f

        test("INPUT sits on the left edge, OUTPUT on the right, the legacy INOUT node on the left") {
            val layout = layoutOf("a" to box(200f, 100f), "in" to box(0f, 0f), "out" to box(0f, 40f), "old" to box(0f, 80f))
            val fit = fit(listOf(pnode("in", UmlParameterNodeRole.INPUT), pnode("out", UmlParameterNodeRole.OUTPUT)), layout = layout)
            val f = fit.plan.frame
            fit.layout.nodes
                .getValue(NodeId("in"))
                .bounds
                .cx() shouldBe (f.origin.x plusOrMinus 0.01f)
            fit.layout.nodes
                .getValue(NodeId("out"))
                .bounds
                .cx() shouldBe (f.origin.x + f.size.width plusOrMinus 0.01f)
            val legacy = fit(listOf(pnode("old", null)), layout = layout)
            legacy.layout.nodes
                .getValue(NodeId("old"))
                .bounds
                .cx() shouldBe (legacy.plan.frame.origin.x plusOrMinus 0.01f)
        }

        test("an edgeless output node takes the height of its input node") {
            val layout = layoutOf("a" to box(200f, 100f), "in" to box(0f, 0f), "out" to box(0f, 300f))
            val edge = UmlActivityEdge(id = "e", sourceId = "in", targetId = "a", isObjectFlow = true)
            val fit = fit(listOf(pnode("in", UmlParameterNodeRole.INPUT), pnode("out", UmlParameterNodeRole.OUTPUT)), listOf(edge), layout)
            val inY =
                fit.layout.nodes
                    .getValue(NodeId("in"))
                    .bounds
                    .cy()
            val outY =
                fit.layout.nodes
                    .getValue(NodeId("out"))
                    .bounds
                    .cy()
            outY shouldBe (inY plusOrMinus 0.01f)
        }
    })
