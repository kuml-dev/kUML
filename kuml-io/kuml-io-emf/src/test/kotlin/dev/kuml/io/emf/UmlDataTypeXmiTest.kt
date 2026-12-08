package dev.kuml.io.emf

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlDataType
import dev.kuml.uml.UmlEnumeration
import dev.kuml.uml.UmlEnumerationLiteral
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTemplateParameter
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File

/** UML-0047: a data type is written as ``uml:DataType` and read back as a data type, never as an enumeration or primitive type. */
class UmlDataTypeXmiTest :
    FunSpec(body = {
        beforeSpec { EmfBootstrap.init() }

        fun modelOf(vararg elements: KumlElement) =
            KumlModel(
                root = KumlDiagram(id = "d", name = "d", type = DiagramType.CLASS, elements = elements.toList()),
                language = ModelingLanguage.UML,
                level = ModelLevel.PIM,
                name = "m",
            )

        fun roundTrip(model: KumlModel): Pair<String, List<KumlElement>> {
            val file = File.createTempFile("kuml-datatype-", ".xmi")
            file.deleteOnExit()
            XmiExporter().export(model = model, outputFile = file)
            return file.readText() to (XmiImporter().import(file).root as KumlDiagram).elements
        }

        val money =
            UmlDataType(
                id = "Money",
                name = "Money",
                attributes = listOf(UmlProperty(id = "Money.amount", name = "amount", type = UmlTypeRef(name = "Integer"))),
                operations = listOf(UmlOperation(id = "Money.plus()", name = "plus")),
                templateParameters = listOf(UmlTemplateParameter(name = "T")),
            )

        test("a data type is exported as uml:DataType and imported again with its features and template parameters") {
            val (xml, back) = roundTrip(modelOf(money))
            xml shouldContain "xsi:type=\"uml:DataType\""
            xml shouldNotContain "xsi:type=\"uml:Class\" xmi:id=\"Money\""
            val dataType = back.filterIsInstance<UmlDataType>().single()
            dataType.name shouldBe "Money"
            dataType.attributes.map { it.name } shouldBe listOf("amount")
            dataType.operations.map { it.name } shouldBe listOf("plus")
            dataType.templateParameters.map { it.name } shouldBe listOf("T")
            back.filterIsInstance<UmlClass>() shouldHaveSize 0
            // The primitive type `Integer` of the attribute is a UML2 DataType too; it is not imported as one.
            back.filterIsInstance<UmlDataType>().map { it.name } shouldBe listOf("Money")
        }

        test("flags survive the round trip") {
            val (_, back) = roundTrip(modelOf(UmlDataType(id = "D", name = "D", isAbstract = true, isLeaf = true)))
            val dataType = back.filterIsInstance<UmlDataType>().single()
            dataType.isAbstract shouldBe true
            dataType.isLeaf shouldBe true
        }

        test("a generalization between data types survives the round trip") {
            val (_, back) =
                roundTrip(
                    modelOf(
                        UmlDataType(id = "Base", name = "Base"),
                        UmlDataType(id = "Derived", name = "Derived"),
                        UmlGeneralization(id = "g", specificId = "Derived", generalId = "Base"),
                    ),
                )
            val generalization = back.filterIsInstance<UmlGeneralization>().single()
            generalization.specificId shouldBe "Derived"
            generalization.generalId shouldBe "Base"
        }

        test("an enumeration stays an enumeration and is not imported as a data type") {
            val (xml, back) =
                roundTrip(
                    modelOf(
                        money,
                        UmlEnumeration(
                            id = "Color",
                            name = "Color",
                            literals = listOf(UmlEnumerationLiteral(id = "Color_RED", name = "RED")),
                        ),
                    ),
                )
            xml shouldContain "xsi:type=\"uml:Enumeration\""
            back.filterIsInstance<UmlEnumeration>().map { it.name } shouldBe listOf("Color")
            back.filterIsInstance<UmlDataType>().map { it.name } shouldBe listOf("Money")
        }

        test("an attribute typed by a data type refers to the data type and a class sees it as a plain type") {
            val owner =
                UmlClass(
                    id = "Order",
                    name = "Order",
                    attributes = listOf(UmlProperty(id = "Order.total", name = "total", type = UmlTypeRef(name = "Money"))),
                )
            val (_, back) = roundTrip(modelOf(money, owner))
            back.filterIsInstance<UmlDataType>() shouldHaveSize 1
            back
                .filterIsInstance<UmlClass>()
                .single()
                .attributes
                .single()
                .type.name shouldBe "Money"
        }

        test("a model with only data types is a class diagram") {
            val file = File.createTempFile("kuml-datatype-", ".xmi")
            file.deleteOnExit()
            XmiExporter().export(model = modelOf(money), outputFile = file)
            (XmiImporter().import(file).root as KumlDiagram).type shouldBe DiagramType.CLASS
        }
    })
