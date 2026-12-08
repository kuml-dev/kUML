package dev.kuml.core.script.print

import dev.kuml.core.dsl.classDiagram
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.script.EvaluatedScript
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.InProcessScriptEvaluator
import dev.kuml.core.script.interpreter.InterpreterScriptEvaluator
import dev.kuml.uml.UmlDataType
import dev.kuml.uml.dsl.attribute
import dev.kuml.uml.dsl.classOf
import dev.kuml.uml.dsl.constraint
import dev.kuml.uml.dsl.dataType
import dev.kuml.uml.dsl.generalization
import dev.kuml.uml.dsl.operation
import dev.kuml.uml.dsl.print.InterpreterUmlModelDslPrinter
import dev.kuml.uml.dsl.print.UmlModelDslPrinter
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

/** UML-0047: both printers write `dataType(...)` and the output reads back to the same diagram. */
class DataTypePrinterRoundTripTest :
    StringSpec({

        fun reparseCompiled(printed: String): KumlDiagram {
            val result = InProcessScriptEvaluator.evaluate(source = printed, fileName = "datatype.kuml.kts")
            require(result is EvaluatedScript.Success) { "re-parse failed: $result\n$printed" }
            return ((result as EvaluatedScript.Success).diagram as ExtractedDiagram.Uml).diagram
        }

        fun reparseInterpreted(printed: String): KumlDiagram {
            val result = InterpreterScriptEvaluator.evaluate(source = printed, fileName = "datatype.kuml.kts")
            require(result is EvaluatedScript.Success) { "re-parse failed: $result\n$printed" }
            return ((result as EvaluatedScript.Success).diagram as ExtractedDiagram.Uml).diagram
        }

        "the compiler-dialect printer writes dataType and round-trips features, template parameters and flags" {
            val original =
                classDiagram(name = "D") {
                    val base = dataType(name = "Base") { attribute(name = "unit", type = "String") }
                    val money =
                        dataType(name = "Money") {
                            isAbstract = true
                            templateParameter(name = "T")
                            attribute(name = "amount", type = "Int")
                            operation(name = "plus")
                            constraint(name = "positive", body = "self.amount >= 0")
                        }
                    generalization(specific = money, general = base)
                }
            val printed = UmlModelDslPrinter.print(original)
            printed shouldContain "dataType(name = \"Money\", id = \"Money\")"
            reparseCompiled(printed) shouldBe original
        }

        "the interpreter-dialect printer writes dataType and round-trips attributes, operations and constraints" {
            val original =
                classDiagram(name = "D") {
                    val money =
                        dataType(name = "Money") {
                            attribute(name = "amount", type = "Int")
                            operation(name = "plus")
                            constraint(name = "positive", body = "self.amount >= 0")
                        }
                    val order = classOf(name = "Order")
                    generalization(specific = order, general = money)
                }
            val printed = InterpreterUmlModelDslPrinter.print(original)
            printed shouldContain "val money = dataType(name = \"Money\", id = \"Money\")"
            val reparsed = reparseInterpreted(printed)
            reparsed.elements.filterIsInstance<UmlDataType>() shouldBe original.elements.filterIsInstance<UmlDataType>()
        }

        "the interpreter builds a data type from a script and accepts it as an attribute type" {
            val diagram =
                reparseInterpreted(
                    """
                    classDiagram(name = "D") {
                        val money = dataType(name = "Money") { attribute(name = "amount", type = "Int") }
                        classOf(name = "Order") { attribute(name = "total", type = money) }
                    }
                    """.trimIndent(),
                )
            diagram.elements
                .filterIsInstance<UmlDataType>()
                .single()
                .attributes
                .single()
                .name shouldBe "amount"
        }

        "the interpreter rejects an unknown statement in a data type body" {
            val result =
                InterpreterScriptEvaluator.evaluate(
                    source =
                        """
                        classDiagram(name = "D") {
                            dataType(name = "Money") { literal("X") }
                        }
                        """.trimIndent(),
                    fileName = "bad.kuml.kts",
                )
            (result is EvaluatedScript.Success) shouldBe false
        }
    })
