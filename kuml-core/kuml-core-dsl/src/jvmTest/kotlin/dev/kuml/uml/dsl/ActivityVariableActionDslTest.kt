package dev.kuml.uml.dsl

import dev.kuml.core.dsl.activityDiagram
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.constraint.ActivityParameterChecks
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** Wave D4: the variable builders of an activity scope and the pins they create. */
class ActivityVariableActionDslTest :
    FunSpec({
        test("variable declares the variable with id, type, multiplicity and flags; the default multiplicity is not stored") {
            val d =
                activityDiagram(name = "Vars") {
                    activity(name = "A") {
                        variable(name = "total", type = "Integer")
                        variable(name = "items", type = "Item", multiplicity = "0..*", ordered = true, unique = false)
                    }
                }
            val a = d.elements.filterIsInstance<UmlActivity>().single()
            a.variables.map { it.id } shouldBe listOf("${a.id}.var.total", "${a.id}.var.items")
            a.variables[0].multiplicity shouldBe null
            a.variables[0].isOrdered shouldBe false
            a.variables[0].isUnique shouldBe true
            a.variables[1].multiplicity shouldBe "0..*"
            a.variables[1].isOrdered shouldBe true
            a.variables[1].isUnique shouldBe false
        }

        test("read variable has the output pin result with the variable type and multiplicity") {
            val d =
                activityDiagram(name = "Read") {
                    activity(name = "A") {
                        val items = variable(name = "items", type = "Item", multiplicity = "0..*")
                        readVariable(variable = items)
                        readVariable(variable = items, name = "Fetch")
                    }
                }
            val nodes = d.elements.filterIsInstance<UmlActivityNode>()
            nodes.map { it.kind }.distinct() shouldBe listOf(UmlActivityNodeKind.READ_VARIABLE)
            nodes.map { it.id }.toSet().size shouldBe 2
            nodes[0].variableId shouldBe "${d.elements.filterIsInstance<UmlActivity>().single().id}.var.items"
            val pin = nodes[0].pins.single()
            pin.id shouldBe "${nodes[0].id}.result"
            pin.direction shouldBe UmlPinDirection.OUT
            pin.type shouldBe "Item"
            pin.multiplicity shouldBe "0..*"
            nodes[1].name shouldBe "Fetch"
        }

        test("add variable value creates value, and insertAt only on request; replaceAll sets the flag") {
            val d =
                activityDiagram(name = "Add") {
                    activity(name = "A") {
                        val items = variable(name = "items", type = "Item", ordered = true, multiplicity = "*")
                        addVariableValue(variable = items, insertAt = true)
                        addVariableValue(variable = items, replaceAll = true)
                        // an ordered variable without insertAt and replaceAll is accepted by the builder, validation reports it
                        addVariableValue(variable = items)
                    }
                }
            val nodes = d.elements.filterIsInstance<UmlActivityNode>()
            nodes[0].pins.map { it.name to it.type } shouldBe listOf("value" to "Item", "insertAt" to "UnlimitedNatural")
            nodes[0].pins.all { it.direction == UmlPinDirection.IN } shouldBe true
            nodes[1].isReplaceAll shouldBe true
            nodes[1].pins.map { it.name } shouldBe listOf("value")
            nodes[2].pins.map { it.name } shouldBe listOf("value")
            ActivityParameterChecks
                .check(d.elements)
                .filter { it.isError }
                .map { it.code } shouldBe listOf("KUML-UML-E076")
        }

        test("remove variable value picks removeAt only for an ordered, non-unique variable without removeDuplicates") {
            val d =
                activityDiagram(name = "Remove") {
                    activity(name = "A") {
                        val list = variable(name = "list", type = "Item", ordered = true, unique = false, multiplicity = "*")
                        val set = variable(name = "set", type = "Item", multiplicity = "*")
                        val sorted = variable(name = "sorted", type = "Item", ordered = true, unique = true, multiplicity = "*")
                        removeVariableValue(variable = list)
                        removeVariableValue(variable = list, removeDuplicates = true)
                        removeVariableValue(variable = set)
                        removeVariableValue(variable = sorted)
                    }
                }
            val nodes = d.elements.filterIsInstance<UmlActivityNode>()
            nodes.map { n -> n.pins.single().name } shouldBe listOf("removeAt", "value", "value", "value")
            nodes[0].pins.single().type shouldBe "UnlimitedNatural"
            nodes[1].isRemoveDuplicates shouldBe true
            ActivityParameterChecks.check(d.elements).filter { it.isError } shouldBe emptyList()
        }

        test("clear variable has no pins") {
            val d =
                activityDiagram(name = "Clear") {
                    activity(name = "A") { clearVariable(variable = variable(name = "x")) }
                }
            val n = d.elements.filterIsInstance<UmlActivityNode>().single()
            n.kind shouldBe UmlActivityNodeKind.CLEAR_VARIABLE
            n.pins shouldBe emptyList()
        }

        test("invalid input throws with a clear message") {
            shouldThrow<IllegalArgumentException> {
                activityDiagram(name = "Bad") { activity(name = "A") { variable(name = "x", multiplicity = "1..2..3") } }
            }
            shouldThrow<IllegalArgumentException> {
                activityDiagram(name = "Bad") { activity(name = "A") { variable(name = " ") } }
            }
            shouldThrow<IllegalArgumentException> {
                activityDiagram(name = "Bad") {
                    activity(name = "A") {
                        variable(name = "x")
                        variable(name = "x")
                    }
                }
            }.message!!.contains("already declared") shouldBe true
            shouldThrow<IllegalStateException> {
                activityDiagram(name = "Bad") {
                    activity(name = "A") { repeat(UmlActivity.MAX_VARIABLES + 1) { variable(name = "v$it") } }
                }
            }
        }

        test("variables of nested activities are separate") {
            val d =
                activityDiagram(name = "Nested") {
                    activity(name = "Outer") {
                        variable(name = "x")
                        activity(name = "Inner") { variable(name = "x") }
                    }
                }
            d.elements.filterIsInstance<UmlActivity>().map { it.variables.size } shouldBe listOf(1, 1)
        }
    })
