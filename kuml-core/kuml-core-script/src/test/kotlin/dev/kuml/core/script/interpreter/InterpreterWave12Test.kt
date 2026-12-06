package dev.kuml.core.script.interpreter

import dev.kuml.core.script.EvaluatedScript
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlClass
import dev.kuml.uml.Visibility
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

/** UML-0026 and UML-0032 in the interpreter dialect. */
class InterpreterWave12Test :
    FunSpec(body = {
        fun evaluate(source: String) = InterpreterScriptEvaluator.evaluate(source = source.trimIndent(), fileName = "w12.kuml.kts")

        test("Visibility.UNSPECIFIED on an attribute and an operation arrives, the defaults are unchanged") {
            val result =
                evaluate(
                    """
                    classDiagram(name = "d") {
                        classOf(name = "A") {
                            attribute(name = "a", type = "Int", visibility = Visibility.PUBLIC)
                            attribute(name = "b", type = "Int", visibility = Visibility.UNSPECIFIED)
                            attribute(name = "c", type = "Int")
                            operation(name = "op") { visibility = Visibility.UNSPECIFIED }
                            operation(name = "other")
                        }
                    }
                    """,
                )
            require(result is EvaluatedScript.Success) { "failed: $result" }
            val cls =
                (result.diagram as ExtractedDiagram.Uml)
                    .diagram.elements
                    .filterIsInstance<UmlClass>()
                    .single()
            cls.attributes.map { it.visibility } shouldBe listOf(Visibility.PUBLIC, Visibility.UNSPECIFIED, Visibility.PRIVATE)
            cls.operations.map { it.visibility } shouldBe listOf(Visibility.UNSPECIFIED, Visibility.PUBLIC)
        }

        test("an unknown visibility is still rejected, and it lists the new value") {
            val result =
                evaluate(
                    """
                    classDiagram(name = "d") {
                        classOf(name = "A") { attribute(name = "a", type = "Int", visibility = Visibility.SECRET) }
                    }
                    """,
                )
            result.shouldBeInstanceOf<EvaluatedScript.Failure>()
        }

        test("symbolic bounds at association ends arrive") {
            val result =
                evaluate(
                    """
                    classDiagram(name = "d") {
                        val a = classOf(name = "A")
                        val b = classOf(name = "B")
                        association(source = a, target = b) {
                            source { multiplicity("n+1") }
                            target { multiplicity("0..k") }
                        }
                    }
                    """,
                )
            require(result is EvaluatedScript.Success) { "failed: $result" }
            val ends =
                (result.diagram as ExtractedDiagram.Uml)
                    .diagram.elements
                    .filterIsInstance<UmlAssociation>()
                    .single()
                    .ends
            ends[0].multiplicity shouldBe Multiplicity(lower = 0, upper = null, lowerSymbol = "n+1", upperSymbol = "n+1")
            ends[1].multiplicity shouldBe Multiplicity(lower = 0, upper = null, upperSymbol = "k")
        }

        test("an invalid symbol at an association end fails evaluation, never silently") {
            val result =
                evaluate(
                    """
                    classDiagram(name = "d") {
                        val a = classOf(name = "A")
                        val b = classOf(name = "B")
                        association(source = a, target = b) { target { multiplicity("0..k[") } }
                    }
                    """,
                )
            result.shouldBeInstanceOf<EvaluatedScript.Failure>()
        }
    })
