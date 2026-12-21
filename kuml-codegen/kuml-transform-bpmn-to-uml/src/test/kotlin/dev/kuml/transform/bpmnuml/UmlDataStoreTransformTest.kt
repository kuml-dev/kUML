package dev.kuml.transform.bpmnuml

import dev.kuml.bpmn.model.BpmnTask
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlMetaValue
import dev.kuml.core.script.EvaluatedScript
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.ScriptEvaluators
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlExceptionHandler
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

/** Wave D1: data store nodes in the activity script renderer (with a round trip) and in the BPMN mapper. */
class UmlDataStoreTransformTest :
    FunSpec({
        val store = UmlActivityNode(id = "d", name = "Orders \"main\"", kind = UmlActivityNodeKind.DATA_STORE)

        test("the script writes dataStore(...) with an escaped name and round-trips") {
            val script = UmlActivityScriptRenderer.render(UmlActivityModel(name = "P", nodes = listOf(store), edges = emptyList()))
            script shouldContain """dataStore(name = "Orders \"main\"")"""
            val result = ScriptEvaluators.forMode(ScriptEvaluators.MODE_IN_PROCESS).evaluate(source = script)
            check(result is EvaluatedScript.Success) { "script failed: $result\n$script" }
            val back =
                (result.diagram as ExtractedDiagram.Uml)
                    .diagram.elements
                    .filterIsInstance<UmlActivityNode>()
                    .single()
            back.kind shouldBe UmlActivityNodeKind.DATA_STORE
            back.name shouldBe store.name
        }

        test("BPMN: a data store becomes a task and the process carries a conversion note; handlers are noted, not written") {
            val diagram =
                KumlDiagram(
                    name = "D",
                    type = DiagramType.ACTIVITY,
                    elements =
                        listOf(
                            UmlActivity(
                                id = "A",
                                name = "A",
                                exceptionHandlers =
                                    listOf(
                                        UmlExceptionHandler(
                                            id = "h",
                                            protectedNodeId = "p",
                                            handlerBodyId = "b",
                                            exceptionInputPinId = "b.e",
                                            exceptionTypes = listOf("X"),
                                        ),
                                    ),
                            ),
                            store,
                        ),
                )
            val process = UmlActivityToBpmnMapper.map(diagram)!!
            process.flowNodes
                .filterIsInstance<BpmnTask>()
                .single()
                .name shouldBe "Orders \"main\""
            val notes = (process.metadata[UmlActivityToBpmnMapper.META_CONVERSION_NOTES] as KumlMetaValue.Text).value
            notes shouldContain "data store"
            notes shouldContain "1 exception handler"
        }
    })
