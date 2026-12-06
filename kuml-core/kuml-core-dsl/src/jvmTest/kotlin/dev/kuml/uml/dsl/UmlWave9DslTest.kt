package dev.kuml.uml.dsl

import dev.kuml.core.dsl.classDiagram
import dev.kuml.core.dsl.componentDiagram
import dev.kuml.core.dsl.objectDiagram
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlSubstitution
import dev.kuml.uml.dsl.print.InterpreterUmlModelDslPrinter
import dev.kuml.uml.dsl.print.UmlModelDslPrinter
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

/** UML-0016, UML-0017, UML-0018: DSL and printers. */
class UmlWave9DslTest :
    FunSpec(body = {
        val hostile = "a<b>&\"}"

        fun diagram() =
            classDiagram(name = "Wave9") {
                val a =
                    classOf(name = "A") {
                        attribute(name = "total", type = "Int", isDerived = true, redefinedProperty = "  x  ")
                        attribute(name = "other", type = "Int") {
                            isDerived = true
                            redefinedProperty = hostile
                            stereotypes += "s"
                        }
                        attribute(name = "many", type = "Int", multiplicity = parseMultiplicity("*"))
                    }
                val b = classOf(name = "B")
                substitution(client = a, supplier = b)
            }

        test("star and range are told apart by notation only") {
            parseMultiplicity("*").starShorthand shouldBe true
            parseMultiplicity("0..*").starShorthand shouldBe false
            parseMultiplicity("*") shouldBe Multiplicity(lower = 0, upper = null)
        }

        test("attributes carry the flags, the redefinition is trimmed") {
            val attributes =
                diagram()
                    .elements
                    .filterIsInstance<UmlClass>()
                    .first()
                    .attributes
            attributes[0].isDerived shouldBe true
            attributes[0].redefinedProperty shouldBe "x"
            attributes[1].redefinedProperty shouldBe hostile
        }

        test("a blank redefinition is rejected in every form") {
            shouldThrow<IllegalArgumentException> {
                classDiagram(name = "d") { classOf(name = "A") { attribute(name = "a", type = "Int", redefinedProperty = " ") } }
            }
            shouldThrow<IllegalArgumentException> {
                classDiagram(name = "d") { classOf(name = "A") { attribute(name = "a", type = "Int") { redefinedProperty = "" } } }
            }
            shouldThrow<IllegalArgumentException> {
                componentDiagram(name = "d") { component(name = "C") { attribute(name = "a", type = "Int", redefinedProperty = " ") } }
            }
        }

        test("substitution has a derived ID, rejects itself and object diagrams") {
            val substitution = diagram().elements.filterIsInstance<UmlSubstitution>().single()
            substitution.id shouldBe "subst::A..>B"
            shouldThrow<IllegalArgumentException> { classDiagram(name = "d") { substitution(clientId = "A", supplierId = "A") } }
            shouldThrow<IllegalArgumentException> { objectDiagram(name = "o") { substitution(clientId = "A", supplierId = "B") } }
        }

        test("the compiler printer emits flags, star and substitution") {
            val printed = UmlModelDslPrinter.print(diagram())
            printed shouldContain "isDerived = true, redefinedProperty = \"x\""
            printed shouldContain "    redefinedProperty = \"a<b>&\\\"}\""
            printed shouldContain "parseMultiplicity(\"*\")"
            printed shouldContain "substitution(clientId = \"A\", supplierId = \"B\", id = \"subst::A..>B\")"
        }

        test("the interpreter printer records the substitution it cannot express") {
            InterpreterUmlModelDslPrinter.print(diagram()) shouldContain "// TODO: 1 substitution(s) not represented"
        }
    })
