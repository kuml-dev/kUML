package dev.kuml.transform.bpmnuml

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain

/** UML-0076: the activity frame and its parameter nodes are a documented limit of these exports; nothing may fail. */
class UmlActivityParameterExportTest :
    FunSpec({
        val activity =
            UmlActivity(
                id = "act",
                name = "Process",
                parameters =
                    listOf(
                        UmlParameter(id = "act.in", name = "in", type = UmlTypeRef(name = "T"), direction = ParameterDirection.IN),
                    ),
            )
        val param = UmlActivityNode(id = "in", name = "in", kind = UmlActivityNodeKind.ACTIVITY_PARAMETER, parameterId = "act.in")
        val action = UmlActivityNode(id = "a", name = "Act", kind = UmlActivityNodeKind.ACTION)
        val edge = UmlActivityEdge(id = "e", sourceId = "in", targetId = "a", isObjectFlow = true)

        test("the script renderer writes a parameter node as an object node and leaves the activity out") {
            val script =
                UmlActivityScriptRenderer.render(UmlActivityModel(name = "P", nodes = listOf(param, action), edges = listOf(edge)))
            script shouldContain """objectNode(name = "in")"""
            script shouldContain """action(name = "Act")"""
        }

        test("without an activity the BPMN mapper still takes the parameter node like an object node (task)") {
            val diagram = KumlDiagram(name = "P", type = DiagramType.ACTIVITY, elements = listOf(param, action, edge))
            val process = UmlActivityToBpmnMapper.map(diagram)
            process shouldNotBe null
            process!!.flowNodes.size shouldBe 2
            process.dataObjects.size shouldBe 0
        }

        test("with an activity the BPMN mapper turns the parameter into a data input of the ioSpecification (UML-0088)") {
            val diagram = KumlDiagram(name = "P", type = DiagramType.ACTIVITY, elements = listOf(activity, param, action, edge))
            val process = UmlActivityToBpmnMapper.map(diagram)
            process shouldNotBe null
            process!!.flowNodes.size shouldBe 1
            process.dataObjects.size shouldBe 0
            process.ioSpecification!!.dataInputs.size shouldBe 1
            process.sequenceFlows.size shouldBe 0
        }

        test("hostile names cannot inject code: dollar templates are escaped and line breaks stay inside comments") {
            val evil = "\${java.io.File(\"/tmp/x\").delete()}"
            val badParam = param.copy(name = evil)
            val badActivity = activity.copy(parameters = activity.parameters.map { it.copy(name = evil) })
            val diagram =
                KumlDiagram(name = "P\nprintln(1)", type = DiagramType.ACTIVITY, elements = listOf(badActivity, badParam, action, edge))
            val process = UmlActivityToBpmnMapper.map(diagram)!!
            val script = BpmnProcessScriptRenderer.render(process.copy(name = "P\nprintln(1)"))
            script shouldContain "dataInput(name = \"\\\${java.io.File("
            script.lines().none { it.trim() == "println(1)" } shouldBe true
        }
    })
