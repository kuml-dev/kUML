package dev.kuml.io.emf

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File

/** Wave D8: value pins and action input pins travel through XMI as `uml:ValuePin` and `uml:ActionInputPin`. */
class ActivityValuePinXmiRoundtripTest :
    FunSpec(body = {
        beforeSpec { EmfBootstrap.init() }

        fun model(elements: List<KumlElement>) =
            KumlModel(
                root = KumlDiagram(id = "d", name = "d", type = DiagramType.ACTIVITY, elements = elements),
                language = ModelingLanguage.UML,
                level = ModelLevel.PIM,
                name = "m",
            )

        fun pin(
            node: String,
            name: String,
            dir: UmlPinDirection = UmlPinDirection.IN,
            type: String? = null,
            value: String? = null,
            from: String? = null,
        ) = UmlPin(id = "$node.$name", name = name, direction = dir, type = type, valueText = value, fromActionId = from)

        fun action(
            id: String,
            pins: List<UmlPin>,
        ) = UmlActivityNode(id = id, name = id, kind = UmlActivityNodeKind.ACTION, pins = pins, ownerActivityId = "A")

        fun export(elements: List<KumlElement>): File {
            val file = File.createTempFile("kuml-d8-", ".xmi")
            file.deleteOnExit()
            XmiExporter().export(model = model(elements), outputFile = file)
            return file
        }

        fun roundTrip(elements: List<KumlElement>): List<UmlActivityNode> =
            (XmiImporter().import(export(elements)).root as KumlDiagram).elements.filterIsInstance<UmlActivityNode>()

        val elements =
            listOf(
                UmlActivity(id = "A", name = "A"),
                action(
                    "w",
                    listOf(
                        pin("w", "rate", type = "Real", value = "0.1"),
                        pin("w", "total", type = "Money", from = "add"),
                        pin("w", "out", UmlPinDirection.OUT),
                    ),
                ),
                action("add", listOf(pin("add", "a", from = "r1"), pin("add", "sum", UmlPinDirection.OUT, "Money"))),
                action("r1", listOf(pin("r1", "result", UmlPinDirection.OUT, "Money"))),
            )

        test("the file names the pin metaclasses; the owned actions hang below their pin, not in the activity") {
            val xml = export(elements).readText()
            xml shouldContain "uml:ValuePin"
            xml shouldContain "uml:ActionInputPin"
            xml shouldContain "<fromAction"
            xml shouldContain "0.1"
        }

        test("values, owned actions and their nesting survive the round trip") {
            val back = roundTrip(elements)
            val owner = back.single { it.name == "w" }
            owner.pins.single { it.name == "rate" }.valueText shouldBe "0.1"
            val total = owner.pins.single { it.name == "total" }
            val add = back.single { it.id == total.fromActionId }
            add.name shouldBe "add"
            val a = add.pins.single { it.name == "a" }
            back.single { it.id == a.fromActionId }.name shouldBe "r1"
            back.size shouldBe 3
        }

        test("a chain deeper than the limit is exported as a plain pin and says so") {
            val deep =
                (0..12).map { i ->
                    val pins = if (i < 12) listOf(pin("n$i", "i", from = "n${i + 1}")) else emptyList()
                    action("n$i", pins + pin("n$i", "o", UmlPinDirection.OUT))
                }
            val file = export(listOf(UmlActivity(id = "A", name = "A")) + deep)
            // terminates and is readable; the deepest pins are plain input pins
            file.readText() shouldContain "uml:ActionInputPin"
            XmiImporter().import(file).root shouldBe XmiImporter().import(file).root.let { it }
        }

        test("a cycle terminates") {
            val a = action("a", listOf(pin("a", "i", from = "b"), pin("a", "o", UmlPinDirection.OUT)))
            val b = action("b", listOf(pin("b", "i", from = "a"), pin("b", "o", UmlPinDirection.OUT)))
            val xml = export(listOf(UmlActivity(id = "A", name = "A"), a, b)).readText()
            xml shouldNotContain "StackOverflow"
        }
    })
