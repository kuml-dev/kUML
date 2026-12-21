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
import dev.kuml.uml.UmlExceptionHandler
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.io.File

/** Wave D1: data store nodes and exception handlers through the Eclipse UML2 XMI export and import. */
class ActivityDataStoreHandlerXmiRoundtripTest :
    FunSpec(body = {
        beforeSpec { EmfBootstrap.init() }

        fun modelOf(vararg elements: KumlElement) =
            KumlModel(
                root = KumlDiagram(id = "d", name = "d", type = DiagramType.ACTIVITY, elements = elements.toList()),
                language = ModelingLanguage.UML,
                level = ModelLevel.PIM,
                name = "m",
            )

        fun roundTrip(model: KumlModel): Triple<String, List<KumlElement>, List<String>> {
            val file = File.createTempFile("kuml-waved1-", ".xmi")
            file.deleteOnExit()
            val exporter = XmiExporter()
            exporter.export(model = model, outputFile = file)
            val back = XmiImporter().import(file).root as KumlDiagram
            return Triple(file.readText(), back.elements, exporter.warnings)
        }

        val nodes =
            arrayOf(
                UmlActivityNode(id = "p", name = "Pay", kind = UmlActivityNodeKind.ACTION),
                UmlActivityNode(
                    id = "b",
                    name = "Refund",
                    kind = UmlActivityNodeKind.ACTION,
                    pins = listOf(UmlPin(id = "b.err", name = "err", direction = UmlPinDirection.IN)),
                ),
                UmlActivityNode(id = "d", name = "Orders", kind = UmlActivityNodeKind.DATA_STORE),
            )

        test("a data store stays a data store and is no longer read as a plain object node") {
            val (xmi, back, warnings) = roundTrip(modelOf(UmlActivity(id = "act", name = "Process"), *nodes))
            xmi shouldContain "uml:DataStoreNode"
            back.filterIsInstance<UmlActivityNode>().single { it.id.endsWith("Orders") || it.name == "Orders" }.kind shouldBe
                UmlActivityNodeKind.DATA_STORE
            warnings shouldBe emptyList()
        }

        test("an exception handler round-trips with body, input pin and exception types") {
            val activity =
                UmlActivity(
                    id = "act",
                    name = "Process",
                    exceptionHandlers =
                        listOf(
                            UmlExceptionHandler(
                                id = "h",
                                protectedNodeId = "p",
                                handlerBodyId = "b",
                                exceptionInputPinId = "b.err",
                                exceptionTypes = listOf("PaymentError", "Timeout"),
                            ),
                        ),
                )
            val (xmi, back, warnings) = roundTrip(modelOf(activity, *nodes))
            xmi shouldContain "<handler "
            val handler =
                back
                    .filterIsInstance<UmlActivity>()
                    .single()
                    .exceptionHandlers
                    .single()
            handler.exceptionTypes shouldBe listOf("PaymentError", "Timeout")
            val byId = back.filterIsInstance<UmlActivityNode>().associateBy { it.id }
            byId[handler.protectedNodeId]?.name shouldBe "Pay"
            byId[handler.handlerBodyId]?.name shouldBe "Refund"
            handler.exceptionInputPinId shouldBe
                byId
                    .getValue(handler.handlerBodyId)
                    .pins
                    .single()
                    .id
            warnings shouldBe emptyList()
        }

        test("a handler with an unknown pin is left out with a warning") {
            val activity =
                UmlActivity(
                    id = "act",
                    name = "Process",
                    exceptionHandlers =
                        listOf(
                            UmlExceptionHandler(
                                id = "h",
                                protectedNodeId = "p",
                                handlerBodyId = "b",
                                exceptionInputPinId = "nope",
                                exceptionTypes = listOf("X"),
                            ),
                        ),
                )
            val (_, back, warnings) = roundTrip(modelOf(activity, *nodes))
            back.filterIsInstance<UmlActivity>().single().exceptionHandlers shouldBe emptyList()
            (warnings.any { it.contains("Exception handler") }) shouldBe true
        }
    })
