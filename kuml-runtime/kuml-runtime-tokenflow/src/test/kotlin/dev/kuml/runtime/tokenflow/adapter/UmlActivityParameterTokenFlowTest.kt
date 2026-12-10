package dev.kuml.runtime.tokenflow.adapter

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.runtime.tokenflow.TokenNodeKind
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** UML-0076: a parameter node is an object node for the token flow; the activity itself is ignored. */
class UmlActivityParameterTokenFlowTest :
    FunSpec({
        test("a parameter node maps to an object node and the activity element is skipped") {
            val param = UmlActivityNode(id = "in", name = "in", kind = UmlActivityNodeKind.ACTIVITY_PARAMETER, parameterId = "act.in")
            val spec =
                UmlActivityTokenFlowAdapter.toSpec(
                    KumlDiagram(name = "d", type = DiagramType.ACTIVITY, elements = listOf(UmlActivity(id = "act", name = "A"), param)),
                )
            spec.nodes.getValue("in").kind shouldBe TokenNodeKind.OBJECT_NODE
            spec.nodes.size shouldBe 1
        }
    })
