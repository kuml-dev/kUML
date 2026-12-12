package dev.kuml.transform.bpmnuml

import dev.kuml.bpmn.model.BpmnModel
import dev.kuml.bpmn.model.BpmnSubProcess
import dev.kuml.bpmn.model.BpmnTask
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlMetaValue
import dev.kuml.io.bpmn.BpmnXmlExporter
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlParameterNodeRole
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0081 / UML-0088: activity parameters become BPMN data inputs and outputs and data associations. */
class UmlActivityParameterBpmnTest :
    FunSpec({
        fun param(
            name: String,
            direction: ParameterDirection = ParameterDirection.IN,
            multiplicity: Multiplicity = Multiplicity(),
        ) = UmlParameter(id = "act.$name", name = name, type = UmlTypeRef(name = "T"), direction = direction, multiplicity = multiplicity)

        fun paramNode(
            name: String,
            role: UmlParameterNodeRole? = null,
            id: String = "pn_$name",
        ) = UmlActivityNode(
            id = id,
            name = name,
            kind = UmlActivityNodeKind.ACTIVITY_PARAMETER,
            parameterId = "act.$name",
            parameterRole = role,
        )

        val work = UmlActivityNode(id = "work", name = "Work", kind = UmlActivityNodeKind.ACTION)

        fun diagram(vararg elements: dev.kuml.core.model.KumlElement) =
            KumlDiagram(name = "D", type = DiagramType.ACTIVITY, elements = elements.toList())

        fun flow(
            from: String,
            to: String,
            id: String = "e_${from}_$to",
        ) = UmlActivityEdge(id = id, sourceId = from, targetId = to, isObjectFlow = true)

        test("input parameter: one data input, one association data input to task, no task for the parameter, no sequence flow") {
            val process =
                UmlActivityToBpmnMapper.map(
                    diagram(
                        UmlActivity(id = "act", name = "A", parameters = listOf(param("order"))),
                        paramNode("order"),
                        work,
                        flow("pn_order", "work"),
                    ),
                )!!
            process.flowNodes.size shouldBe 1
            process.dataObjects shouldBe emptyList()
            process.ioSpecification!!.dataInputs.map { it.name } shouldBe listOf("order")
            process.ioSpecification!!
                .dataInputs
                .single()
                .collection shouldBe false
            process.ioSpecification!!.dataOutputs shouldBe emptyList()
            process.sequenceFlows shouldBe emptyList()
            val assoc = process.dataAssociations.single()
            assoc.sourceRef shouldBe
                process.ioSpecification!!
                    .dataInputs
                    .single()
                    .id
            assoc.targetRef shouldBe process.flowNodes.single().id
            assoc.id shouldBe "${'$'}{D}_assoc_1".replace("${'$'}{D}", "D")
        }

        test("output parameter: association from task to data object, whatever the edge direction") {
            val process =
                UmlActivityToBpmnMapper.map(
                    diagram(
                        UmlActivity(id = "act", name = "A", parameters = listOf(param("receipt", ParameterDirection.OUT))),
                        paramNode("receipt"),
                        work,
                        flow("work", "pn_receipt"),
                    ),
                )!!
            val assoc = process.dataAssociations.single()
            assoc.sourceRef shouldBe process.flowNodes.single().id
            assoc.targetRef shouldBe
                process.ioSpecification!!
                    .dataOutputs
                    .single()
                    .id
        }

        test("split INOUT parameter: one data input, one data output and two associations") {
            val process =
                UmlActivityToBpmnMapper.map(
                    diagram(
                        UmlActivity(id = "act", name = "A", parameters = listOf(param("x", ParameterDirection.INOUT))),
                        paramNode("x", role = UmlParameterNodeRole.INPUT, id = "pn_in"),
                        paramNode("x", role = UmlParameterNodeRole.OUTPUT, id = "pn_out"),
                        work,
                        flow("pn_in", "work"),
                        flow("work", "pn_out"),
                    ),
                )!!
            val io = process.ioSpecification!!
            io.dataInputs.map { it.name } shouldBe listOf("x")
            io.dataOutputs.map { it.name } shouldBe listOf("x")
            val taskId = process.flowNodes.single().id
            process.dataAssociations.map { it.sourceRef to it.targetRef } shouldBe
                listOf(io.dataInputs.single().id to taskId, taskId to io.dataOutputs.single().id)
        }

        test("combined INOUT node: flow out of the node reads the data input, flow into it writes the data output") {
            fun combined(vararg flows: UmlActivityEdge) =
                UmlActivityToBpmnMapper.map(
                    diagram(
                        UmlActivity(id = "act", name = "A", parameters = listOf(param("x", ParameterDirection.INOUT))),
                        paramNode("x"),
                        work,
                        *flows,
                    ),
                )!!

            val reads = combined(flow("pn_x", "work"))
            val readIo = reads.ioSpecification!!
            readIo.dataInputs.size shouldBe 1
            readIo.dataOutputs.size shouldBe 1
            val readTask = reads.flowNodes.single().id
            reads.dataAssociations.single().let { it.sourceRef to it.targetRef } shouldBe (readIo.dataInputs.single().id to readTask)

            val writes = combined(flow("work", "pn_x"))
            val writeIo = writes.ioSpecification!!
            val writeTask = writes.flowNodes.single().id
            writes.dataAssociations.single().let { it.sourceRef to it.targetRef } shouldBe (writeTask to writeIo.dataOutputs.single().id)
        }

        test("INOUT shown by an input node only still has one data input and one data output") {
            val process =
                UmlActivityToBpmnMapper.map(
                    diagram(
                        UmlActivity(id = "act", name = "A", parameters = listOf(param("x", ParameterDirection.INOUT))),
                        paramNode("x", role = UmlParameterNodeRole.INPUT),
                        work,
                        flow("pn_x", "work"),
                    ),
                )!!
            process.ioSpecification!!.dataInputs.size shouldBe 1
            process.ioSpecification!!.dataOutputs.size shouldBe 1
        }

        test("multiplicity 0..* makes a collection data input, 0..1 does not") {
            val process =
                UmlActivityToBpmnMapper.map(
                    diagram(
                        UmlActivity(
                            id = "act",
                            name = "A",
                            parameters =
                                listOf(
                                    param("many", multiplicity = Multiplicity(lower = 0, upper = null)),
                                    param("few", multiplicity = Multiplicity(lower = 0, upper = 1)),
                                ),
                        ),
                        paramNode("many"),
                        paramNode("few"),
                    ),
                )!!
            process.ioSpecification!!.dataInputs.associate { it.name to it.collection } shouldBe mapOf("many" to true, "few" to false)
        }

        test("a flow from a parameter to a decision is dropped and noted in the process metadata and the script") {
            val decision = UmlActivityNode(id = "dec", name = "Check", kind = UmlActivityNodeKind.DECISION)
            val diagram =
                diagram(
                    UmlActivity(id = "act", name = "A", parameters = listOf(param("order"))),
                    paramNode("order"),
                    decision,
                    flow("pn_order", "dec"),
                )
            val process = UmlActivityToBpmnMapper.map(diagram)!!
            process.dataAssociations shouldBe emptyList()
            (process.metadata["uml.droppedParameterFlows"] as KumlMetaValue.Text).value shouldBe "order -> Check"
            val script = BpmnProcessScriptRenderer.render(process)
            script shouldContain "// UML-0081: flow order -> Check not exported (a data association needs a task)"
        }

        test("line breaks in names cannot leave the comment line of a dropped flow") {
            val decision = UmlActivityNode(id = "dec", name = "Ch\neck // x()", kind = UmlActivityNodeKind.DECISION)
            val process =
                UmlActivityToBpmnMapper.map(
                    diagram(
                        UmlActivity(id = "act", name = "A", parameters = listOf(param("order"))),
                        paramNode("order"),
                        decision,
                        flow("pn_order", "dec"),
                    ),
                )!!
            val script = BpmnProcessScriptRenderer.render(process)
            script.lines().none { it.trim().startsWith("eck") || it.trim().startsWith("x()") } shouldBe true
            script.lines().single { it.contains("UML-0081: flow") } shouldContain "not exported"
        }

        test("nested frames stay one process without a sub-process") {
            val process =
                UmlActivityToBpmnMapper.map(
                    diagram(
                        UmlActivity(id = "act", name = "A", parameters = listOf(param("p"))),
                        UmlActivity(id = "inner", name = "Inner", ownerActivityId = "act"),
                        paramNode("p"),
                        work,
                        flow("pn_p", "work"),
                    ),
                )!!
            process.flowNodes.none { it is BpmnSubProcess } shouldBe true
            process.flowNodes.single() shouldBe
                BpmnTask(id = process.flowNodes.single().id, name = "Work", incoming = emptyList(), outgoing = emptyList())
        }

        test("the script declares data inputs, outputs and associations and the XML export contains them in standard form") {
            val process =
                UmlActivityToBpmnMapper.map(
                    diagram(
                        UmlActivity(
                            id = "act",
                            name = "A",
                            parameters =
                                listOf(
                                    param("order"),
                                    param("list", ParameterDirection.OUT, Multiplicity(lower = 0, upper = null)),
                                ),
                        ),
                        paramNode("order"),
                        paramNode("list"),
                        work,
                        flow("pn_order", "work"),
                        flow("work", "pn_list"),
                    ),
                )!!
            val script = BpmnProcessScriptRenderer.render(process)
            script shouldContain """val D_in_1 = dataInput(name = "order")"""
            script shouldContain """val D_out_2 = dataOutput(name = "list", collection = true)"""
            script shouldContain "dataAssociation(from = D_in_1, to = D_task_3)"
            script shouldContain "dataAssociation(from = D_task_3, to = D_out_2)"
            val xml = BpmnXmlExporter().export(BpmnModel(name = "M", processes = listOf(process)))
            xml shouldContain "<ioSpecification id="
            xml shouldContain "<dataInput id="
            xml shouldContain """isCollection="true""""
            xml shouldContain "<dataInputAssociation id="
            xml shouldContain "<dataOutputAssociation id="
            xml shouldNotContain "<dataObject"
            xml shouldNotContain "<dataAssociation"
            xml shouldNotContain "<subProcess"
        }

        test("a diagram without activities exports byte for byte as before (no data objects)") {
            val diagram = diagram(UmlActivityNode(id = "i", name = "Go", kind = UmlActivityNodeKind.INITIAL), work, flow("i", "work", "e1"))
            val process = UmlActivityToBpmnMapper.map(diagram)!!
            process.dataObjects shouldBe emptyList()
            process.dataAssociations shouldBe emptyList()
            process.metadata shouldBe emptyMap()
            BpmnProcessScriptRenderer.render(process) shouldBe
                """
                // Generated by kUML UML Activity→BPMN transformer — do not edit manually.
                // Source diagram: D

                bpmnModel("D") {
                    process(id = "D", name = "D") {

                        val D_start_1 = startEvent(name = "Go")
                        val D_task_2 = task(name = "Work")

                        sequenceFlow(from = D_start_1, to = D_task_2)
                    }

                    diagram("D", processId = "D")
                }

                """.trimIndent() + "\n"
        }
    })
