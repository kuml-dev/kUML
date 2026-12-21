package dev.kuml.runtime.tokenflow.adapter

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.runtime.tokenflow.TokenNodeKind
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.isVariableAction
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** Wave D4: for the token flow the variable actions are actions; there are no variable semantics. */
class UmlVariableActionTokenFlowTest :
    FunSpec({
        test("each variable action maps to an action node with its name as body") {
            val kinds = UmlActivityNodeKind.entries.filter { it.isVariableAction }
            kinds.size shouldBe 4
            val spec =
                UmlActivityTokenFlowAdapter.toSpec(
                    KumlDiagram(
                        name = "d",
                        type = DiagramType.ACTIVITY,
                        elements = kinds.map { k -> UmlActivityNode(id = k.name, name = "n-${k.name}", kind = k) },
                    ),
                )
            for (k in kinds) {
                spec.nodes.getValue(k.name).kind shouldBe TokenNodeKind.ACTION
                spec.nodes.getValue(k.name).actionBody shouldBe "n-${k.name}"
            }
        }
    })
