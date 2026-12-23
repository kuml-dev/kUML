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
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** Wave D5: the structural feature actions in the activity script renderer (with a round trip) and in the BPMN mapper. */
class UmlStructuralFeatureActionTransformTest :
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
            type: String?,
        ) = UmlPin(id = "$node.$name", name = name, direction = dir, type = type)

        fun node(
            id: String,
            name: String,
            kind: UmlActivityNodeKind,
            pins: List<UmlPin>,
            replaceAll: Boolean = false,
            removeDuplicates: Boolean = false,
        ) = UmlActivityNode(
            id = id,
            name = name,
            kind = kind,
            pins = pins,
            featuringClassifierName = "Order",
            structuralFeatureName = "items",
            isReplaceAll = replaceAll,
            isRemoveDuplicates = removeDuplicates,
        )

        val obj = { id: String -> pin(id, "object", UmlPinDirection.IN, "Order") }
        val nodes =
            listOf(
                node("r", "", UmlActivityNodeKind.READ_STRUCTURAL_FEATURE, listOf(obj("r"), pin("r", "result", UmlPinDirection.OUT, null))),
                node(
                    "c",
                    "Wipe",
                    UmlActivityNodeKind.CLEAR_STRUCTURAL_FEATURE,
                    listOf(obj("c"), pin("c", "result", UmlPinDirection.OUT, "Order")),
                ),
                node(
                    "a",
                    "",
                    UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE,
                    listOf(
                        obj("a"),
                        pin("a", "value", UmlPinDirection.IN, null),
                        pin("a", "insertAt", UmlPinDirection.IN, "UnlimitedNatural"),
                    ),
                    replaceAll = true,
                ),
                node(
                    "m",
                    "",
                    UmlActivityNodeKind.REMOVE_STRUCTURAL_FEATURE_VALUE,
                    listOf(obj("m"), pin("m", "removeAt", UmlPinDirection.IN, "UnlimitedNatural")),
                    removeDuplicates = true,
                ),
            )

        test("the script calls the four builders and round-trips kind, feature, flags and pins") {
            val script = UmlActivityScriptRenderer.render(UmlActivityModel(name = "P", nodes = nodes, edges = emptyList()))
            script shouldContain "readStructuralFeature("
            script shouldContain "clearStructuralFeature("
            script shouldContain "addStructuralFeatureValue("
            script shouldContain "removeStructuralFeatureValue("
            script shouldContain "feature = \"Order::items\""
            val back = evaluate(script).elements.filterIsInstance<UmlActivityNode>()
            back.map { it.kind } shouldBe nodes.map { it.kind }
            back.map { it.featuringClassifierName to it.structuralFeatureName } shouldBe
                nodes.map { it.featuringClassifierName to it.structuralFeatureName }
            back.map { it.isReplaceAll to it.isRemoveDuplicates } shouldBe nodes.map { it.isReplaceAll to it.isRemoveDuplicates }
            back.map { n -> n.pins.map { Triple(it.name, it.direction, it.type) } } shouldBe
                nodes.map { n -> n.pins.map { Triple(it.name, it.direction, it.type) } }
        }

        test("a node without a usable feature is written as a plain action") {
            val broken = node("b", "Broken", UmlActivityNodeKind.READ_STRUCTURAL_FEATURE, emptyList()).copy(structuralFeatureName = "a::b")
            val script = UmlActivityScriptRenderer.render(UmlActivityModel(name = "P", nodes = listOf(broken), edges = emptyList()))
            script shouldNotContain "readStructuralFeature("
            script shouldContain "action(name = \"Broken\")"
        }

        test("BPMN: every structural feature action is a task, nothing crashes") {
            val diagram =
                KumlDiagram(
                    name = "D",
                    type = DiagramType.ACTIVITY,
                    elements = nodes + UmlActivityEdge(id = "e", sourceId = "r", targetId = "a"),
                )
            val process = UmlActivityToBpmnMapper.map(diagram)!!
            process.flowNodes.filterIsInstance<BpmnTask>().size shouldBe 4
            process.sequenceFlows.size shouldBe 1
        }
    })
