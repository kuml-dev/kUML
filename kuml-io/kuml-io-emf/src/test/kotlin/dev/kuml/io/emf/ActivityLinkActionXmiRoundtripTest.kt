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
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlLinkEndData
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.io.File

/** Wave D6: the four association actions through the Eclipse UML2 XMI export and import. */
class ActivityLinkActionXmiRoundtripTest :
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

        val order = UmlClass(id = "Order", name = "Order")
        val customer = UmlClass(id = "Customer", name = "Customer")
        val shop = UmlClass(id = "Shop", name = "Shop")
        val places =
            UmlAssociation(
                id = "Places",
                name = "Places",
                ends =
                    listOf(
                        UmlAssociationEnd(typeId = "Order", role = "order"),
                        UmlAssociationEnd(typeId = "Customer", role = "customer"),
                    ),
            )
        val trade =
            UmlAssociation(
                id = "Trade",
                name = "Trade",
                ends =
                    listOf(
                        UmlAssociationEnd(typeId = "Order", role = "order"),
                        UmlAssociationEnd(typeId = "Customer", role = "customer"),
                        UmlAssociationEnd(typeId = "Shop", role = "shop"),
                    ),
            )

        fun create(
            id: String,
            association: String,
            ends: List<String>,
        ) = UmlActivityNode(
            id = id,
            name = id,
            kind = UmlActivityNodeKind.CREATE_LINK,
            ownerActivityId = "act",
            associationName = association,
            pins = ends.map { pin(id, it, UmlPinDirection.IN) } + pin(id, "${ends[0]}.insertAt", UmlPinDirection.IN),
            linkEnds =
                ends.mapIndexed { i, e ->
                    UmlLinkEndData(
                        endName = e,
                        valuePinId = "$id.$e",
                        positionPinId =
                            if (i ==
                                0
                            ) {
                                "$id.$e.insertAt"
                            } else {
                                null
                            },
                        isReplaceAll = i == 1,
                    )
                },
        )

        val destroy =
            UmlActivityNode(
                id = "d",
                name = "d",
                kind = UmlActivityNodeKind.DESTROY_LINK,
                ownerActivityId = "act",
                associationName = "Places",
                pins = listOf(pin("d", "customer", UmlPinDirection.IN), pin("d", "customer.destroyAt", UmlPinDirection.IN)),
                linkEnds =
                    listOf(
                        UmlLinkEndData(
                            endName = "customer",
                            valuePinId = "d.customer",
                            positionPinId = "d.customer.destroyAt",
                            isDestroyDuplicates = true,
                        ),
                    ),
            )
        val read =
            UmlActivityNode(
                id = "r",
                name = "r",
                kind = UmlActivityNodeKind.READ_LINK,
                ownerActivityId = "act",
                associationName = "Places",
                pins = listOf(pin("r", "order", UmlPinDirection.IN), pin("r", "result", UmlPinDirection.OUT)),
                linkEnds = listOf(UmlLinkEndData(endName = "order", valuePinId = "r.order"), UmlLinkEndData(endName = "customer")),
            )
        val clear =
            UmlActivityNode(
                id = "x",
                name = "x",
                kind = UmlActivityNodeKind.CLEAR_ASSOCIATION,
                ownerActivityId = "act",
                associationName = "Places",
                pins = listOf(pin("x", "object", UmlPinDirection.IN)),
            )

        test("the four actions round-trip with association, ends, flags and pins when the association is in the model") {
            val nodes = listOf(create("c", "Places", listOf("order", "customer")), destroy, read, clear)
            val file = File.createTempFile("kuml-waved6-", ".xmi")
            file.deleteOnExit()
            val exporter = XmiExporter()
            exporter.export(
                model = modelOf(UmlActivity(id = "act", name = "Process"), order, customer, places, *nodes.toTypedArray()),
                outputFile = file,
            )
            val xmi = file.readText()
            for (t in listOf("CreateLinkAction", "DestroyLinkAction", "ReadLinkAction", "ClearAssociationAction")) {
                xmi shouldContain
                    "uml:$t"
            }
            xmi shouldContain "LinkEndCreationData"
            val back = (XmiImporter().import(file).root as KumlDiagram).elements.filterIsInstance<UmlActivityNode>()
            back.map { it.id to it.kind } shouldBe nodes.map { it.id to it.kind }
            back.map { it.associationName } shouldBe nodes.map { "Places" }

            fun shape(n: UmlActivityNode) =
                n.linkEnds.map {
                    listOf(
                        it.endName,
                        it.valuePinId != null,
                        it.positionPinId != null,
                        it.isReplaceAll,
                        it.isDestroyDuplicates,
                    )
                }

            back.map(::shape) shouldBe nodes.map(::shape)
            back.map { n -> n.pins.map { it.name to it.direction } } shouldBe nodes.map { n -> n.pins.map { it.name to it.direction } }
            back[0].linkEnds.mapNotNull { it.valuePinId }.all { id -> back[0].pins.any { it.id == id } } shouldBe true
            exporter.warnings shouldBe emptyList()
        }

        test("an association of three ends round-trips with its three end data") {
            val tri = create("t", "Trade", listOf("order", "customer", "shop"))
            val file = File.createTempFile("kuml-waved6-", ".xmi")
            file.deleteOnExit()
            val exporter = XmiExporter()
            exporter.export(
                model = modelOf(UmlActivity(id = "act", name = "Process"), order, customer, shop, trade, tri),
                outputFile = file,
            )
            val back = (XmiImporter().import(file).root as KumlDiagram).elements.filterIsInstance<UmlActivityNode>().single()
            back.associationName shouldBe "Trade"
            back.linkEnds.map { it.endName } shouldBe listOf("order", "customer", "shop")
            back.linkEnds.map { it.isReplaceAll } shouldBe listOf(false, true, false)
            exporter.warnings shouldBe emptyList()
        }

        test("an association that is not in the model is exported without end data, with warnings, and imports without a name") {
            val file = File.createTempFile("kuml-waved6-", ".xmi")
            file.deleteOnExit()
            val exporter = XmiExporter()
            exporter.export(
                model =
                    modelOf(
                        UmlActivity(id = "act", name = "Process"),
                        create("c", "Ghost", listOf("a", "b")),
                        clear.copy(associationName = "Ghost"),
                    ),
                outputFile = file,
            )
            exporter.warnings.any { it.contains("link end data left out") } shouldBe true
            exporter.warnings.any { it.contains("association left out") } shouldBe true
            val back = (XmiImporter().import(file).root as KumlDiagram).elements.filterIsInstance<UmlActivityNode>()
            back.map { it.kind } shouldBe listOf(UmlActivityNodeKind.CREATE_LINK, UmlActivityNodeKind.CLEAR_ASSOCIATION)
            back.map { it.associationName } shouldBe listOf(null, null)
            back[0].linkEnds shouldBe emptyList()
        }
    })
