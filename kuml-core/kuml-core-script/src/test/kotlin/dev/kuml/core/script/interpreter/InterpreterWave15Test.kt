package dev.kuml.core.script.interpreter

import dev.kuml.core.script.EvaluatedScript
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.uml.UmlClass
import dev.kuml.uml.isUntyped
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** UML-0038: an attribute without `type` is accepted by the interpreter. */
class InterpreterWave15Test :
    FunSpec(body = {
        test("attribute without type is untyped, with and without defaultValue; a typed one stays typed") {
            val result =
                InterpreterScriptEvaluator.evaluate(
                    source =
                        """
                        classDiagram(name = "d") {
                            classOf(name = "A") {
                                attribute(name = "n")
                                attribute(name = "m", defaultValue = "5")
                                attribute(name = "t", type = "String")
                            }
                        }
                        """.trimIndent(),
                    fileName = "w15.kuml.kts",
                )
            require(result is EvaluatedScript.Success) { "failed: $result" }
            val cls =
                (result.diagram as ExtractedDiagram.Uml)
                    .diagram.elements
                    .filterIsInstance<UmlClass>()
                    .single()
            cls.attributes.map { a -> a.type.isUntyped } shouldBe listOf(true, true, false)
            cls.attributes[1].defaultValue shouldBe "5"
        }
    })
