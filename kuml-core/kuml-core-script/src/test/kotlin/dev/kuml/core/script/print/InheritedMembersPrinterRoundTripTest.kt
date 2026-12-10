package dev.kuml.core.script.print

import dev.kuml.core.dsl.classDiagram
import dev.kuml.core.model.ClassDiagramConfig
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.script.EvaluatedScript
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.InProcessScriptEvaluator
import dev.kuml.core.script.interpreter.InterpreterScriptEvaluator
import dev.kuml.uml.dsl.classOf
import dev.kuml.uml.dsl.print.InterpreterUmlModelDslPrinter
import dev.kuml.uml.dsl.print.UmlModelDslPrinter
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0016: `showInheritedMembers` is printed by both printers only when on, and reads back to the same diagram. */
class InheritedMembersPrinterRoundTripTest :
    StringSpec({

        fun reparseCompiled(printed: String): KumlDiagram {
            val result = InProcessScriptEvaluator.evaluate(source = printed, fileName = "inherited.kuml.kts")
            require(result is EvaluatedScript.Success) { "re-parse failed: $result\n$printed" }
            return ((result as EvaluatedScript.Success).diagram as ExtractedDiagram.Uml).diagram
        }

        fun reparseInterpreted(printed: String): KumlDiagram {
            val result = InterpreterScriptEvaluator.evaluate(source = printed, fileName = "inherited.kuml.kts")
            require(result is EvaluatedScript.Success) { "re-parse failed: $result\n$printed" }
            return ((result as EvaluatedScript.Success).diagram as ExtractedDiagram.Uml).diagram
        }

        fun diagram(on: Boolean) =
            classDiagram(name = "D") {
                showInheritedMembers = on
                classOf(name = "Order")
            }

        "compiler printer: true is written and round-trips" {
            val original = diagram(on = true)
            (original.config as ClassDiagramConfig).showInheritedMembers shouldBe true
            val printed = UmlModelDslPrinter.print(original)
            printed shouldContain "showInheritedMembers = true"
            reparseCompiled(printed) shouldBe original
        }

        "compiler printer: false prints nothing and round-trips" {
            val original = diagram(on = false)
            val printed = UmlModelDslPrinter.print(original)
            printed shouldNotContain "showInheritedMembers"
            reparseCompiled(printed) shouldBe original
        }

        "interpreter printer: true is written and round-trips" {
            val original = diagram(on = true)
            val printed = InterpreterUmlModelDslPrinter.print(original)
            printed shouldContain "showInheritedMembers = true"
            reparseInterpreted(printed) shouldBe original
        }

        "interpreter printer: false prints nothing and round-trips" {
            val original = diagram(on = false)
            val printed = InterpreterUmlModelDslPrinter.print(original)
            printed shouldNotContain "showInheritedMembers"
            reparseInterpreted(printed) shouldBe original
        }

        "interpreter: an unknown diagram property lists showInheritedMembers among the supported ones" {
            val result =
                InterpreterScriptEvaluator.evaluate(
                    source = "classDiagram(name = \"X\") {\n    showNothing = true\n}\n",
                    fileName = "x.kuml.kts",
                )
            result.toString() shouldContain "showInheritedMembers"
        }
    })
