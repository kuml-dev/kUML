package dev.kuml.transform.bpmnuml

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlMetaValue
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** Wave D8: value pins and action input pins in the BPMN mapper (not mapped, owned actions are no tasks) and the script renderer. */
class UmlValuePinTransformTest :
    FunSpec({
        fun pin(
            node: String,
            name: String,
            value: String? = null,
            from: String? = null,
            dir: UmlPinDirection = UmlPinDirection.IN,
        ) = UmlPin(id = "$node.$name", name = name, direction = dir, valueText = value, fromActionId = from)

        fun action(
            id: String,
            vararg pins: UmlPin,
        ) = UmlActivityNode(id = id, name = id, kind = UmlActivityNodeKind.ACTION, pins = pins.toList(), ownerActivityId = "act")

        fun elements(vararg e: KumlElement): List<KumlElement> = listOf<KumlElement>(UmlActivity(id = "act", name = "Act")) + e

        test("the BPMN mapper makes no task of an owned action and notes the unmapped pins") {
            val d =
                KumlDiagram(
                    name = "D",
                    type = DiagramType.ACTIVITY,
                    elements =
                        elements(
                            action("w", pin("w", "k", value = "1"), pin("w", "in", from = "c")),
                            action("c", pin("c", "out", dir = UmlPinDirection.OUT)),
                        ),
                )
            val model = UmlActivityToBpmnMapper.mapModel(d)!!
            model.processes
                .single()
                .flowNodes.size shouldBe 1
            val notes =
                (model.processes.single().metadata[UmlActivityToBpmnMapper.META_CONVERSION_NOTES] as? KumlMetaValue.Text)?.value.orEmpty()
            notes shouldContain "Value pins and action input pins of 'w' are not mapped"
        }

        test("the script renderer writes valuePin and a nested actionInputPin, hostile text is escaped, no duplicate node") {
            val hostile = "a\"\$x\\\nb"
            val model =
                UmlActivityModel(
                    name = "P",
                    nodes =
                        listOf(
                            action("w", pin("w", "k", value = hostile), pin("w", "in", from = "c")),
                            action("c", pin("c", "p", value = "2"), pin("c", "out", dir = UmlPinDirection.OUT)),
                        ),
                    edges = emptyList(),
                    activities = listOf(UmlActivity(id = "act", name = "Act")),
                )
            val script = UmlActivityScriptRenderer.render(model)
            script shouldContain "valuePin(name = \"k\", value = \"a\\\"\\\$x\\\\\\nb\")"
            script shouldContain "actionInputPin(name = \"in\") {"
            script shouldContain "valuePin(name = \"p\", value = \"2\")"
            script shouldNotContain "w_2"
            Regex("""action\(name = "c"\)""").findAll(script).count() shouldBe 1
        }

        test("a cycle of owned actions in the script renderer terminates") {
            val model =
                UmlActivityModel(
                    name = "P",
                    nodes = listOf(action("a", pin("a", "i", from = "b")), action("b", pin("b", "i", from = "a"))),
                    edges = emptyList(),
                    activities = listOf(UmlActivity(id = "act", name = "Act")),
                )
            UmlActivityScriptRenderer.render(model).length shouldBe UmlActivityScriptRenderer.render(model).length
        }
    })
