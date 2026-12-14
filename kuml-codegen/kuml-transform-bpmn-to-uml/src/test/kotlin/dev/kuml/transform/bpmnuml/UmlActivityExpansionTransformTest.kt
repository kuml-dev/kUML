package dev.kuml.transform.bpmnuml

import dev.kuml.core.dsl.activityDiagram
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlMetaValue
import dev.kuml.core.script.EvaluatedScript
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.ScriptEvaluators
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlExpansionKind
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

/** UML 2.5.1 16.12: expansion regions in the activity script renderer and the BPMN mapping. */
class UmlActivityExpansionTransformTest :
    FunSpec({
        fun source(): KumlDiagram =
            activityDiagram(name = "Check") {
                lateinit var start: UmlActivityNode
                lateinit var region: UmlActivityNode
                lateinit var inner: UmlActivityNode
                lateinit var one: UmlActivityNode
                activity(name = "Check") {
                    start = initial()
                    region =
                        expansion(name = "Lines", mode = UmlExpansionKind.PARALLEL, inputs = listOf("lines"), outputs = listOf("done")) {
                            inner =
                                expansion(mode = UmlExpansionKind.STREAM, inputs = listOf("parts")) {
                                    one = action("Check part")
                                }
                        }
                }
                edge(from = start, to = region, toPin = "lines")
                edge(from = region, to = inner, fromPin = "lines", toPin = "parts")
                edge(from = inner, to = one, fromPin = "parts")
                edge(from = one, to = region, toPin = "done")
            }

        fun model(d: KumlDiagram) =
            UmlActivityModel(
                name = "Check",
                nodes = d.elements.filterIsInstance<UmlActivityNode>(),
                edges = d.elements.filterIsInstance<UmlActivityEdge>(),
                activities = d.elements.filterIsInstance<UmlActivity>(),
            )

        fun evaluate(script: String): KumlDiagram {
            val result = ScriptEvaluators.forMode(ScriptEvaluators.MODE_IN_PROCESS).evaluate(source = script)
            check(result is EvaluatedScript.Success) { "script failed: $result\n$script" }
            return (result.diagram as ExtractedDiagram.Uml).diagram
        }

        test("script to model to script is stable and keeps the nesting") {
            val first = UmlActivityScriptRenderer.render(model(source()))
            first shouldContain "expansion(name = \"Lines\", mode = dev.kuml.uml.UmlExpansionKind.PARALLEL"
            first shouldContain "mode = dev.kuml.uml.UmlExpansionKind.STREAM"
            val back = evaluate(first)
            val nodes = back.elements.filterIsInstance<UmlActivityNode>()
            val region = nodes.single { it.name == "Lines" }
            val inner = nodes.single { it.expansionMode == UmlExpansionKind.STREAM }
            inner.parentNodeId shouldBe region.id
            nodes.single { it.name == "Check part" }.parentNodeId shouldBe inner.id
            region.expansionNodes.map { it.name } shouldBe listOf("lines", "done")
            back.elements.filterIsInstance<UmlActivityEdge>().count { it.sourcePinId != null || it.targetPinId != null } shouldBe 4
            UmlActivityScriptRenderer.render(model(back)) shouldBe first
        }

        test("the BPMN export notes that the expansion semantics are not mapped, and its script evaluates") {
            val bpmn = UmlActivityToBpmnMapper.mapModel(source())!!
            val notes =
                bpmn.processes.joinToString("\n") {
                    (it.metadata[UmlActivityToBpmnMapper.META_CONVERSION_NOTES] as? KumlMetaValue.Text)?.value.orEmpty()
                }
            notes shouldContain "expansion semantics (mode, expansion nodes) not mapped"
            val result =
                ScriptEvaluators.forMode(ScriptEvaluators.MODE_IN_PROCESS).evaluate(source = BpmnProcessScriptRenderer.render(bpmn))
            check(result is EvaluatedScript.Success) { "script failed: $result" }
        }
    })
