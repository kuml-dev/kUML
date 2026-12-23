package dev.kuml.transform.bpmnuml

import dev.kuml.bpmn.model.BpmnTask
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.script.EvaluatedScript
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.ScriptEvaluators
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlLinkEndData
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** Wave D6: the association actions in the activity script renderer (with a round trip) and in the BPMN mapper. */
class UmlLinkActionTransformTest :
    FunSpec({
        fun evaluate(script: String): KumlDiagram {
            val result = ScriptEvaluators.forMode(ScriptEvaluators.MODE_IN_PROCESS).evaluate(source = script)
            check(result is EvaluatedScript.Success) { "script failed: $result\n$script" }
            return (result.diagram as ExtractedDiagram.Uml).diagram
        }

        fun pin(
            node: String,
            name: String,
            dir: UmlPinDirection,
            type: String? = null,
        ) = UmlPin(id = "$node.$name", name = name, direction = dir, type = type)

        val nodes =
            listOf(
                UmlActivityNode(
                    id = "c",
                    name = "Place",
                    kind = UmlActivityNodeKind.CREATE_LINK,
                    associationName = "Places",
                    pins =
                        listOf(
                            pin("c", "order", UmlPinDirection.IN, "Order"),
                            pin("c", "order.insertAt", UmlPinDirection.IN, "UnlimitedNatural"),
                            pin("c", "customer", UmlPinDirection.IN, "Customer"),
                        ),
                    linkEnds =
                        listOf(
                            UmlLinkEndData(endName = "order", valuePinId = "c.order", positionPinId = "c.order.insertAt"),
                            UmlLinkEndData(endName = "customer", valuePinId = "c.customer", isReplaceAll = true),
                        ),
                ),
                UmlActivityNode(
                    id = "r",
                    name = "",
                    kind = UmlActivityNodeKind.READ_LINK,
                    associationName = "Places",
                    pins = listOf(pin("r", "order", UmlPinDirection.IN, "Order"), pin("r", "result", UmlPinDirection.OUT, "Customer")),
                    linkEnds = listOf(UmlLinkEndData(endName = "order", valuePinId = "r.order"), UmlLinkEndData(endName = "customer")),
                ),
                UmlActivityNode(
                    id = "d",
                    name = "",
                    kind = UmlActivityNodeKind.DESTROY_LINK,
                    associationName = "Places",
                    pins =
                        listOf(
                            pin("d", "order", UmlPinDirection.IN),
                            pin("d", "order.destroyAt", UmlPinDirection.IN, "UnlimitedNatural"),
                        ),
                    linkEnds =
                        listOf(
                            UmlLinkEndData(
                                endName = "order",
                                valuePinId = "d.order",
                                positionPinId = "d.order.destroyAt",
                                isDestroyDuplicates = true,
                            ),
                        ),
                ),
                UmlActivityNode(
                    id = "x",
                    name = "Forget",
                    kind = UmlActivityNodeKind.CLEAR_ASSOCIATION,
                    associationName = "Places",
                    pins = listOf(pin("x", "object", UmlPinDirection.IN, "Customer")),
                ),
            )

        test("the script calls the four builders and round-trips kind, association, ends, flags and pins") {
            val script = UmlActivityScriptRenderer.render(UmlActivityModel(name = "P", nodes = nodes, edges = emptyList()))
            script shouldContain "createLink("
            script shouldContain "readLink("
            script shouldContain "destroyLink("
            script shouldContain "clearAssociation("
            script shouldContain "association = \"Places\""
            val back = evaluate(script).elements.filterIsInstance<UmlActivityNode>()
            back.map { it.kind } shouldBe nodes.map { it.kind }
            back.map { it.associationName } shouldBe nodes.map { it.associationName }

            fun shape(n: UmlActivityNode) = n.linkEnds.map { it.endName to (it.valuePinId != null) to (it.positionPinId != null) }

            back.map(::shape) shouldBe nodes.map(::shape)
            back.map { n -> n.linkEnds.map { it.isReplaceAll to it.isDestroyDuplicates } } shouldBe
                nodes.map { n -> n.linkEnds.map { it.isReplaceAll to it.isDestroyDuplicates } }
            back.map { n -> n.pins.map { Triple(it.name, it.direction, it.type) } } shouldBe
                nodes.map { n -> n.pins.map { Triple(it.name, it.direction, it.type) } }
        }

        test("a second script round trip is stable") {
            val first = UmlActivityScriptRenderer.render(UmlActivityModel(name = "P", nodes = nodes, edges = emptyList()))
            val back = evaluate(first).elements.filterIsInstance<UmlActivityNode>()
            val second = UmlActivityScriptRenderer.render(UmlActivityModel(name = "P", nodes = back, edges = emptyList()))
            second.replace(Regex("val \\w+ = "), "") shouldBe first.replace(Regex("val \\w+ = "), "")
        }

        test("a node the DSL would reject is written as a plain action") {
            val broken = nodes[0].copy(name = "Broken", associationName = " ")
            val brokenEnds = nodes[0].copy(name = "Odd", linkEnds = listOf(UmlLinkEndData(endName = "nope", valuePinId = "c.missing")))
            val script =
                UmlActivityScriptRenderer.render(
                    UmlActivityModel(name = "P", nodes = listOf(broken, brokenEnds), edges = emptyList()),
                )
            script shouldNotContain "createLink("
            script shouldContain "action(name = \"Broken\")"
            script shouldContain "action(name = \"Odd\")"
        }

        test("a hostile association name is escaped in the script") {
            val hostile = nodes[3].copy(associationName = "a\"b\\c\$d")
            val script = UmlActivityScriptRenderer.render(UmlActivityModel(name = "P", nodes = listOf(hostile), edges = emptyList()))
            evaluate(script)
                .elements
                .filterIsInstance<UmlActivityNode>()
                .single()
                .associationName shouldBe "a\"b\\c\$d"
        }

        test("BPMN: every association action is a task, nothing crashes") {
            val diagram =
                KumlDiagram(
                    name = "D",
                    type = DiagramType.ACTIVITY,
                    elements = nodes + UmlActivityEdge(id = "e", sourceId = "c", targetId = "r"),
                )
            val process = UmlActivityToBpmnMapper.map(diagram)!!
            process.flowNodes.filterIsInstance<BpmnTask>().size shouldBe 4
            process.sequenceFlows.size shouldBe 1
        }
    })
