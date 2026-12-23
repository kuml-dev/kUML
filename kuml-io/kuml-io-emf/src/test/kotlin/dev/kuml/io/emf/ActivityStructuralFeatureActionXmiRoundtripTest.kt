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
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.io.File

/** Wave D5: the four structural feature actions through the Eclipse UML2 XMI export and import. */
class ActivityStructuralFeatureActionXmiRoundtripTest :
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

        fun action(
            id: String,
            kind: UmlActivityNodeKind,
            cls: String,
            feature: String,
            pins: List<UmlPin>,
            replaceAll: Boolean = false,
            removeDuplicates: Boolean = false,
        ) = UmlActivityNode(
            id = id,
            name = id,
            kind = kind,
            ownerActivityId = "act",
            featuringClassifierName = cls,
            structuralFeatureName = feature,
            isReplaceAll = replaceAll,
            isRemoveDuplicates = removeDuplicates,
            pins = pins,
        )

        val order =
            UmlClass(
                id = "Order",
                name = "Order",
                attributes = listOf(UmlProperty(id = "Order.items", name = "items", type = UmlTypeRef(name = "Item"), isOrdered = true)),
            )

        test("the four actions round-trip with class, feature, flags and pins when the property is in the model") {
            val nodes =
                listOf(
                    action(
                        "r",
                        UmlActivityNodeKind.READ_STRUCTURAL_FEATURE,
                        "Order",
                        "items",
                        listOf(pin("r", "object", UmlPinDirection.IN), pin("r", "result", UmlPinDirection.OUT)),
                    ),
                    action(
                        "c",
                        UmlActivityNodeKind.CLEAR_STRUCTURAL_FEATURE,
                        "Order",
                        "items",
                        listOf(pin("c", "object", UmlPinDirection.IN), pin("c", "result", UmlPinDirection.OUT)),
                    ),
                    action(
                        "a",
                        UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE,
                        "Order",
                        "items",
                        listOf(
                            pin("a", "object", UmlPinDirection.IN),
                            pin("a", "value", UmlPinDirection.IN),
                            pin("a", "insertAt", UmlPinDirection.IN),
                        ),
                        replaceAll = true,
                    ),
                    action(
                        "m",
                        UmlActivityNodeKind.REMOVE_STRUCTURAL_FEATURE_VALUE,
                        "Order",
                        "items",
                        listOf(pin("m", "object", UmlPinDirection.IN), pin("m", "removeAt", UmlPinDirection.IN)),
                        removeDuplicates = true,
                    ),
                )
            val file = File.createTempFile("kuml-waved5-", ".xmi")
            file.deleteOnExit()
            val exporter = XmiExporter()
            exporter.export(model = modelOf(UmlActivity(id = "act", name = "Process"), order, *nodes.toTypedArray()), outputFile = file)
            val xmi = file.readText()
            for (t in listOf(
                "ReadStructuralFeatureAction",
                "ClearStructuralFeatureAction",
                "AddStructuralFeatureValueAction",
                "RemoveStructuralFeatureValueAction",
            )) {
                xmi shouldContain "uml:$t"
            }
            xmi shouldContain "structuralFeature="
            val back = (XmiImporter().import(file).root as KumlDiagram).elements.filterIsInstance<UmlActivityNode>()
            back.map { it.id to it.kind } shouldBe nodes.map { it.id to it.kind }
            back.map { it.featuringClassifierName to it.structuralFeatureName } shouldBe nodes.map { "Order" to "items" }
            back[2].isReplaceAll shouldBe true
            back[3].isRemoveDuplicates shouldBe true
            back.map { n -> n.pins.map { it.name to it.direction } } shouldBe nodes.map { n -> n.pins.map { it.name to it.direction } }
            exporter.warnings shouldBe emptyList()
        }

        test("a feature that is not in the model is exported without reference with a warning and imports as a plain action") {
            val file = File.createTempFile("kuml-waved5-", ".xmi")
            file.deleteOnExit()
            val exporter = XmiExporter()
            exporter.export(
                model =
                    modelOf(
                        UmlActivity(id = "act", name = "Process"),
                        action(
                            "r",
                            UmlActivityNodeKind.READ_STRUCTURAL_FEATURE,
                            "Ghost",
                            "x",
                            listOf(pin("r", "object", UmlPinDirection.IN)),
                        ),
                    ),
                outputFile = file,
            )
            exporter.warnings.any { it.contains("structuralFeature left out") } shouldBe true
            val back = (XmiImporter().import(file).root as KumlDiagram).elements.filterIsInstance<UmlActivityNode>().single()
            back.kind shouldBe UmlActivityNodeKind.ACTION
            back.structuralFeatureName shouldBe null
        }
    })
