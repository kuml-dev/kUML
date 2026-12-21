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
import java.io.File

/** Wave D3: the six simple actions through the Eclipse UML2 XMI export and import. */
class ActivitySimpleActionXmiRoundtripTest :
    FunSpec(body = {
        beforeSpec { EmfBootstrap.init() }

        fun modelOf(vararg elements: KumlElement) =
            KumlModel(
                root = KumlDiagram(id = "d", name = "d", type = DiagramType.ACTIVITY, elements = elements.toList()),
                language = ModelingLanguage.UML,
                level = ModelLevel.PIM,
                name = "m",
            )

        fun pin(
            node: String,
            name: String,
            dir: UmlPinDirection,
        ) = UmlPin(id = "$node.$name", name = name, direction = dir)

        test("the six simple actions round-trip with kind, payload, flags and pins") {
            val nodes =
                listOf(
                    UmlActivityNode(
                        id = "c",
                        name = "c",
                        kind = UmlActivityNodeKind.CREATE_OBJECT,
                        classifierName = "Order",
                        pins = listOf(pin("c", "result", UmlPinDirection.OUT)),
                    ),
                    UmlActivityNode(
                        id = "d",
                        name = "d",
                        kind = UmlActivityNodeKind.DESTROY_OBJECT,
                        isDestroyLinks = true,
                        isDestroyOwnedObjects = true,
                        pins = listOf(pin("d", "target", UmlPinDirection.IN)),
                    ),
                    UmlActivityNode(
                        id = "r",
                        name = "r",
                        kind = UmlActivityNodeKind.READ_SELF,
                        pins = listOf(pin("r", "result", UmlPinDirection.OUT)),
                    ),
                    UmlActivityNode(
                        id = "v",
                        name = "v",
                        kind = UmlActivityNodeKind.VALUE_SPECIFICATION,
                        valueText = "42",
                        pins = listOf(pin("v", "result", UmlPinDirection.OUT)),
                    ),
                    UmlActivityNode(
                        id = "x",
                        name = "x",
                        kind = UmlActivityNodeKind.RAISE_EXCEPTION,
                        pins = listOf(pin("x", "exception", UmlPinDirection.IN)),
                    ),
                    UmlActivityNode(
                        id = "b",
                        name = "b",
                        kind = UmlActivityNodeKind.BROADCAST_SIGNAL,
                        signalName = "Stop",
                        pins = listOf(pin("b", "reason", UmlPinDirection.IN)),
                    ),
                )
            val file = File.createTempFile("kuml-waved3-", ".xmi")
            file.deleteOnExit()
            val exporter = XmiExporter()
            exporter.export(model = modelOf(UmlActivity(id = "act", name = "Process"), *nodes.toTypedArray()), outputFile = file)
            val xmi = file.readText()
            for (t in listOf(
                "CreateObjectAction",
                "DestroyObjectAction",
                "ReadSelfAction",
                "ValueSpecificationAction",
                "RaiseExceptionAction",
                "BroadcastSignalAction",
            )) {
                xmi shouldContain "uml:$t"
            }
            val back = (XmiImporter().import(file).root as KumlDiagram).elements.filterIsInstance<UmlActivityNode>()
            back.map { it.id to it.kind } shouldBe nodes.map { it.id to it.kind }
            back[0].classifierName shouldBe "Order"
            back[1].isDestroyLinks shouldBe true
            back[1].isDestroyOwnedObjects shouldBe true
            back[3].valueText shouldBe "42"
            back[5].signalName shouldBe "Stop"
            back.map { n -> n.pins.map { it.name to it.direction } } shouldBe
                nodes.map { n -> n.pins.map { it.name to it.direction } }
            exporter.warnings shouldBe emptyList()
        }
    })
