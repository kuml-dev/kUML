package dev.kuml.runtime.tokenflow.adapter

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.runtime.tokenflow.TokenNodeKind
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** UML-0083: for the token flow a call behavior action is an action; the simulation does not enter the called activity. */
class UmlCallBehaviorTokenFlowTest :
    FunSpec({
        test("a call behavior action maps to an action node, also when it calls its own activity") {
            val diagram =
                KumlDiagram(
                    name = "d",
                    type = DiagramType.ACTIVITY,
                    elements =
                        listOf(
                            UmlActivity(id = "act", name = "A"),
                            UmlActivityNode(id = "i", name = "i", kind = UmlActivityNodeKind.INITIAL),
                            UmlActivityNode(id = "c", name = "Run", kind = UmlActivityNodeKind.CALL_BEHAVIOR, calledActivityId = "act"),
                            UmlActivityNode(id = "f", name = "f", kind = UmlActivityNodeKind.ACTIVITY_FINAL),
                            UmlActivityEdge(id = "e1", sourceId = "i", targetId = "c"),
                            UmlActivityEdge(id = "e2", sourceId = "c", targetId = "f"),
                        ),
                )
            val spec = UmlActivityTokenFlowAdapter.toSpec(diagram)
            spec.nodes.getValue("c").kind shouldBe TokenNodeKind.ACTION
            spec.nodes.getValue("c").actionBody shouldBe "Run"
            spec.nodes.size shouldBe 3
        }

        test("UML-0089: pins at a call behavior action change nothing for the token flow") {
            fun spec(pins: List<dev.kuml.uml.UmlPin>) =
                UmlActivityTokenFlowAdapter.toSpec(
                    KumlDiagram(
                        name = "d",
                        type = DiagramType.ACTIVITY,
                        elements =
                            listOf(
                                UmlActivity(id = "act", name = "A"),
                                UmlActivityNode(id = "i", name = "i", kind = UmlActivityNodeKind.INITIAL),
                                UmlActivityNode(
                                    id = "c",
                                    name = "Run",
                                    kind = UmlActivityNodeKind.CALL_BEHAVIOR,
                                    calledActivityId = "act",
                                    pins = pins,
                                ),
                                UmlActivityEdge(id = "e1", sourceId = "i", targetId = "c"),
                            ),
                    ),
                )
            val pinned = spec(listOf(dev.kuml.uml.UmlPin(id = "c.x", name = "x", direction = dev.kuml.uml.UmlPinDirection.IN)))
            val plain = spec(emptyList())
            pinned.nodes.keys shouldBe plain.nodes.keys
            pinned.nodes.mapValues { it.value.kind to it.value.actionBody } shouldBe
                plain.nodes.mapValues { it.value.kind to it.value.actionBody }
        }
    })
