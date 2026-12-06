package dev.kuml.core.script.interpreter

import dev.kuml.core.script.EvaluatedScript
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlClass
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** UML-0016 and UML-0018 in the interpreter dialect. */
class InterpreterWave9Test :
    FunSpec(body = {
        test("derived, redefined and a star at an association end arrive") {
            val source =
                """
                classDiagram(name = "d") {
                    val a = classOf(name = "A") {
                        attribute(name = "total", type = "Int", isDerived = true, redefinedProperty = "x")
                    }
                    val b = classOf(name = "B")
                    association(source = a, target = b) {
                        source { multiplicity("*") }
                        target { multiplicity("0..*") }
                    }
                }
                """.trimIndent()
            val result = InterpreterScriptEvaluator.evaluate(source = source, fileName = "w9.kuml.kts")
            require(result is EvaluatedScript.Success) { "failed: $result" }
            val elements = (result.diagram as ExtractedDiagram.Uml).diagram.elements
            val attribute =
                elements
                    .filterIsInstance<UmlClass>()
                    .first()
                    .attributes
                    .single()
            attribute.isDerived shouldBe true
            attribute.redefinedProperty shouldBe "x"
            val ends = elements.filterIsInstance<UmlAssociation>().single().ends
            ends.map { it.multiplicity.starShorthand } shouldBe listOf(true, false)
        }
    })
