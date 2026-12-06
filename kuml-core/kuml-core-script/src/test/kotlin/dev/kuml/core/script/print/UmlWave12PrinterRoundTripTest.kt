package dev.kuml.core.script.print

import dev.kuml.core.dsl.classDiagram
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.script.EvaluatedScript
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.InProcessScriptEvaluator
import dev.kuml.core.script.interpreter.InterpreterScriptEvaluator
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.UmlClass
import dev.kuml.uml.Visibility
import dev.kuml.uml.dsl.association
import dev.kuml.uml.dsl.attribute
import dev.kuml.uml.dsl.classOf
import dev.kuml.uml.dsl.operation
import dev.kuml.uml.dsl.part
import dev.kuml.uml.dsl.print.InterpreterUmlModelDslPrinter
import dev.kuml.uml.dsl.print.UmlModelDslPrinter
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** UML-0026 and UML-0032: model, DSL, model for both printers. */
class UmlWave12PrinterRoundTripTest :
    FunSpec(body = {
        fun unwrap(result: EvaluatedScript): KumlDiagram {
            require(result is EvaluatedScript.Success) { "re-parse failed: $result" }
            val extracted = result.diagram
            require(extracted is ExtractedDiagram.Uml) { "expected a UML diagram, got: $extracted" }
            return extracted.diagram
        }

        test("compiler printer: symbols, star shorthand, parts and visibility round trip") {
            val original =
                classDiagram(name = "D") {
                    classOf(name = "Bag") {
                        attribute(name = "a", type = "Int", visibility = Visibility.UNSPECIFIED, multiplicity = "0..k")
                        attribute(name = "b", type = "Int", multiplicity = "n+1")
                        attribute(name = "c", type = "Int", multiplicity = "k..*")
                        attribute(name = "d", type = "Int", multiplicity = "k..m")
                        attribute(name = "e", type = "Int", multiplicity = "k")
                        attribute(name = "f", type = "Int", multiplicity = "*")
                        attribute(name = "g", type = "Int", multiplicity = "a\"b\$c")
                        part(name = "items", type = "Item", multiplicity = "0..k")
                        operation(name = "op") { visibility = Visibility.UNSPECIFIED }
                    }
                }
            val back = unwrap(InProcessScriptEvaluator.evaluate(source = UmlModelDslPrinter.print(original), fileName = "w12.kuml.kts"))
            back shouldBe original
            val cls = back.elements.filterIsInstance<UmlClass>().single()
            cls.attributes
                .first { it.name == "f" }
                .multiplicity.starShorthand shouldBe true
            cls.attributes.first { it.name == "g" }.multiplicity shouldBe
                Multiplicity(lower = 0, upper = null, lowerSymbol = "a\"b\$c", upperSymbol = "a\"b\$c")
        }

        test("interpreter printer: association symbols and visibility round trip") {
            val original =
                classDiagram(name = "D") {
                    val a =
                        classOf(name = "A") {
                            attribute(name = "x", type = "Int", visibility = Visibility.UNSPECIFIED)
                            operation(name = "op") { visibility = Visibility.UNSPECIFIED }
                        }
                    val b = classOf(name = "B")
                    association(source = a, target = b) {
                        source { multiplicity("n+1") }
                        target { multiplicity("0..k") }
                    }
                }
            val printed = InterpreterUmlModelDslPrinter.print(original)
            unwrap(InterpreterScriptEvaluator.evaluate(source = printed, fileName = "w12.kuml.kts")) shouldBe original
        }
    })
