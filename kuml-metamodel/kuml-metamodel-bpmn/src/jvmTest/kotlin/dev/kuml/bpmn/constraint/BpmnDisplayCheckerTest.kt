package dev.kuml.bpmn.constraint

import dev.kuml.bpmn.dsl.bpmnModel
import dev.kuml.bpmn.model.BpmnModel
import dev.kuml.bpmn.model.ChoreographyDiagram
import dev.kuml.bpmn.model.CollaborationDiagram
import dev.kuml.bpmn.model.ConversationDiagram
import dev.kuml.bpmn.model.MessageFlow
import dev.kuml.bpmn.model.ProcessDiagram
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

class BpmnDisplayCheckerTest :
    FunSpec({
        fun model(
            flows: List<MessageFlow> = emptyList(),
            laneRefs: List<String> = emptyList(),
        ): BpmnModel {
            val built =
                bpmnModel(name = "m") {
                    process(id = "p", name = "P") {
                        task(name = "Work")
                        subProcess(name = "Sub", expanded = true) {
                            subProcess(name = "Deep", expanded = true) { task(name = "Hidden") }
                        }
                    }
                    process(id = "q", name = "Q") { task(name = "Other") }
                    process(id = "r", name = "R") { task(name = "Lonely") }
                    collaboration(name = "C", id = "c") {
                        pool(name = "Us", id = "us") {
                            process(processId = "p")
                            lane(name = "Lane") { contains(*laneRefs.toTypedArray()) }
                        }
                        pool(name = "Them", id = "them") { process(processId = "q") }
                    }
                }
            return built.copy(collaborations = built.collaborations.map { it.copy(messageFlows = flows) })
        }

        val collaboration = CollaborationDiagram(name = "c", collaborationId = "c")

        fun BpmnModel.idOf(name: String): String {
            fun walk(nodes: List<dev.kuml.bpmn.model.BpmnFlowNode>): List<dev.kuml.bpmn.model.BpmnFlowNode> =
                nodes + nodes.filterIsInstance<dev.kuml.bpmn.model.BpmnSubProcess>().flatMap { walk(it.flowElementNodes) }
            return processes.flatMap { walk(it.flowNodes) }.first { it.name == name }.id
        }

        fun warnings(flow: MessageFlow) = model(flows = listOf(flow)).displayWarnings(collaboration).map { it.message }

        test("each reason of a message flow that is not drawn is named") {
            val base = model()
            val work = base.idOf("Work")
            warnings(MessageFlow(id = "f", sourceRef = work, targetRef = "nope")) shouldContainExactly
                listOf("Message flow is not drawn: target 'nope' does not exist in the model.")
            warnings(MessageFlow(id = "f", sourceRef = work, targetRef = base.idOf("Hidden")))
                .single() shouldContain "is inside a sub-process, which this diagram does not show."
            warnings(MessageFlow(id = "f", sourceRef = base.idOf("Lonely"), targetRef = work)) shouldContainExactly
                listOf(
                    "Message flow is not drawn: source '${base.idOf("Lonely")}' belongs to process 'r', " +
                        "which has no pool in this diagram.",
                )
            warnings(MessageFlow(id = "f", sourceRef = work, targetRef = base.idOf("Other"))).shouldBeEmpty()
        }

        test("a lane names unknown nodes and nodes of another pool") {
            val base = model()
            val messages = model(laneRefs = listOf("nope", base.idOf("Other"), base.idOf("Work"))).displayWarnings(collaboration)
            messages shouldHaveSize 2
            messages[0].message shouldBe "Lane ignores node 'nope': it does not exist in the model."
            messages[1].message shouldContain "it belongs to another pool"
        }

        test("a drawn association is silent, one inside a sub-process is reported with its unknown end") {
            val model =
                bpmnModel(name = "m") {
                    process(id = "p", name = "P") {
                        val task = task(name = "Work")
                        val data = dataObject(name = "Doc")
                        dataAssociation(from = data, to = task)
                        subProcess(name = "Sub", expanded = true) { dataAssociation(from = "ghost", to = task) }
                    }
                }
            val messages = model.displayWarnings(ProcessDiagram(name = "d", processId = "p")).map { it.message }
            messages shouldHaveSize 1
            messages.single() shouldContain "it is declared inside a sub-process, which diagrams do not support yet"
            messages.single() shouldContain "source 'ghost' does not exist in the model."
        }

        fun dataModel(
            source: (Map<String, String>) -> String,
            target: (Map<String, String>) -> String = { it.getValue("work") },
        ): BpmnModel {
            val ids = mutableMapOf<String, String>()
            val built =
                bpmnModel(name = "m") {
                    dataStore(name = "Ledger", id = "ledger")
                    process(id = "p", name = "P") {
                        val work = task(name = "Work")
                        ids["work"] = work
                        ids["input"] = dataInput(name = "In")
                        ids["note"] = textAnnotation(text = "A note")
                        sequenceFlow(from = work, to = work)
                        ids["event"] = boundaryEvent(attachedTo = work)
                        ids["open"] =
                            subProcess(name = "Open", expanded = true) {
                                ids["child"] = task(name = "Child")
                                ids["innerData"] = dataObject(name = "Inner")
                                subProcess(name = "Deeper", expanded = true) { ids["deep"] = task(name = "Deep") }
                            }
                        ids["closed"] = subProcess(name = "Closed", expanded = false) {}
                    }
                    process(id = "q", name = "Q") { ids["other"] = task(name = "Other") }
                }
            ids["flow"] =
                built.processes
                    .first()
                    .sequenceFlows
                    .single()
                    .id
            return built.copy(
                processes =
                    built.processes.map { p ->
                        if (p.id != "p") {
                            p
                        } else {
                            p.copy(
                                dataAssociations =
                                    listOf(
                                        dev.kuml.bpmn.model
                                            .DataAssociation(id = "a", sourceRef = source(ids), targetRef = target(ids)),
                                    ),
                            )
                        }
                    },
            )
        }

        fun reasonOf(
            model: BpmnModel,
            elementIds: List<String> = emptyList(),
        ): String =
            model
                .displayWarnings(ProcessDiagram(name = "d", processId = "p", elementIds = elementIds))
                .single()
                .message
                .substringAfter("is not drawn: ")

        test("each reason of an end that cannot be drawn is named") {
            val cases =
                listOf(
                    "nope" to "source 'nope' does not exist in the model.",
                    "input" to "is a data input or output, which diagrams do not draw yet.",
                    "note" to "is a text annotation, which a data association cannot connect.",
                    "flow" to "cannot be the end of a data association.",
                    "other" to "belongs to process 'q'.",
                    "innerData" to "is inside a sub-process and diagrams do not draw it yet.",
                    "deep" to "is inside a sub-process and diagrams do not draw it yet.",
                )
            for ((key, expected) in cases) {
                reasonOf(dataModel(source = { it[key] ?: key })) shouldContain expected
            }
        }

        test("a direct child of an unlisted or collapsed sub-process is not shown expanded") {
            val model = dataModel(source = { it.getValue("child") })
            val process = model.processes.first()
            val work = process.flowNodes.first().id
            reasonOf(model = model, elementIds = listOf(work, "a")) shouldContain
                "is inside a sub-process, which this diagram does not show expanded."
            val collapsed =
                model.copy(
                    processes =
                        model.processes.map { p ->
                            p.copy(
                                flowNodes =
                                    p.flowNodes.map {
                                        if (it is dev.kuml.bpmn.model.BpmnSubProcess) it.copy(expanded = false) else it
                                    },
                            )
                        },
                )
            reasonOf(collapsed) shouldContain "which this diagram does not show expanded."
        }

        test("an end that is only left out of the diagram, and the pair reasons") {
            val data = dataModel(source = { "ledger" })
            val work =
                data.processes
                    .first()
                    .flowNodes
                    .first()
                    .id
            reasonOf(model = data, elementIds = listOf("a")) shouldContain "target '$work' is not shown in this diagram."
            reasonOf(dataModel(source = { it.getValue("work") })) shouldBe "both ends are the same element."
            reasonOf(dataModel(source = { it.getValue("event") })) shouldBe "both ends fall on the same activity."
            reasonOf(dataModel(source = { it.getValue("open") }, target = { it.getValue("child") })) shouldBe
                "it connects a sub-process with one of its own elements."
        }

        test("a collaboration reports data associations as unsupported") {
            val built =
                bpmnModel(name = "m") {
                    process(id = "p", name = "P") {
                        val task = task(name = "Work")
                        dataAssociation(from = "ghost", to = task)
                    }
                    collaboration(name = "C", id = "c") {
                        pool(name = "Us", id = "us") { process(processId = "p") }
                    }
                }
            val message = built.displayWarnings(collaboration).single().message
            message shouldContain "data associations are not supported in collaboration diagrams yet."
            message shouldContain "'ghost' does not exist in the model."
        }

        test("what elementIds hides on purpose is silent, an unknown id is still reported") {
            val model =
                bpmnModel(name = "m") {
                    process(id = "p", name = "P") {
                        val task = task(name = "Work")
                        val data = dataObject(name = "Doc")
                        dataAssociation(from = data, to = task)
                        dataAssociation(from = "ghost", to = task)
                    }
                }
            val diagram = ProcessDiagram(name = "d", processId = "p", elementIds = listOf("nothing"))
            val messages = model.displayWarnings(diagram)
            messages shouldHaveSize 1
            messages.single().message shouldContain "ghost"
        }

        test("control characters are removed, long ids cut and at most 20 lines printed") {
            val evil = "a\nb\u001b[31m\u202e" + "x".repeat(200)
            val line =
                model(
                    flows = listOf(MessageFlow(id = "f", sourceRef = evil, targetRef = evil)),
                ).displayWarningLines(diagram = collaboration)
            line.single().none { it.isISOControl() || it == '\u202e' } shouldBe true
            line.single().contains("x".repeat(81)) shouldBe false

            val many = (1..25).map { MessageFlow(id = "f$it", sourceRef = "no$it", targetRef = "no$it") }
            val lines = model(flows = many).displayWarningLines(diagram = collaboration)
            lines shouldHaveSize 21
            lines.last() shouldBe "5 more elements are not drawn."
        }

        test("choreography and conversation diagrams have no warnings") {
            val model = model(flows = listOf(MessageFlow(id = "f", sourceRef = "nope", targetRef = "nope")))
            model.displayWarnings(ChoreographyDiagram(name = "d", choreographyId = "c")).shouldBeEmpty()
            model.displayWarnings(ConversationDiagram(name = "d", conversationId = "c")).shouldBeEmpty()
        }
    })
