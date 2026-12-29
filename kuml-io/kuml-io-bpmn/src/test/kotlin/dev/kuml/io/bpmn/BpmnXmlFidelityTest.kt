package dev.kuml.io.bpmn

import dev.kuml.bpmn.model.BpmnCollaboration
import dev.kuml.bpmn.model.BpmnDataObject
import dev.kuml.bpmn.model.BpmnDataStore
import dev.kuml.bpmn.model.BpmnEvent
import dev.kuml.bpmn.model.BpmnGateway
import dev.kuml.bpmn.model.BpmnLane
import dev.kuml.bpmn.model.BpmnModel
import dev.kuml.bpmn.model.BpmnParticipant
import dev.kuml.bpmn.model.BpmnProcess
import dev.kuml.bpmn.model.BpmnSubProcess
import dev.kuml.bpmn.model.BpmnTask
import dev.kuml.bpmn.model.DataAssociation
import dev.kuml.bpmn.model.EventBehaviour
import dev.kuml.bpmn.model.EventDefinition
import dev.kuml.bpmn.model.EventPosition
import dev.kuml.bpmn.model.GatewayDirection
import dev.kuml.bpmn.model.GatewayType
import dev.kuml.bpmn.model.MessageFlow
import dev.kuml.bpmn.model.MultiInstanceLoop
import dev.kuml.bpmn.model.SequenceFlow
import dev.kuml.bpmn.model.StandardLoop
import dev.kuml.bpmn.model.TaskType
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

internal fun definitions(inner: String): String =
    """<definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL" name="X">$inner</definitions>"""

/** Every construct the XML can hold, in the normal form an import produces. */
internal fun fullModel(): BpmnModel {
    val inner =
        BpmnSubProcess(
            id = "tx",
            name = "Pay",
            expanded = true,
            transactional = true,
            flowElements = listOf("charge"),
            flowElementNodes =
                listOf(
                    BpmnTask(
                        id = "charge",
                        name = "Charge",
                        loopCharacteristics = StandardLoop(testBefore = true, loopCondition = "a < b"),
                    ),
                ),
            loopCharacteristics = MultiInstanceLoop(sequential = true, cardinality = "3"),
        )
    val process =
        BpmnProcess(
            id = "p",
            name = "Order \"one\"\nline\ttwo",
            flowNodes =
                listOf(
                    BpmnEvent(
                        id = "start",
                        position = EventPosition.START,
                        definition = EventDefinition.MESSAGE,
                        interrupting = false,
                    ),
                    BpmnGateway(
                        id = "gw",
                        gatewayType = GatewayType.EXCLUSIVE,
                        direction = GatewayDirection.DIVERGING,
                        defaultFlow = "f2",
                    ),
                    BpmnTask(id = "t", name = "Check", taskType = TaskType.USER),
                    inner,
                    BpmnEvent(id = "end", position = EventPosition.END, behaviour = EventBehaviour.THROWING),
                ),
            sequenceFlows =
                listOf(
                    SequenceFlow(id = "f1", sourceRef = "start", targetRef = "gw", immediate = true),
                    SequenceFlow(id = "f2", sourceRef = "gw", targetRef = "t", isDefault = true),
                    SequenceFlow(id = "f3", sourceRef = "gw", targetRef = "tx", conditionExpression = "x > 1"),
                    SequenceFlow(id = "f4", sourceRef = "t", targetRef = "end", isDefault = true),
                ),
            dataObjects = listOf(BpmnDataObject(id = "d", name = "Order", collection = true)),
            dataAssociations =
                listOf(
                    DataAssociation(id = "a1", sourceRef = "d", targetRef = "t"),
                    DataAssociation(id = "a2", sourceRef = "t", targetRef = "db"),
                ),
        )
    return BpmnModel(
        name = "Full",
        processes = listOf(process, BpmnProcess(id = "q", flowNodes = listOf(BpmnTask(id = "u")))),
        dataStores = listOf(BpmnDataStore(id = "db", name = "Orders", unlimited = true)),
        collaborations =
            listOf(
                BpmnCollaboration(
                    id = "c",
                    participants =
                        listOf(
                            BpmnParticipant(
                                id = "pa",
                                name = "Shop",
                                processRef = "p",
                                lanes =
                                    listOf(
                                        BpmnLane(
                                            id = "l1",
                                            name = "Sales",
                                            flowNodeRefs = listOf("t"),
                                            childLanes = listOf(BpmnLane(id = "l2", flowNodeRefs = listOf("gw"))),
                                        ),
                                        BpmnLane(id = "l3", name = "Empty"),
                                    ),
                            ),
                            BpmnParticipant(id = "pb", name = "Bank", processRef = "q"),
                        ),
                    messageFlows = listOf(MessageFlow(id = "mf", name = "pay", sourceRef = "t", targetRef = "u")),
                ),
            ),
    )
}

