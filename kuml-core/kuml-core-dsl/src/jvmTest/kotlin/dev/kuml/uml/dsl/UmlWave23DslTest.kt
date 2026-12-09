package dev.kuml.uml.dsl

import dev.kuml.core.dsl.classDiagram
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.UmlInterfaceRealization
import dev.kuml.uml.UmlRealization
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** UML conformance wave 23: DSL forms of the small findings. */
class UmlWave23DslTest :
    FunSpec(body = {
        test("UML-0046 realization(client, supplier) is a general realization, (implementing, iface) stays an interface realization") {
            val diagram =
                classDiagram(name = "R") {
                    val order = classOf(name = "Order")
                    val component = classOf(name = "OrderComponent")
                    val api = interfaceOf(name = "Api")
                    realization(client = order, supplier = component)
                    realization(implementing = order, iface = api)
                    realization(implementing = order, iface = api, id = "second")
                }
            val general = diagram.elements.filterIsInstance<UmlRealization>().single()
            general.id shouldBe "realize::Order..|>OrderComponent"
            general.clientId shouldBe "Order"
            val interfaceRealizations = diagram.elements.filterIsInstance<UmlInterfaceRealization>()
            interfaceRealizations.size shouldBe 2
        }

        test("UML-0046 client and supplier must differ") {
            shouldThrow<IllegalArgumentException> {
                classDiagram(name = "R") {
                    val a = classOf(name = "A")
                    realization(client = a, supplier = a)
                }
            }
        }

        test("UML-0053 association(ends = ...) takes three ends, the two-end form is unchanged") {
            val diagram =
                classDiagram(name = "N") {
                    val student = classOf(name = "Student")
                    val course = classOf(name = "Course")
                    val term = classOf(name = "Term")
                    association(
                        ends = listOf(associationEnd(type = student), associationEnd(type = course), associationEnd(type = term)),
                        name = "Enrolment",
                    )
                    association(source = student, target = course)
                }
            val associations = diagram.elements.filterIsInstance<dev.kuml.uml.UmlAssociation>()
            associations.map { it.ends.size } shouldBe listOf(3, 2)
            associations.first().ends.map { it.typeId } shouldBe listOf("Student", "Course", "Term")
        }

        test("UML-0053 an association needs two ends") {
            shouldThrow<IllegalArgumentException> {
                classDiagram(name = "N") {
                    val a = classOf(name = "A")
                    association(ends = listOf(associationEnd(type = a)))
                }
            }
        }

        test("UML-0053 naryAssociation builds three and four ends in call order") {
            val diagram =
                classDiagram(name = "N") {
                    val student = classOf(name = "Student")
                    val course = classOf(name = "Course")
                    val term = classOf(name = "Term")
                    val room = classOf(name = "Room")
                    naryAssociation(name = "Enrolment") {
                        end(type = student, role = "learner", multiplicity = Multiplicity(lower = 0, upper = null))
                        end(type = course)
                        end(typeId = term.id, navigable = false)
                    }
                    naryAssociation(name = "Booking", id = "booking") {
                        end(type = student)
                        end(type = course)
                        end(type = term)
                        end(type = room)
                    }
                }
            val associations = diagram.elements.filterIsInstance<dev.kuml.uml.UmlAssociation>()
            associations.map { it.ends.size } shouldBe listOf(3, 4)
            associations[1].id shouldBe "booking"
            val ends = associations[0].ends
            ends.map { it.typeId } shouldBe listOf("Student", "Course", "Term")
            ends[0].role shouldBe "learner"
            ends[0].multiplicityExplicit shouldBe true
            ends[1].multiplicityExplicit shouldBe false
            ends[2].navigable shouldBe false
        }

        test("UML-0053 naryAssociation takes the multiplicity as compact string") {
            val diagram =
                classDiagram(name = "N") {
                    val a = classOf(name = "A")
                    val b = classOf(name = "B")
                    naryAssociation(id = "x") {
                        end(type = a, multiplicity = "0..*")
                        end(typeId = b.id, multiplicity = "1")
                        end(typeId = "Z", role = "z")
                    }
                }
            val ends =
                diagram.elements
                    .filterIsInstance<dev.kuml.uml.UmlAssociation>()
                    .single()
                    .ends
            ends[0].multiplicity shouldBe parseMultiplicity("0..*")
            ends[1].multiplicityExplicit shouldBe true
            ends[2].multiplicityExplicit shouldBe false
        }

        test("UML-0053 naryAssociation with fewer than three ends names the binary form") {
            val ex =
                shouldThrow<IllegalArgumentException> {
                    classDiagram(name = "N") {
                        val a = classOf(name = "A")
                        val b = classOf(name = "B")
                        naryAssociation(name = "Pair") {
                            end(type = a)
                            end(type = b)
                        }
                    }
                }
            ex.message shouldBe "naryAssociation 'Pair' needs at least 3 ends; use association(...) for a binary association."
            val unnamed =
                shouldThrow<IllegalArgumentException> {
                    classDiagram(name = "N") { naryAssociation { } }
                }
            unnamed.message shouldBe
                "naryAssociation '<unnamed>' needs at least 3 ends; use association(...) for a binary association."
        }

        test("UML-0042 templateParameter(constrainedBy) stores IDs, draws the names and keeps allowSubstitutable") {
            val diagram =
                classDiagram(name = "T") {
                    val shape = classOf(name = "Shape")
                    val named = classOf(name = "Named")
                    classOf(name = "Box") {
                        templateParameter(name = "T", constrainedBy = listOf(shape, named), allowSubstitutable = false)
                        templateParameter(name = "U")
                    }
                }
            val box = diagram.elements.filterIsInstance<dev.kuml.uml.UmlClass>().first { it.name == "Box" }
            val t = box.templateParameters[0]
            t.constrainingClassifierIds shouldBe listOf("Shape", "Named")
            t.constrainingType shouldBe "Shape, Named"
            t.allowSubstitutable shouldBe false
            box.templateParameters[1].allowSubstitutable shouldBe true
        }

        test("UML-0044 redefines references classifiers, operations and properties by ID and keeps the drawn names") {
            val diagram =
                classDiagram(name = "R") {
                    val base =
                        classOf(name = "Base") {
                            attribute(name = "x", type = "Int")
                            operation(name = "run")
                        }
                    classOf(name = "Sub") {
                        redefinedClassifiers = listOf(base)
                        attribute(name = "x", type = "Int") { redefines = base.attributes.single() }
                        operation(name = "run") { redefinesOperations = base.operations }
                    }
                }
            val sub = diagram.elements.filterIsInstance<dev.kuml.uml.UmlClass>().first { it.name == "Sub" }
            sub.redefinedClassifierIds shouldBe listOf("Base")
            sub.attributes.single().redefinedPropertyId shouldBe "Base::x"
            sub.attributes.single().redefinedProperty shouldBe "x"
            sub.operations.single().redefinedOperationIds shouldBe listOf("Base::run()")
            sub.operations.single().redefinedOperations shouldBe listOf("run")
        }
    })
