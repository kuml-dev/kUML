package dev.kuml.transform.bpmnuml

import dev.kuml.bpmn.model.BpmnCallActivity
import dev.kuml.bpmn.model.BpmnProcess
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.script.EvaluatedScript
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.ScriptEvaluators
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

/** UML-0083: the call behavior action in the activity script renderer (with a round trip) and in the BPMN mapper. */
class UmlCallBehaviorTransformTest :
    FunSpec({
        fun evaluate(script: String): KumlDiagram {
            val result = ScriptEvaluators.forMode(ScriptEvaluators.MODE_IN_PROCESS).evaluate(source = script)
            check(result is EvaluatedScript.Success) { "script failed: $result\n$script" }
            return (result.diagram as ExtractedDiagram.Uml).diagram
        }

        fun modelOf(diagram: KumlDiagram) =
            UmlActivityModel(
                name = diagram.name,
                nodes = diagram.elements.filterIsInstance<UmlActivityNode>(),
                edges = diagram.elements.filterIsInstance<UmlActivityEdge>(),
                activities = diagram.elements.filterIsInstance<UmlActivity>(),
            )

        fun calls(d: KumlDiagram) =
            d.elements
                .filterIsInstance<UmlActivityNode>()
                .filter { it.kind == UmlActivityNodeKind.CALL_BEHAVIOR }
                .map { listOf(it.name, it.calledActivityId, it.ownerActivityId) }

        test("the script writes callBehavior with the called ID, and leaves a blank name out") {
            val model =
                UmlActivityModel(
                    name = "P",
                    nodes =
                        listOf(
                            UmlActivityNode(
                                id = "c1",
                                name = "Run",
                                kind = UmlActivityNodeKind.CALL_BEHAVIOR,
                                calledActivityId = "p.callee",
                            ),
                            UmlActivityNode(id = "c2", name = "", kind = UmlActivityNodeKind.CALL_BEHAVIOR, calledActivityId = "p.callee"),
                        ),
                    edges = emptyList(),
                )
            val script = UmlActivityScriptRenderer.render(model)
            script shouldContain """val c1 = callBehavior(name = "Run", calls = "p.callee")"""
            script shouldContain """val c2 = callBehavior(calls = "p.callee")"""
        }

        test("hostile characters in name and ID are escaped, the script still evaluates") {
            val hostile = "a\"b\$c\nd\\e"
            val model =
                UmlActivityModel(
                    name = "P",
                    nodes =
                        listOf(
                            UmlActivityNode(id = "c", name = hostile, kind = UmlActivityNodeKind.CALL_BEHAVIOR, calledActivityId = hostile),
                        ),
                    edges = emptyList(),
                )
            val evaluated = evaluate(UmlActivityScriptRenderer.render(model))
            val node = evaluated.elements.filterIsInstance<UmlActivityNode>().single()
            node.name shouldBe hostile
            node.calledActivityId shouldBe hostile
        }

        test("round trip: two activities, a call before the called activity is written, and a recursive call") {
            val source =
                """
                activityDiagram(name = "Calls") {
                    val callee = activity(name = "Callee") { }
                    activity(name = "Caller") {
                        callBehavior(name = "Run", calls = callee)
                        callBehavior(calls = callee)
                    }
                }
                """.trimIndent()
            val first = evaluate(source)
            calls(first).size shouldBe 2
            calls(first).all { it[1] == "Callee" } shouldBe true
            val script = UmlActivityScriptRenderer.render(modelOf(first))
            val second = evaluate(script)
            calls(second) shouldBe calls(first)
            second.elements.filterIsInstance<UmlActivity>().map { it.id } shouldBe
                first.elements.filterIsInstance<UmlActivity>().map { it.id }

            val recursive =
                evaluate(
                    """
                    activityDiagram(name = "Rec") {
                        activity(name = "Loop") { callBehavior(calls = "Loop") }
                    }
                    """.trimIndent(),
                )
            calls(recursive).single()[1] shouldBe "Loop"
            calls(evaluate(UmlActivityScriptRenderer.render(modelOf(recursive)))) shouldBe calls(recursive)
        }

        test("BPMN: a call behavior action becomes a call activity whose calledElement is the activity ID") {
            val diagram =
                KumlDiagram(
                    name = "D",
                    type = DiagramType.ACTIVITY,
                    elements =
                        listOf(
                            UmlActivityNode(id = "c", name = "Run", kind = UmlActivityNodeKind.CALL_BEHAVIOR, calledActivityId = "act"),
                            UmlActivityNode(id = "a", name = "Then", kind = UmlActivityNodeKind.ACTION),
                            UmlActivityEdge(id = "e", sourceId = "c", targetId = "a"),
                        ),
                )
            val process: BpmnProcess = UmlActivityToBpmnMapper.map(diagram)!!
            val call = process.flowNodes.filterIsInstance<BpmnCallActivity>().single()
            call.name shouldBe "Run"
            call.calledElement shouldBe "act"
            process.sequenceFlows.size shouldBe 1
        }

        test("BPMN: a parameter flow at a call behavior action is a data association, not dropped") {
            val parameter = UmlParameter(id = "act.o", name = "o", type = UmlTypeRef(name = "T"), direction = ParameterDirection.IN)
            val diagram =
                KumlDiagram(
                    name = "D",
                    type = DiagramType.ACTIVITY,
                    elements =
                        listOf(
                            UmlActivity(id = "act", name = "A", parameters = listOf(parameter)),
                            UmlActivityNode(id = "pn", name = "o", kind = UmlActivityNodeKind.ACTIVITY_PARAMETER, parameterId = "act.o"),
                            UmlActivityNode(id = "c", name = "Run", kind = UmlActivityNodeKind.CALL_BEHAVIOR, calledActivityId = "act"),
                            UmlActivityEdge(id = "e", sourceId = "pn", targetId = "c", isObjectFlow = true),
                        ),
                )
            val process = UmlActivityToBpmnMapper.map(diagram)!!
            process.dataAssociations.size shouldBe 1
        }

        test("BPMN to UML keeps a call activity as an action (calledElement is no UML activity ID)") {
            val process =
                BpmnProcess(
                    id = "p",
                    name = "P",
                    flowNodes = listOf(BpmnCallActivity(id = "c", name = "Call", calledElement = "other")),
                )
            val node = BpmnToUmlActivityMapper.map(process).nodes.single { it.id == "c" }
            node.kind shouldBe UmlActivityNodeKind.ACTION
            node.calledActivityId shouldBe null
        }

        test("UML-0089: pins on a call behavior action are written as a block and round-trip; hostile names are escaped") {
            val source =
                """
                activityDiagram(name = "Pins") {
                    val callee = activity(name = "Callee") { }
                    callBehavior(name = "Run \"x\"", calls = callee) {
                        inputPin(name = "order", type = "Order", multiplicity = "0..*")
                        outputPin(name = "e\"rr", isException = true)
                    }
                    callBehavior(calls = callee) { inputPin(name = "z") }
                    callBehavior(name = "Plain", calls = callee)
                }
                """.trimIndent()
            val first = evaluate(source)
            val script = UmlActivityScriptRenderer.render(modelOf(first))
            script shouldContain "callBehavior(name = \"Run"
            script shouldContain ") {"
            val second = evaluate(script)

            fun pinsOf(d: KumlDiagram) =
                d.elements.filterIsInstance<UmlActivityNode>().filter { it.kind == UmlActivityNodeKind.CALL_BEHAVIOR }.map {
                    it.name to
                        it.pins.map { p -> p.copy(id = "") }
                }
            pinsOf(second) shouldBe pinsOf(first)
            pinsOf(first).count { it.second.isNotEmpty() } shouldBe 2
            // A call without pins keeps its one-line form.
            script shouldContain "callBehavior(name = \"Plain\", calls = \"Callee\")\n"
        }

        test("UML-0089: BPMN export and the mapper do not fail on pins at a call behavior action") {
            fun diagramWith(pins: List<dev.kuml.uml.UmlPin>) =
                KumlDiagram(
                    name = "D",
                    type = DiagramType.ACTIVITY,
                    elements =
                        listOf(
                            UmlActivityNode(
                                id = "c",
                                name = "Run",
                                kind = UmlActivityNodeKind.CALL_BEHAVIOR,
                                calledActivityId = "act",
                                pins = pins,
                            ),
                            UmlActivityNode(id = "a", name = "Then", kind = UmlActivityNodeKind.ACTION),
                            UmlActivityEdge(id = "e", sourceId = "c", targetId = "a"),
                        ),
                )
            val withPins =
                UmlActivityToBpmnMapper.map(
                    diagramWith(listOf(dev.kuml.uml.UmlPin(id = "c.i", name = "i", direction = dev.kuml.uml.UmlPinDirection.IN))),
                )!!
            val without = UmlActivityToBpmnMapper.map(diagramWith(emptyList()))!!
            withPins.flowNodes.map { it.id to it.name } shouldBe without.flowNodes.map { it.id to it.name }
            withPins.sequenceFlows.size shouldBe without.sequenceFlows.size
        }
    })
