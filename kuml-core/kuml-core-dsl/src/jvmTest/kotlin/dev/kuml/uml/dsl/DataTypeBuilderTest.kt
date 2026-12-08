package dev.kuml.uml.dsl

import dev.kuml.core.dsl.classDiagram
import dev.kuml.uml.UmlDataType
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlPackage
import dev.kuml.uml.Visibility
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe

/** UML-0047: the `dataType` block of the class diagram. */
class DataTypeBuilderTest :
    FunSpec(body = {
        test("dataType builds a UmlDataType with the name as id and public visibility") {
            val diagram = classDiagram(name = "D") { dataType(name = "Money") }
            val dataType = diagram.elements.filterIsInstance<UmlDataType>().single()
            dataType.name shouldBe "Money"
            dataType.id shouldBe "Money"
            dataType.visibility shouldBe Visibility.PUBLIC
        }

        test("attributes, operations, template parameters, constraints and flags are collected") {
            val diagram =
                classDiagram(name = "D") {
                    dataType(name = "Box") {
                        isAbstract = true
                        isLeaf = true
                        stereotypes += "value"
                        templateParameter(name = "T")
                        attribute(name = "amount", type = "Int")
                        operation(name = "plus")
                        constraint(name = "positive", body = "self.amount >= 0")
                    }
                }
            val dataType = diagram.elements.filterIsInstance<UmlDataType>().single()
            dataType.isAbstract shouldBe true
            dataType.isLeaf shouldBe true
            dataType.stereotypes shouldBe listOf("value")
            dataType.templateParameters.map { it.name } shouldBe listOf("T")
            dataType.attributes.map { it.id } shouldBe listOf("Box::amount")
            dataType.operations.map { it.id } shouldBe listOf("Box::plus()")
            dataType.constraints.map { it.name } shouldBe listOf("positive")
        }

        test("an explicit id wins and a clashing id is disambiguated") {
            val diagram =
                classDiagram(name = "D") {
                    dataType(name = "A", id = "custom")
                    dataType(name = "A", id = "custom")
                }
            diagram.elements
                .filterIsInstance<UmlDataType>()
                .map { it.id }
                .distinct() shouldHaveSize 2
        }

        test("extends between data types creates a generalization") {
            val diagram =
                classDiagram(name = "D") {
                    val base = dataType(name = "Base")
                    dataType(name = "Derived") { extends(general = base) }
                }
            val generalizations = diagram.elements.filterIsInstance<UmlGeneralization>()
            generalizations shouldHaveSize 1
            generalizations[0].specificId shouldBe "Derived"
            generalizations[0].generalId shouldBe "Base"
        }

        test("a data type cannot implement an interface") {
            shouldThrow<IllegalArgumentException> {
                classDiagram(name = "D") {
                    val api = interfaceOf(name = "Api")
                    dataType(name = "Money") { implements(iface = api) }
                }
            }
        }

        test("a data type inside a package belongs to that package") {
            val diagram =
                classDiagram(name = "D") {
                    packageOf(name = "domain") { dataType(name = "Money") }
                }
            val pkg = diagram.elements.filterIsInstance<UmlPackage>().single()
            pkg.members.filterIsInstance<UmlDataType>().map { it.name } shouldBe listOf("Money")
        }

        test("an attribute may name a data type handle as its type") {
            val diagram =
                classDiagram(name = "D") {
                    val money = dataType(name = "Money")
                    classOf(name = "Order") { attribute(name = "total", type = money) }
                }
            diagram.elements
                .filterIsInstance<dev.kuml.uml.UmlClass>()
                .single()
                .attributes
                .single()
                .type.name shouldBe "Money"
        }
    })
