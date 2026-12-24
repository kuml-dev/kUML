package dev.kuml.transform.bpmnuml

import dev.kuml.bpmn.model.BpmnSubProcess
import dev.kuml.bpmn.model.StandardLoop
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlMetaValue
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/**
 * Wave D7: conditional, loop and sequence nodes in the BPMN mapper (sub-processes; a loop gets a standard loop marker; a
 * sequence node gets the flows of its execution order) and in the script renderer (a comment, no nesting).
 */
class UmlStructuredControlTransformTest :
    FunSpec({
        fun node(
            id: String,
            kind: UmlActivityNodeKind = UmlActivityNodeKind.ACTION,
            parent: String? = null,
            tweak: (UmlActivityNode) -> UmlActivityNode = { it },
        ) = tweak(
            UmlActivityNode(
                id = id,
                name = id,
                kind = kind,
                ownerActivityId = "act",
                isStructured = kind != UmlActivityNodeKind.ACTION,
                parentNodeId = parent,
            ),
        )

        fun diagram(vararg elements: KumlElement) =
            KumlDiagram(
                name = "D",
                type = DiagramType.ACTIVITY,
                elements =
                    listOf<KumlElement>(UmlActivity(id = "act", name = "Act")) + elements,
            )

        fun notes(model: dev.kuml.bpmn.model.BpmnModel): String =
            model.processes.joinToString("\n") {
                (it.metadata[UmlActivityToBpmnMapper.META_CONVERSION_NOTES] as? KumlMetaValue.Text)?.value.orEmpty()
            }

        test("a sequence node is a sub-process whose children are linked in the order of executableNodeIds") {
            val model =
                UmlActivityToBpmnMapper.mapModel(
                    diagram(
                        node("S", UmlActivityNodeKind.SEQUENCE_NODE) { it.copy(executableNodeIds = listOf("b", "a", "c")) },
                        node("a", parent = "S"),
                        node("b", parent = "S"),
                        node("c", parent = "S"),
                    ),
                )!!
            val sub =
                model.processes
                    .single()
                    .flowNodes
                    .single() as BpmnSubProcess
            sub.flowElementNodes.map { it.name }.toSet() shouldBe setOf("a", "b", "c")
            val byId = sub.flowElementNodes.associate { it.id to it.name }
            sub.innerSequenceFlows.map { byId[it.sourceRef] to byId[it.targetRef] } shouldBe listOf("b" to "a", "a" to "c")
        }

        test("a loop node is a sub-process with a standard loop marker that mirrors isTestedFirst") {
            for (first in listOf(true, false)) {
                val model =
                    UmlActivityToBpmnMapper.mapModel(
                        diagram(node("L", UmlActivityNodeKind.LOOP_NODE) { it.copy(isTestedFirst = first) }, node("x", parent = "L")),
                    )!!
                val sub =
                    model.processes
                        .single()
                        .flowNodes
                        .single() as BpmnSubProcess
                sub.loopCharacteristics shouldBe StandardLoop(testBefore = first)
                notes(model) shouldContain "loop variables are not mapped"
            }
        }

        test("a conditional node is a sub-process, and the lost clauses are noted") {
            val model =
                UmlActivityToBpmnMapper.mapModel(
                    diagram(node("C", UmlActivityNodeKind.CONDITIONAL_NODE), node("x", parent = "C")),
                )!!
            val sub =
                model.processes
                    .single()
                    .flowNodes
                    .single() as BpmnSubProcess
            sub.flowElementNodes shouldHaveSize 1
            sub.loopCharacteristics shouldBe null
            notes(model) shouldContain "clauses, tests and deciders are not mapped"
        }

        test("a flow into a sequence node ends at the sub-process") {
            val model =
                UmlActivityToBpmnMapper.mapModel(
                    diagram(
                        node("p"),
                        node("S", UmlActivityNodeKind.SEQUENCE_NODE) { it.copy(executableNodeIds = listOf("a")) },
                        node("a", parent = "S"),
                        UmlActivityEdge(id = "e", sourceId = "p", targetId = "S"),
                    ),
                )!!
            model.processes.single().sequenceFlows shouldHaveSize 1
        }

        test("the script renderer writes a control node as a plain action with a comment, children flat") {
            val model =
                UmlActivityModel(
                    name = "P",
                    nodes =
                        listOf(
                            node("S", UmlActivityNodeKind.SEQUENCE_NODE),
                            node("a", parent = "S"),
                            node("b", parent = "S"),
                        ),
                    edges = listOf(UmlActivityEdge(id = "e", sourceId = "a", targetId = "b")),
                    activities = listOf(UmlActivity(id = "act", name = "Act")),
                )
            val script = UmlActivityScriptRenderer.render(model)
            script shouldContain "node 'S' is structured; it is written as a plain action and its 2 child node(s) are written flat"
            script shouldContain "action(name = \"S\")"
            script shouldNotContain "sequence("
        }
    })
