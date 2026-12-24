package dev.kuml.runtime.tokenflow.adapter

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.runtime.tokenflow.TokenNodeKind
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** Wave D3: for the token flow the six simple actions are actions; the token passes on. */
class UmlSimpleActionTokenFlowTest :
    FunSpec({
        test("each simple action maps to an action node with its name as body") {
            val kinds = UmlActivityNodeKind.entries.dropLast(15).takeLast(6)
            val spec =
                UmlActivityNodeKind.entries.dropLast(15).takeLast(6).let {
                    UmlActivityTokenFlowAdapter.toSpec(
                        KumlDiagram(
                            name = "d",
                            type = DiagramType.ACTIVITY,
                            elements = kinds.map { k -> UmlActivityNode(id = k.name, name = "n-${k.name}", kind = k) },
                        ),
                    )
                }
            for (k in kinds) {
                spec.nodes.getValue(k.name).kind shouldBe TokenNodeKind.ACTION
                spec.nodes.getValue(k.name).actionBody shouldBe "n-${k.name}"
            }
        }
    })
