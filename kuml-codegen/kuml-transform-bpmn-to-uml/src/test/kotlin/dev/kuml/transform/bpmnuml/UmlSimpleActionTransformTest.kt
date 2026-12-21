package dev.kuml.transform.bpmnuml

import dev.kuml.bpmn.model.BpmnEvent
import dev.kuml.bpmn.model.BpmnTask
import dev.kuml.bpmn.model.EventBehaviour
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.script.EvaluatedScript
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.ScriptEvaluators
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

/** Wave D3: the six simple actions in the activity script renderer (with a round trip) and in the BPMN mapper. */
class UmlSimpleActionTransformTest :
    FunSpec({
        fun evaluate(script: String): KumlDiagram {
            val result = ScriptEvaluators.forMode(ScriptEvaluators.MODE_IN_PROCESS).evaluate(source = script)
            check(result is EvaluatedScript.Success) { "script failed: $result\n$script" }
            return (result.diagram as ExtractedDiagram.Uml).diagram
        }

        fun summary(nodes: List<UmlActivityNode>) =
            nodes.map { n ->
                listOf(
                    n.kind.name,
                    n.name,
                    n.classifierName,
                    n.valueText,
                    n.signalName,
                    n.isDestroyLinks,
                    n.isDestroyOwnedObjects,
                    n.pins.map { Triple(it.name, it.direction, it.type) },
                )
            }

        val nodes =
            listOf(
                UmlActivityNode(
                    id = "c",
                    name = "",
                    kind = UmlActivityNodeKind.CREATE_OBJECT,
                    classifierName = "Order \"x\"",
                    pins = listOf(UmlPin(id = "c.result", name = "result", direction = UmlPinDirection.OUT, type = "Order \"x\"")),
                ),
                UmlActivityNode(
                    id = "d",
                    name = "Drop",
                    kind = UmlActivityNodeKind.DESTROY_OBJECT,
                    isDestroyLinks = true,
                    isDestroyOwnedObjects = true,
                    pins = listOf(UmlPin(id = "d.target", name = "target", direction = UmlPinDirection.IN, type = "Order")),
                ),
                UmlActivityNode(
                    id = "r",
                    name = "",
                    kind = UmlActivityNodeKind.READ_SELF,
                    pins = listOf(UmlPin(id = "r.result", name = "result", direction = UmlPinDirection.OUT, type = "Cart")),
                ),
                UmlActivityNode(
                    id = "v",
                    name = "",
                    kind = UmlActivityNodeKind.VALUE_SPECIFICATION,
                    valueText = "\$5",
                    pins = listOf(UmlPin(id = "v.result", name = "result", direction = UmlPinDirection.OUT, type = "Int")),
                ),
                UmlActivityNode(
                    id = "x",
                    name = "",
                    kind = UmlActivityNodeKind.RAISE_EXCEPTION,
                    pins = listOf(UmlPin(id = "x.exception", name = "exception", direction = UmlPinDirection.IN, type = "Failure")),
                ),
                UmlActivityNode(
                    id = "b",
                    name = "",
                    kind = UmlActivityNodeKind.BROADCAST_SIGNAL,
                    signalName = "Stop",
                    pins = listOf(UmlPin(id = "b.why", name = "why", direction = UmlPinDirection.IN, type = "String")),
                ),
            )

        test("the script writes the six calls, escapes the texts and round-trips") {
            val script = UmlActivityScriptRenderer.render(UmlActivityModel(name = "P", nodes = nodes, edges = emptyList()))
            script shouldContain """createObject(classifier = "Order \"x\"")"""
            script shouldContain """destroyObject(name = "Drop", targetType = "Order", destroyLinks = true, destroyOwnedObjects = true)"""
            script shouldContain """argument(name = "why", type = "String")"""
            val back = evaluate(script).elements.filterIsInstance<UmlActivityNode>()
            summary(back) shouldBe summary(nodes)
        }

        test("BPMN: broadcast is a throwing signal event, the others are tasks, nothing crashes") {
            val diagram =
                KumlDiagram(
                    name = "D",
                    type = DiagramType.ACTIVITY,
                    elements = nodes + UmlActivityEdge(id = "e", sourceId = "c", targetId = "b"),
                )
            val process = UmlActivityToBpmnMapper.map(diagram)!!
            process.flowNodes.filterIsInstance<BpmnEvent>().map { it.name to it.behaviour } shouldBe
                listOf("Stop" to EventBehaviour.THROWING)
            process.flowNodes.filterIsInstance<BpmnTask>().size shouldBe 5
            process.sequenceFlows.size shouldBe 1
        }
    })
