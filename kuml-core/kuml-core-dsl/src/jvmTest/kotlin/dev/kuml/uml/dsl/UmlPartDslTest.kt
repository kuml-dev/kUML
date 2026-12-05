package dev.kuml.uml.dsl

import dev.kuml.core.dsl.classDiagram
import dev.kuml.core.dsl.compositeStructureDiagram
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.UmlClass
import dev.kuml.uml.dsl.print.InterpreterUmlModelDslPrinter
import dev.kuml.uml.dsl.print.UmlModelDslPrinter
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0009: the `part(...)` builder and its printers. */
class UmlPartDslTest :
    FunSpec(body = {
        fun diagram() =
            compositeStructureDiagram(name = "Greenhouse") {
                val pumpClass = classOf(name = "Pump")
                classOf(name = "Greenhouse") {
                    attribute(name = "controller", type = "String")
                    part(name = "sensor", type = "Hygrometer", multiplicity = Multiplicity(lower = 2, upper = 2))
                    part(type = pumpClass)
                    part(type = pumpClass)
                    part(name = "controller", type = "Controller")
                    part(name = "x", type = "Valve", id = "custom")
                }
            }

        fun greenhouse() =
            diagram()
                .elements
                .filterIsInstance<UmlClass>()
                .first { it.name == "Greenhouse" }

        test("ids, anonymous parts, disambiguation, explicit id and type reference") {
            val parts = greenhouse().parts
            parts[0].id shouldBe "Greenhouse::sensor"
            parts[1].id shouldBe "Greenhouse::Pump"
            parts[1].name shouldBe ""
            parts[1].type.referencedId shouldBe "Pump"
            (parts[2].id == parts[1].id) shouldBe false
            (parts[3].id == "Greenhouse::controller") shouldBe false
            parts[4].id shouldBe "custom"
        }

        test("parts work in a class diagram") {
            classDiagram(name = "d") { classOf(name = "A") { part(name = "b", type = "B") } }
                .elements
                .filterIsInstance<UmlClass>()
                .single()
                .parts
                .single()
                .id shouldBe "A::b"
        }

        test("the compiler printer emits part calls") {
            val printed = UmlModelDslPrinter.print(diagram())
            printed shouldContain
                "part(name = \"sensor\", type = \"Hygrometer\", multiplicity = parseMultiplicity(\"2\"), id = \"Greenhouse::sensor\")"
            printed shouldContain "part(type = typeRef(\"Pump\", referencedId = \"Pump\"), id = \"Greenhouse::Pump\")"
        }

        test("the interpreter printer records the parts it cannot express") {
            val printed = InterpreterUmlModelDslPrinter.print(diagram())
            printed shouldContain "// TODO: 5 part(s) not represented"
            printed shouldNotContain "part(name"
        }
    })
