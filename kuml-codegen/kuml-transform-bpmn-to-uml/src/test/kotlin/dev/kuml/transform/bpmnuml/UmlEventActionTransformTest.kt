package dev.kuml.transform.bpmnuml

import dev.kuml.bpmn.model.BpmnEvent
import dev.kuml.bpmn.model.EventBehaviour
import dev.kuml.bpmn.model.EventDefinition
import dev.kuml.bpmn.model.EventPosition
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.script.EvaluatedScript
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.ScriptEvaluators
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

/** UML conformance wave 79: event actions in the activity script renderer (with a round trip) and in the BPMN mapper. */
class UmlEventActionTransformTest :
    FunSpec({
        fun evaluate(script: String): KumlDiagram {
            val result = ScriptEvaluators.forMode(ScriptEvaluators.MODE_IN_PROCESS).evaluate(source = script)
            check(result is EvaluatedScript.Success) { "script failed: $result\n$script" }
            return (result.diagram as ExtractedDiagram.Uml).diagram
        }

        fun events(d: KumlDiagram) =
            d.elements
                .filterIsInstance<UmlActivityNode>()
                .filter { it.kind.name.contains("SIGNAL") || it.kind.name.contains("ACCEPT") }
                .map { listOf(it.kind.name, it.name, it.signalName, it.timeExpression) }

        val nodes =
            listOf(
                UmlActivityNode(id = "s", name = "Notify", kind = UmlActivityNodeKind.SEND_SIGNAL, signalName = "Order"),
                UmlActivityNode(id = "a", name = "", kind = UmlActivityNodeKind.ACCEPT_EVENT, signalName = "Cancel \"now\""),
                UmlActivityNode(id = "w", name = "", kind = UmlActivityNodeKind.ACCEPT_TIME_EVENT, timeExpression = "after \$5 min"),
            )

        test("the script writes the event calls, leaves a blank name out and escapes the texts; it round-trips") {
            val model = UmlActivityModel(name = "P", nodes = nodes, edges = emptyList())
            val script = UmlActivityScriptRenderer.render(model)
            script shouldContain """sendSignal(name = "Notify", signal = "Order")"""
            script shouldContain """acceptEvent(signal = "Cancel \"now\"")"""
            script shouldContain "acceptTimeEvent(time = "
            val back = evaluate(script)
            events(back) shouldBe nodes.map { listOf(it.kind.name, it.name, it.signalName, it.timeExpression) }
        }

        test("BPMN: event actions become intermediate signal and timer events") {
            val diagram =
                KumlDiagram(
                    name = "D",
                    type = DiagramType.ACTIVITY,
                    elements = nodes + UmlActivityEdge(id = "e", sourceId = "a", targetId = "s"),
                )
            val process = UmlActivityToBpmnMapper.map(diagram)!!
            val bpmnEvents = process.flowNodes.filterIsInstance<BpmnEvent>()
            bpmnEvents.map { Triple(it.name, it.behaviour, it.definition) } shouldBe
                listOf(
                    Triple("Notify", EventBehaviour.THROWING, EventDefinition.SIGNAL),
                    Triple("Cancel \"now\"", EventBehaviour.CATCHING, EventDefinition.SIGNAL),
                    Triple("after \$5 min", EventBehaviour.CATCHING, EventDefinition.TIMER),
                )
            bpmnEvents.all { it.position == EventPosition.INTERMEDIATE } shouldBe true
            process.sequenceFlows.size shouldBe 1
        }
    })
