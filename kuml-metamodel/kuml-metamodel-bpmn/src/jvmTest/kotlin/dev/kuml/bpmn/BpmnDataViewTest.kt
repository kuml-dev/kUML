package dev.kuml.bpmn

import dev.kuml.bpmn.constraint.displayWarnings
import dev.kuml.bpmn.dsl.bpmnModel
import dev.kuml.bpmn.model.BpmnDataStore
import dev.kuml.bpmn.model.BpmnModel
import dev.kuml.bpmn.model.BpmnTask
import dev.kuml.bpmn.model.DataAssociation
import dev.kuml.bpmn.model.ProcessDiagram
import dev.kuml.bpmn.model.dataElements
import dev.kuml.bpmn.model.renderableElements
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

class BpmnDataViewTest :
    FunSpec({
        fun all() = ProcessDiagram(name = "d", processId = "p")

        fun only(vararg ids: String) = ProcessDiagram(name = "d", processId = "p", elementIds = ids.toList())

        fun BpmnModel.drawn(diagram: ProcessDiagram) = dataElements(diagram).associations.map { it.sourceRef to it.targetRef }

        fun BpmnModel.stores(diagram: ProcessDiagram) = dataElements(diagram).stores.map { it.id }

        fun rw(): BpmnModel =
            bpmnModel(name = "m") {
                dataStore(name = "Ledger", id = "ledger")
                dataStore(name = "Unused", id = "unused")
                process(id = "p", name = "P") {
                    val task = task(name = "Work")
                    val doc = dataObject(name = "Doc")
                    dataAssociation(from = doc, to = task)
                    dataAssociation(from = task, to = "ledger")
                    dataAssociation(from = "ledger", to = task)
                }
            }

        test("read and write are drawn, a referenced store automatically, an unreferenced one only when listed") {
            val model = rw()
            model.drawn(all()).size shouldBe 3
            model.stores(all()) shouldContainExactly listOf("ledger")
            val listed = only("unused")
            model.stores(listed) shouldContainExactly listOf("unused")
            model.drawn(listed).shouldBeEmpty()
            val ids = model.renderableElements(all()).map { it.id }
            ids.count { it == "ledger" } shouldBe 1
            ids.toSet().size shouldBe ids.size
        }

        test("an association is drawn only when listed once elementIds is not empty") {
            val model = rw()
            val task =
                model.processes
                    .single()
                    .flowNodes
                    .single()
                    .id
            val assoc = model.processes.single().dataAssociations
            val diagram = only(task, assoc[1].id)
            model.drawn(diagram) shouldContainExactly listOf(task to "ledger")
            model.stores(diagram) shouldContainExactly listOf("ledger")
        }

        fun boundary(): BpmnModel =
            bpmnModel(name = "m") {
                dataStore(name = "Ledger", id = "ledger")
                process(id = "p", name = "P") {
                    val task = task(name = "Work")
                    val event = boundaryEvent(attachedTo = task, name = "Late")
                    dataAssociation(from = event, to = "ledger")
                    dataAssociation(from = task, to = event)
                }
            }

        test("a boundary event counts as its host, with and without elementIds; an unlisted one is no end") {
            val model = boundary()
            val (task, event) =
                model.processes
                    .single()
                    .flowNodes
                    .map { it.id }
            val (write, loop) = model.processes.single().dataAssociations
            model.drawn(all()) shouldContainExactly listOf(event to "ledger")
            model.drawn(only(task, event, write.id, loop.id)) shouldContainExactly listOf(event to "ledger")
            model.drawn(only(task, write.id)).shouldBeEmpty()
        }

        test("a sub-process and its own child are not connected, a child and a store are") {
            val model =
                bpmnModel(name = "m") {
                    dataStore(name = "Ledger", id = "ledger")
                    process(id = "p", name = "P") {
                        val sub = subProcess(name = "Sub", expanded = true) { task(name = "Inner") }
                        dataAssociation(from = sub, to = "sub_1_task_1")
                    }
                }
            val sub =
                model.processes
                    .single()
                    .flowNodes
                    .single() as dev.kuml.bpmn.model.BpmnSubProcess
            val child = sub.flowElementNodes.single().id
            val withChild =
                model.copy(
                    processes =
                        model.processes.map {
                            it.copy(
                                dataAssociations =
                                    listOf(
                                        DataAssociation(id = "a", sourceRef = sub.id, targetRef = child),
                                        DataAssociation(id = "b", sourceRef = child, targetRef = sub.id),
                                        DataAssociation(id = "c", sourceRef = child, targetRef = "ledger"),
                                    ),
                            )
                        },
                )
            withChild.drawn(all()) shouldContainExactly listOf(child to "ledger")
        }

        test("a store with the id of a flow node does not replace the node") {
            val model =
                rw().let { base ->
                    val task =
                        base.processes
                            .single()
                            .flowNodes
                            .single()
                            .id
                    base.copy(dataStores = base.dataStores + BpmnDataStore(id = task, name = "Clash"))
                }
            val task =
                model.processes
                    .single()
                    .flowNodes
                    .single()
                    .id
            val diagram = only(task)
            val elements = model.renderableElements(diagram).filter { it.id == task }
            elements.single().shouldBeInstanceOf<BpmnTask>()
        }

        test("drawn and warned associations are disjoint and together cover all of them") {
            val model =
                bpmnModel(name = "m") {
                    dataStore(name = "Ledger", id = "ledger")
                    process(id = "p", name = "P") {
                        val task = task(name = "Work")
                        val doc = dataObject(name = "Doc")
                        dataAssociation(from = doc, to = task)
                        dataAssociation(from = task, to = "ledger")
                        dataAssociation(from = "ghost", to = task)
                        dataAssociation(from = task, to = task)
                        subProcess(name = "Sub", expanded = false) {}
                        subProcess(name = "Open", expanded = true) {
                            val inner = task(name = "Inner")
                            dataAssociation(from = inner, to = "ledger")
                        }
                    }
                }
            val process = model.processes.single()
            val inner =
                process.flowNodes
                    .filterIsInstance<dev.kuml.bpmn.model.BpmnSubProcess>()
                    .flatMap { it.innerDataAssociations }
            val every = process.dataAssociations + inner
            val drawn = model.dataElements(all()).associations.map { it.id }
            val warned = model.displayWarnings(all()).map { it.elementId }
            drawn.intersect(warned.toSet()).shouldBeEmpty()
            (drawn + warned) shouldContainExactlyInAnyOrder every.map { it.id }
        }

        test("an unknown process gives nothing") {
            val data = rw().dataElements(ProcessDiagram(name = "d", processId = "nope"))
            data.associations.shouldBeEmpty()
            data.stores.shouldBeEmpty()
        }
    })
