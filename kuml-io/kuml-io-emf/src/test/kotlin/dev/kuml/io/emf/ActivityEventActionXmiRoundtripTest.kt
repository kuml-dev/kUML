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
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.io.File

/** UML conformance wave 79: send signal and accept event actions through the Eclipse UML2 XMI export and import. */
class ActivityEventActionXmiRoundtripTest :
    FunSpec(body = {
        beforeSpec { EmfBootstrap.init() }

        fun modelOf(vararg elements: KumlElement) =
            KumlModel(
                root = KumlDiagram(id = "d", name = "d", type = DiagramType.ACTIVITY, elements = elements.toList()),
                language = ModelingLanguage.UML,
                level = ModelLevel.PIM,
                name = "m",
            )

        fun roundTrip(model: KumlModel): Triple<String, List<UmlActivityNode>, List<String>> {
            val file = File.createTempFile("kuml-wave79-", ".xmi")
            file.deleteOnExit()
            val exporter = XmiExporter()
            exporter.export(model = model, outputFile = file)
            val back = XmiImporter().import(file).root as KumlDiagram
            return Triple(file.readText(), back.elements.filterIsInstance<UmlActivityNode>(), exporter.warnings)
        }

        fun importText(text: String): List<UmlActivityNode> {
            val file = File.createTempFile("kuml-wave79-in-", ".xmi")
            file.deleteOnExit()
            file.writeText(text)
            return (XmiImporter().import(file).root as KumlDiagram).elements.filterIsInstance<UmlActivityNode>()
        }

        val activity = UmlActivity(id = "act", name = "Process")

        test("the three event actions round-trip with kind, signal and time expression") {
            val nodes =
                listOf(
                    UmlActivityNode(id = "s", name = "Notify", kind = UmlActivityNodeKind.SEND_SIGNAL, signalName = "Order"),
                    UmlActivityNode(id = "a", name = "", kind = UmlActivityNodeKind.ACCEPT_EVENT, signalName = "Order"),
                    UmlActivityNode(id = "w", name = "Wait", kind = UmlActivityNodeKind.ACCEPT_TIME_EVENT, timeExpression = "after 5 min"),
                )
            val (xmi, back, warnings) = roundTrip(modelOf(activity, *nodes.toTypedArray()))
            xmi shouldContain "uml:SendSignalAction"
            xmi shouldContain "uml:AcceptEventAction"
            xmi shouldContain "uml:SignalEvent"
            xmi shouldContain "uml:TimeEvent"
            // One signal for both actions.
            Regex("uml:Signal\"").findAll(xmi).count() shouldBe 1
            back.map { Triple(it.id, it.kind, it.signalName ?: it.timeExpression) } shouldBe
                listOf(
                    Triple("s", UmlActivityNodeKind.SEND_SIGNAL, "Order"),
                    Triple("a", UmlActivityNodeKind.ACCEPT_EVENT, "Order"),
                    Triple("w", UmlActivityNodeKind.ACCEPT_TIME_EVENT, "after 5 min"),
                )
            warnings shouldBe emptyList()
        }

        test("a model without event actions writes no signal or event") {
            val (xmi, _, _) = roundTrip(modelOf(activity, UmlActivityNode(id = "n", name = "n", kind = UmlActivityNodeKind.ACTION)))
            xmi.contains("uml:Signal") shouldBe false
            xmi.contains("Event\"") shouldBe false
        }

        test("a missing signal is warned on export; on import the node falls back to an action") {
            val (_, back, warnings) =
                roundTrip(modelOf(activity, UmlActivityNode(id = "s", name = "s", kind = UmlActivityNodeKind.SEND_SIGNAL)))
            warnings.any { it.contains("names no signal") } shouldBe true
            back.single().kind shouldBe UmlActivityNodeKind.ACTION
        }

        test("import: an accept call action and an accept event action with a change event stay actions") {
            val head =
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
                    "<uml:Model xmi:version=\"2.0\" xmlns:xmi=\"http://www.omg.org/XMI\" " +
                    "xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" " +
                    "xmlns:uml=\"http://www.eclipse.org/uml2/5.0.0/UML\" xmi:id=\"m\" name=\"m\">"
            val back =
                importText(
                    head +
                        "<packagedElement xsi:type=\"uml:ChangeEvent\" xmi:id=\"ce\" name=\"Change\"/>" +
                        "<packagedElement xsi:type=\"uml:Activity\" xmi:id=\"act\" name=\"A\">" +
                        "<ownedNode xsi:type=\"uml:AcceptCallAction\" xmi:id=\"c\" name=\"Call\"/>" +
                        "<ownedNode xsi:type=\"uml:AcceptEventAction\" xmi:id=\"x\" name=\"Changed\">" +
                        "<trigger xmi:id=\"t\" event=\"ce\"/></ownedNode>" +
                        "</packagedElement></uml:Model>",
                )
            back.map { it.kind } shouldBe listOf(UmlActivityNodeKind.ACTION, UmlActivityNodeKind.ACTION)
        }
    })
