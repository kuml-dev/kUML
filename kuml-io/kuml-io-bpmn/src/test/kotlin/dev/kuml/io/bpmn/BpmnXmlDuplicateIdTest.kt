package dev.kuml.io.bpmn

import dev.kuml.bpmn.model.BpmnCollaboration
import dev.kuml.bpmn.model.BpmnDataObject
import dev.kuml.bpmn.model.BpmnLane
import dev.kuml.bpmn.model.BpmnModel
import dev.kuml.bpmn.model.BpmnParticipant
import dev.kuml.bpmn.model.BpmnProcess
import dev.kuml.bpmn.model.BpmnTask
import dev.kuml.bpmn.model.DataAssociation
import dev.kuml.bpmn.model.MessageFlow
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

class BpmnXmlDuplicateIdTest :
    FunSpec({
        test("a pool with the id of its process is written under another id and references follow") {
            val model =
                BpmnModel(
                    name = "M",
                    processes = listOf(BpmnProcess(id = "customer", flowNodes = listOf(BpmnTask(id = "t")))),
                    collaborations =
                        listOf(
                            BpmnCollaboration(
                                id = "c",
                                participants = listOf(BpmnParticipant(id = "customer", processRef = "customer")),
                                messageFlows = listOf(MessageFlow(id = "m", sourceRef = "customer", targetRef = "t")),
                            ),
                        ),
                )
            val exported = BpmnXmlExporter().exportWithWarnings(model)
            exported.warnings.joinToString() shouldContain "'customer_pool'"
            val collaboration =
                BpmnXmlImporter()
                    .importWithWarnings(exported.xml)
                    .model.collaborations
                    .single()
            collaboration.participants.single().id shouldBe "customer_pool"
            collaboration.participants.single().processRef shouldBe "customer"
            collaboration.messageFlows.single().sourceRef shouldBe "customer_pool"
        }

        test("equal default pool and lane ids of two collaborations stay unique") {
            fun collaboration(
                id: String,
                processId: String,
            ) = BpmnCollaboration(
                id = id,
                participants =
                    listOf(
                        BpmnParticipant(id = "pool_1", processRef = processId, lanes = listOf(BpmnLane(id = "pool_1_lane_1"))),
                    ),
            )
            val model =
                BpmnModel(
                    name = "M",
                    processes = listOf(BpmnProcess(id = "p1"), BpmnProcess(id = "p2")),
                    collaborations = listOf(collaboration("c1", "p1"), collaboration("c2", "p2")),
                )
            val imported = BpmnXmlImporter().importWithWarnings(BpmnXmlExporter().export(model)).model
            imported.collaborations.map { it.participants.single().id } shouldContainExactly listOf("pool_1", "pool_1_pool")
        }

        test("an ambiguous duplicate id is rejected") {
            val model =
                BpmnModel(
                    name = "M",
                    processes = listOf(BpmnProcess(id = "x", flowNodes = listOf(BpmnTask(id = "x")))),
                )
            shouldThrow<IllegalArgumentException> { BpmnXmlExporter().export(model) }.message.orEmpty() shouldContain
                "duplicate id 'x'"
        }

        test("generated data input and output ids do not collide with model ids") {
            val model =
                BpmnModel(
                    name = "M",
                    processes =
                        listOf(
                            BpmnProcess(
                                id = "p",
                                flowNodes = listOf(BpmnTask(id = "t")),
                                dataObjects = listOf(BpmnDataObject(id = "a_in"), BpmnDataObject(id = "b_out")),
                                dataAssociations =
                                    listOf(
                                        DataAssociation(id = "a", sourceRef = "a_in", targetRef = "t"),
                                        DataAssociation(id = "b", sourceRef = "t", targetRef = "b_out"),
                                    ),
                            ),
                        ),
                )
            val xml = BpmnXmlExporter().export(model)
            xml shouldContain """<dataInput id="a_in_2"/>"""
            xml shouldContain """<dataOutput id="b_out_2"/>"""
            val result = BpmnXmlImporter().importWithWarnings(xml)
            result.warnings shouldBe emptyList()
            result.model.processes
                .single()
                .dataAssociations
                .map { it.sourceRef to it.targetRef } shouldContainExactly listOf("a_in" to "t", "t" to "b_out")
        }

        test("the name of a data store reference goes to an unnamed store, else it is reported") {
            val result =
                BpmnXmlImporter().importWithWarnings(
                    definitions(
                        """<dataStore id="ds"/><dataStore id="e" name="Own"/>
                           <process id="p"><dataStoreReference id="r" name="Orders" dataStoreRef="ds"/>
                             <dataStoreReference id="r2" name="Other" dataStoreRef="e"/></process>""",
                    ),
                )
            result.model.dataStores.map { it.name } shouldContainExactly listOf("Orders", "Own")
            result.warnings shouldContainExactly listOf("1 data store reference name(s) not imported")
        }

        test("every dangling reference is reported") {
            val result =
                BpmnXmlImporter().importWithWarnings(
                    definitions(
                        """<process id="p"><task id="t"><dataInputAssociation id="d"><sourceRef>gone</sourceRef></dataInputAssociation></task>
                             <boundaryEvent id="b" attachedToRef="nope"/><exclusiveGateway id="g" default="nof"/>
                             <textAnnotation id="n"><text>x</text></textAnnotation>
                             <association id="a" sourceRef="n" targetRef="missing"/></process>""",
                    ),
                )
            result.warnings shouldContainExactly listOf("4 reference(s) to an unknown element")
        }
    })
