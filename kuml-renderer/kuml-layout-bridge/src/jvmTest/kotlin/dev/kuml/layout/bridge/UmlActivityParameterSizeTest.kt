package dev.kuml.layout.bridge

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.layout.NodeId
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** UML-0076: parameter nodes are layout nodes of fixed height and clamped width; the activity itself is none. */
class UmlActivityParameterSizeTest :
    FunSpec({
        fun parameter(name: String) =
            UmlParameter(id = "act.$name", name = name, type = UmlTypeRef(name = "T"), direction = ParameterDirection.IN)

        fun node(name: String) =
            UmlActivityNode(id = name, name = name, kind = UmlActivityNodeKind.ACTIVITY_PARAMETER, parameterId = "act.$name")

        fun graph(vararg names: String): dev.kuml.layout.LayoutGraph {
            val activity = UmlActivity(id = "act", name = "A", parameters = names.map { parameter(it) })
            val action = UmlActivityNode(id = "a", name = "a", kind = UmlActivityNodeKind.ACTION)
            val diagram =
                KumlDiagram(name = "D", type = DiagramType.ACTIVITY, elements = listOf(activity, action) + names.map { node(it) })
            return UmlLayoutBridge.toLayoutGraph(diagram = diagram)
        }

        test("a short name gets the minimum width, a very long one the maximum, height is 28") {
            val g = graph("p", "x".repeat(200))
            val short = g.nodes.single { it.id == NodeId("p") }.intrinsicSize
            val long = g.nodes.single { it.id == NodeId("x".repeat(200)) }.intrinsicSize
            short.width shouldBe UmlContentSizeProvider.ACTIVITY_PARAMETER_MIN_WIDTH
            long.width shouldBe UmlContentSizeProvider.ACTIVITY_PARAMETER_MAX_WIDTH
            short.height shouldBe 28f
            long.height shouldBe 28f
        }

        test("the activity produces no layout node") {
            val g = graph("p", "q")
            g.nodes.map { it.id.value }.sorted() shouldBe listOf("a", "p", "q")
            g.nodes.none { it.id == NodeId("act") } shouldBe true
            g.groups.isEmpty() shouldBe true
        }

        test("a medium label lies between the clamps and grows with the text") {
            val g = graph("a".repeat(16), "a".repeat(24))
            val w16 =
                g.nodes
                    .single { it.id.value == "a".repeat(16) }
                    .intrinsicSize.width
            val w24 =
                g.nodes
                    .single { it.id.value == "a".repeat(24) }
                    .intrinsicSize.width
            (w24 > w16) shouldBe true
            (w16 > UmlContentSizeProvider.ACTIVITY_PARAMETER_MIN_WIDTH) shouldBe true
        }
    })
