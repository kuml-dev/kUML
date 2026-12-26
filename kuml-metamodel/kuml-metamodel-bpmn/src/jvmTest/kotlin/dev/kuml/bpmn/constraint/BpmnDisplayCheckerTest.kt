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

        test("data associations are reported, with unknown ends, also inside sub-processes") {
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
            messages shouldHaveSize 2
            messages.forEach { it shouldContain "data associations are not supported in diagrams yet." }
            messages.single { "ghost" in it } shouldContain "'ghost' does not exist in the model."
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