class BpmnXmlFidelityTest :
    FunSpec({
        test("full model survives export and import, and the second export is byte-identical") {
            val model = fullModel()
            val xml = BpmnXmlExporter().export(model)
            val back = BpmnXmlImporter().importWithWarnings(xml)
            back.warnings shouldBe
                listOf("diagram interchange (positions, sizes, colours) is not imported; kUML computes its own layout")
                    .filter { "BPMNDiagram" in xml }
            back.model shouldBe model
            BpmnXmlExporter().export(back.model) shouldBe xml
        }

        test("export writes schema order, lanes, transaction and default attributes") {
            val xml = BpmnXmlExporter().export(fullModel())
            xml shouldContain "<laneSet id=\"p_lanes\">"
            xml shouldContain "<childLaneSet id=\"l1_children\">"
            (xml.indexOf("<laneSet") < xml.indexOf("<startEvent")) shouldBe true
            xml shouldContain "<transaction id=\"tx\""
            xml shouldContain "isInterrupting=\"false\""
            xml shouldContain "gatewayDirection=\"Diverging\""
            xml shouldContain "isImmediate=\"true\""
            xml shouldContain "isUnlimited=\"true\""
            xml shouldContain "default=\"f2\""
            xml shouldContain "<userTask id=\"t\" name=\"Check\" default=\"f4\">"
            xml shouldNotContain "isDefault="
            xml shouldContain "name=\"Order &quot;one&quot;&#10;line&#9;two\""
        }

        test("a default flow of a source without a default attribute keeps isDefault and warns") {
            val model =
                BpmnModel(
                    name = "M",
                    processes =
                        listOf(
                            BpmnProcess(
                                id = "p",
                                flowNodes = listOf(BpmnEvent(id = "s", position = EventPosition.START), BpmnTask(id = "t")),
                                sequenceFlows = listOf(SequenceFlow(id = "f", sourceRef = "s", targetRef = "t", isDefault = true)),
                            ),
                        ),
                )
            val result = BpmnXmlExporter().exportWithWarnings(model)
            result.xml shouldContain "isDefault=\"true\""
            result.warnings.any { "isDefault" in it } shouldBe true
        }

        test("import reads process lanes onto the first pool, resolves QNames and data references") {
            val xml =
                definitions(
                    """<collaboration id="c"><participant id="pa" processRef="tns:p"/><participant id="pb" processRef="p"/></collaboration>
                       <process id="p" isExecutable="false">
                         <laneSet id="ls"><lane id="l"><flowNodeRef>t</flowNodeRef><childLaneSet><lane id="m"/></childLaneSet></lane></laneSet>
                         <task id="t"><property id="pr" name="__targetRef_placeholder"/>
                           <dataInputAssociation id="in"><sourceRef>ref</sourceRef><targetRef>pr</targetRef></dataInputAssociation>
                           <dataOutputAssociation id="out"><targetRef>sref</targetRef></dataOutputAssociation></task>
                         <dataObjectReference id="ref" name="Invoice" dataObjectRef="obj"/>
                         <dataObject id="obj"/>
                         <dataStoreReference id="sref" name="DB"/>
                       </process>""",
                )
            val result = BpmnXmlImporter().importWithWarnings(xml)
            result.warnings shouldBe emptyList()
            val model = result.model
            val pools = model.collaborations.single().participants
            pools[0].processRef shouldBe "p"
            pools[0]
                .lanes
                .single()
                .childLanes
                .single()
                .id shouldBe "m"
            pools[1].lanes shouldHaveSize 0
            val process = model.processes.single()
            process.dataObjects.single().name shouldBe "Invoice"
            process.dataAssociations.map { it.sourceRef to it.targetRef } shouldBe listOf("obj" to "t", "t" to "sref")
            model.dataStores.single() shouldBe BpmnDataStore(id = "sref", name = "DB")
        }

        test("missing ids are generated without colliding with existing ones") {
            val result =
                BpmnXmlImporter().importWithWarnings(definitions("""<process id="p"><task/><task id="task_1"/><task/></process>"""))
            result.model.processes
                .single()
                .flowNodes
                .map { it.id } shouldBe listOf("task_2", "task_1", "task_3")
            result.warnings shouldBe listOf("2 element(s) without id received a generated id")
        }

        test("notes inside a sub-process move to the process") {
            val process =
                BpmnXmlImporter()
                    .import(
                        definitions(
                            """<process id="p"><subProcess id="s"><task id="t"/>
                               <textAnnotation id="n"><text>x</text></textAnnotation>
                               <association id="a" sourceRef="n" targetRef="t"/></subProcess></process>""",
                        ),
                    ).processes
                    .single()
            process.textAnnotations.single().id shouldBe "n"
            process.associations
                .single()
                .link.targetId shouldBe "t"
            (process.flowNodes.single() as BpmnSubProcess).flowElements shouldBe listOf("t")
        }
    })
