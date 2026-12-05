package dev.kuml.io.emf

import dev.kuml.codegen.java.JavaCodeGenerator
import dev.kuml.codegen.kotlin.KotlinCodeGenerator
import dev.kuml.core.model.KumlDiagram
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlClass
import dev.kuml.uml.Visibility
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.eclipse.uml2.uml.Association
import org.eclipse.uml2.uml.Property
import org.eclipse.uml2.uml.Type
import org.eclipse.uml2.uml.UMLFactory
import org.eclipse.uml2.uml.UMLPackage
import org.eclipse.uml2.uml.VisibilityKind
import java.io.File
import kotlin.io.path.createTempDirectory
import org.eclipse.uml2.uml.Class as EmfClass
import org.eclipse.uml2.uml.Model as EmfModel

/** Foreign-XMI shape: a class owns the property that is one end of a binary association. */
class ImportedAssociationEndTest :
    FunSpec({
        beforeSpec { EmfBootstrap.init() }

        fun emfModel() = UMLFactory.eINSTANCE.createModel().also { it.name = "M" }

        fun EmfModel.ownedEnd(
            owner: EmfClass,
            name: String,
            type: Type,
        ): Property {
            val association = createOwnedType("${owner.name}_$name", UMLPackage.eINSTANCE.association) as Association
            val property = owner.createOwnedAttribute(name, type)
            property.upper = -1
            property.lower = 0
            property.association = association
            association.createOwnedEnd(owner.name.lowercase(), owner)
            return property
        }

        fun import(model: EmfModel) = EmfToUmlConverter().convert(model).root as KumlDiagram

        fun KumlDiagram.classNamed(name: String) = elements.filterIsInstance<UmlClass>().single { it.name == name }

        fun generated(diagram: KumlDiagram): Pair<String, String> {
            val dir = createTempDirectory("kuml-import-generate").toFile()
            try {
                KotlinCodeGenerator().generate(diagram = diagram, outputDir = File(dir, "kt"), options = emptyMap())
                JavaCodeGenerator().generate(diagram = diagram, outputDir = File(dir, "java"), options = emptyMap())
                return File(dir, "kt/Order.kt").readText() to File(dir, "java/Order.java").readText()
            } finally {
                dir.deleteRecursively()
            }
        }

        test("a plain owned end is not duplicated as attribute but is still generated as a field") {
            val model = emfModel()
            val order = model.createOwnedClass("Order", false)
            model.ownedEnd(order, "items", model.createOwnedClass("Item", false))

            val diagram = import(model)
            diagram.classNamed("Order").attributes.shouldBeEmpty()
            val (kotlin, java) = generated(diagram)
            kotlin shouldContain "items: List<Item>"
            java shouldContain "List<Item> items;"
        }

        test("an owned end with details an association end cannot hold stays an attribute, once") {
            val model = emfModel()
            val order = model.createOwnedClass("Order", false)
            val end = model.ownedEnd(order, "items", model.createOwnedClass("Item", false))
            end.visibility = VisibilityKind.PRIVATE_LITERAL
            end.setIsReadOnly(true)

            val diagram = import(model)
            val attribute = diagram.classNamed("Order").attributes.single()
            attribute.visibility shouldBe Visibility.PRIVATE
            attribute.isReadOnly shouldBe true
            diagram.elements
                .filterIsInstance<UmlAssociation>()
                .single()
                .ends
                .map { it.ownedByClassifier } shouldBe listOf(true, false)
            val (kotlin, java) = generated(diagram)
            kotlin.split("items:").size shouldBe 2
            java.split("List<Item> items;").size shouldBe 2

            val exported = UmlToEmfConverter().convert(EmfToUmlConverter().convert(model))
            val exportedOrder = exported.ownedTypes.filterIsInstance<EmfClass>().single { it.name == "Order" }
            val property = exportedOrder.ownedAttributes.single()
            property.visibility shouldBe VisibilityKind.PRIVATE_LITERAL
            property.association.memberEnds.size shouldBe 2
            (property.type is EmfClass) shouldBe true
        }

        test("an owned end typed by a type that is not imported stays an attribute") {
            val model = emfModel()
            val order = model.createOwnedClass("Order", false)
            model.ownedEnd(order, "price", model.createOwnedPrimitiveType("Money"))
            model.ownedEnd(order, "tax", model.createOwnedType("Tax", UMLPackage.eINSTANCE.dataType) as Type)

            val attributes = import(model).classNamed("Order").attributes
            attributes.map { it.name to it.type.name } shouldBe listOf("price" to "Money", "tax" to "Tax")
        }
    })
