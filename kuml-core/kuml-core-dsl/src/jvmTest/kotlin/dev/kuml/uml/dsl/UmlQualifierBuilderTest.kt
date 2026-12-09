package dev.kuml.uml.dsl

import dev.kuml.core.model.KumlDiagram
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationClass
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe

/** UML-0051: the `qualifier(name, type)` call of an association end. */
class UmlQualifierBuilderTest :
    FunSpec({
        test("string and classifier types, order kept, deterministic ids") {
            val model =
                umlModel(name = "M") {
                    val bank = classOf(name = "Bank", id = "bank")
                    association(sourceId = "bank", targetId = "person", id = "e") {
                        target {
                            qualifier(name = "accountNumber", type = "Int")
                            qualifier(name = "bank", type = bank)
                        }
                    }
                }
            val end =
                (model.root as KumlDiagram)
                    .elements
                    .filterIsInstance<UmlAssociation>()
                    .single()
                    .ends[1]
            end.qualifiers.map { it.name } shouldBe listOf("accountNumber", "bank")
            end.qualifiers.map { it.id } shouldBe listOf("e-e1-q-accountNumber", "e-e1-q-bank")
            end.qualifiers[0].type shouldBe UmlTypeRef(name = "Int")
            end.qualifiers[1].type shouldBe UmlTypeRef(name = "Bank", referencedId = "bank")
        }

        test("without qualifier the end has none, source qualifiers belong to end 0") {
            val model =
                umlModel(name = "M") {
                    association(sourceId = "a", targetId = "b") { source { qualifier(name = "k", type = "Int") } }
                }
            val ends =
                (model.root as KumlDiagram)
                    .elements
                    .filterIsInstance<UmlAssociation>()
                    .single()
                    .ends
            ends[0].qualifiers.map { it.name } shouldBe listOf("k")
            ends[1].qualifiers.shouldBeEmpty()
        }

        test("association classes carry qualifiers too") {
            val model =
                umlModel(name = "M") {
                    val a = classOf(name = "A")
                    val b = classOf(name = "B")
                    associationClass(name = "L", source = a, target = b) { target { qualifier(name = "k", type = "Int") } }
                }
            (model.root as KumlDiagram)
                .elements
                .filterIsInstance<UmlAssociationClass>()
                .single()
                .ends[1]
                .qualifiers
                .map { it.name } shouldBe listOf("k")
        }
    })
