package dev.kuml.transform.bpmnuml

import dev.kuml.bpmn.model.BpmnTask
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.script.EvaluatedScript
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.ScriptEvaluators
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.UmlVariable
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

/** Wave D4: the variable actions in the activity script renderer (with a round trip) and in the BPMN mapper. */
class UmlVariableActionTransformTest :
    FunSpec({
        fun evaluate(script: String): KumlDiagram {
            val result = ScriptEvaluators.forMode(ScriptEvaluators.MODE_IN_PROCESS).evaluate(source = script)
            check(result is EvaluatedScript.Success) { "script failed: $result\n$script" }
            return (result.diagram as ExtractedDiagram.Uml).diagram
        }

        val items =
            UmlVariable(id = "A.var.items", name = "items", type = "Item \"x\"", multiplicity = "0..*", isOrdered = true, isUnique = false)
        val total = UmlVariable(id = "A.var.total", name = "total", type = "Integer")
        val activity = UmlActivity(id = "A", name = "A", variables = listOf(items, total))

        fun pin(
            node: String,
            name: String,
            dir: UmlPinDirection,
            type: String?,
        ) = UmlPin(id = "$node.$name", name = name, direction = dir, type = type)

        val nodes =
            listOf(
                UmlActivityNode(
                    id = "r",
                    name = "",
                    kind = UmlActivityNodeKind.READ_VARIABLE,
                    ownerActivityId = "A",
                    variableId = total.id,
                    pins = listOf(pin("r", "result", UmlPinDirection.OUT, "Integer")),
                ),
                UmlActivityNode(
                    id = "a",
                    name = "Put",
                    kind = UmlActivityNodeKind.ADD_VARIABLE_VALUE,
                    ownerActivityId = "A",
                    variableId = items.id,
                    pins =
                        listOf(
                            pin("a", "value", UmlPinDirection.IN, items.type),
                            pin("a", "insertAt", UmlPinDirection.IN, "UnlimitedNatural"),
                        ),
                ),
                UmlActivityNode(
                    id = "m",
                    name = "",
                    kind = UmlActivityNodeKind.REMOVE_VARIABLE_VALUE,
                    ownerActivityId = "A",
                    variableId = items.id,
                    pins = listOf(pin("m", "removeAt", UmlPinDirection.IN, "UnlimitedNatural")),
                ),
                UmlActivityNode(
                    id = "c",
                    name = "",
                    kind = UmlActivityNodeKind.CLEAR_VARIABLE,
                    ownerActivityId = "A",
                    variableId = items.id,
                ),
            )

        test("the script declares the variables, calls the four builders and round-trips") {
            val script =
                UmlActivityScriptRenderer.render(
                    UmlActivityModel(name = "P", nodes = nodes, edges = emptyList(), activities = listOf(activity)),
                )
            script shouldContain "variable("
            script shouldContain "readVariable("
            script shouldContain "addVariableValue("
            script shouldContain "removeVariableValue("
            script shouldContain "clearVariable("
            val back = evaluate(script).elements
            val activityBack = back.filterIsInstance<UmlActivity>().single()
            activityBack.variables.map { listOf(it.name, it.type, it.multiplicity, it.isOrdered, it.isUnique) } shouldBe
                activity.variables.map { listOf(it.name, it.type, it.multiplicity, it.isOrdered, it.isUnique) }
            val nodesBack = back.filterIsInstance<UmlActivityNode>()
            nodesBack.map { it.kind } shouldBe nodes.map { it.kind }
            nodesBack.map { it.variableId?.substringAfterLast('.') } shouldBe nodes.map { it.variableId?.substringAfterLast('.') }
            nodesBack.map { n -> n.pins.map { Triple(it.name, it.direction, it.type) } } shouldBe
                nodes.map { n -> n.pins.map { Triple(it.name, it.direction, it.type) } }
        }

        test("BPMN: every variable action is a task, nothing crashes") {
            val diagram =
                KumlDiagram(
                    name = "D",
                    type = DiagramType.ACTIVITY,
                    elements = listOf(activity) + nodes + UmlActivityEdge(id = "e", sourceId = "r", targetId = "a"),
                )
            val process = UmlActivityToBpmnMapper.map(diagram)!!
            process.flowNodes.filterIsInstance<BpmnTask>().size shouldBe 4
            process.sequenceFlows.size shouldBe 1
        }
    })
