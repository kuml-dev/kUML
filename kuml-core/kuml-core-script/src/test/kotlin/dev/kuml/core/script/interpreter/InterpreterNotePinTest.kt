package dev.kuml.core.script.interpreter

import dev.kuml.core.model.note.NotePlacement
import dev.kuml.core.model.note.pin
import dev.kuml.core.script.EvaluatedScript
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.uml.UmlComment
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

class InterpreterNotePinTest :
    StringSpec({
        fun script(arg: String): String =
            """
            classDiagram(name = "X") {
                val a = classOf(name = "A")
                comment(text = "t", firstAnchor = a, $arg)
            }
            """.trimIndent()

        fun eval(arg: String): EvaluatedScript = InterpreterScriptEvaluator.evaluate(source = script(arg), fileName = "t.kuml.kts")

        "pin is read" {
            val ok = eval("pin = pin(side = NotePlacement.BELOW, gap = 48, shift = -120)") as EvaluatedScript.Success
            val diagram = (ok.diagram as ExtractedDiagram.Uml).diagram
            diagram.elements
                .filterIsInstance<UmlComment>()
                .single()
                .pin shouldBe
                pin(side = NotePlacement.BELOW, gap = 48, shift = -120)
        }

        "bad pin forms fail with a line number" {
            listOf(
                "pin = pin(side = Foo.BELOW)",
                "pin = pin(side = NotePlacement.NEAR)",
                "pin = 5",
                "pin = pin(side = NotePlacement.BELOW, bogus = 1)",
                "pin = pin(side = NotePlacement.BELOW, gap = 99999)",
                "pin = pin(side = NotePlacement.BELOW, gap = 9999999999999)",
                "pin = pin(gap = 3)",
                "placement = NotePlacement.ABOVE, pin = pin(side = NotePlacement.BELOW)",
            ).forEach { arg ->
                val failure = eval(arg) as EvaluatedScript.Failure
                failure.toString() shouldContain "3"
            }
        }
    })
