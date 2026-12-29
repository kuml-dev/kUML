package dev.kuml.cli.bpmn

import dev.kuml.bpmn.model.BpmnCollaboration
import dev.kuml.bpmn.model.BpmnLane
import dev.kuml.bpmn.model.BpmnModel
import dev.kuml.bpmn.model.BpmnParticipant
import dev.kuml.bpmn.model.BpmnProcess
import dev.kuml.bpmn.model.BpmnSubProcess
import dev.kuml.bpmn.model.BpmnTask
import dev.kuml.bpmn.model.BpmnTextAnnotation
import dev.kuml.bpmn.model.SequenceFlow
import dev.kuml.bpmn.model.StandardLoop
import dev.kuml.core.model.note.KumlNote
import dev.kuml.core.script.KumlScriptHost
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.script.experimental.api.ResultValue
import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.script.experimental.api.ScriptDiagnostic

private fun evaluate(script: String): BpmnModel {
    val result = KumlScriptHost.eval(code = script)
    val errors = result.reports.filter { it.severity == ScriptDiagnostic.Severity.ERROR }
    errors.map { it.message } shouldBe emptyList()
    val value = (result as ResultWithDiagnostics.Success).value.returnValue
    return (value as ResultValue.Value).value as BpmnModel
}

class BpmnScriptPrinterTest :
    FunSpec({
        test("quote escapes everything that could end the literal or hide text") {
            BpmnScriptPrinter.quote("a\"b\\c\$d\ne\u2028\u202e\u0001") shouldBe "\"a\\\"b\\\\c\\\$d\\ne\\u2028\\u202e\\u0001\""
        }

        test("a nested model evaluates to the same model") {
            val model =
                BpmnModel(
                    name = "Nested \${x} \"\"\" */",
                    processes =
                        listOf(
                            BpmnProcess(
                                id = "p",
                                flowNodes =
                                    listOf(
                                        BpmnSubProcess(
                                            id = "s",
                                            expanded = true,
                                            transactional = true,
                                            flowElements = listOf("t"),
                                            flowElementNodes =
                                                listOf(BpmnTask(id = "t", loopCharacteristics = StandardLoop(testBefore = true))),
                                        ),
                                    ),
                            ),
                        ),
                    collaborations =
                        listOf(
                            BpmnCollaboration(
                                id = "c",
                                participants =
                                    listOf(
                                        BpmnParticipant(
                                            id = "pool",
                                            processRef = "p",
                                            lanes = listOf(BpmnLane(id = "l", childLanes = listOf(BpmnLane(id = "m")))),
                                        ),
                                    ),
                            ),
                        ),
                )
            evaluate(BpmnScriptPrinter.print(model)) shouldBe BpmnScriptPrinter.withDiagrams(model)
        }

        test("a model near the limits compiles") {
            val nodes = (1..4_990).map { BpmnTask(id = "t$it", name = "Task $it") }
            val model =
                BpmnModel(
                    name = "Big",
                    processes =
                        listOf(
                            BpmnProcess(
                                id = "p",
                                flowNodes = nodes,
                                sequenceFlows = (1..4_990).map { SequenceFlow(id = "f$it", sourceRef = "t$it", targetRef = "t1") },
                                textAnnotations = listOf(BpmnTextAnnotation(note = KumlNote(id = "n", body = "€".repeat(65_536)))),
                            ),
                        ),
                    collaborations =
                        listOf(
                            BpmnCollaboration(
                                id = "c",
                                participants =
                                    listOf(
                                        BpmnParticipant(
                                            id = "pool",
                                            processRef = "p",
                                            lanes = listOf(BpmnLane(id = "l", flowNodeRefs = nodes.map { it.id })),
                                        ),
                                    ),
                            ),
                        ),
                )
            evaluate(BpmnScriptPrinter.print(model)) shouldBe BpmnScriptPrinter.withDiagrams(model)
        }

        test("more elements than one script can hold are refused") {
            val process = BpmnProcess(id = "p", flowNodes = (1..BpmnScriptPrinter.MAX_ELEMENTS).map { BpmnTask(id = "t$it") })
            shouldThrow<IllegalArgumentException> {
                BpmnScriptPrinter.print(BpmnModel(name = "Too big", processes = listOf(process)))
            }.message!! shouldContain "elements"
        }
    })
