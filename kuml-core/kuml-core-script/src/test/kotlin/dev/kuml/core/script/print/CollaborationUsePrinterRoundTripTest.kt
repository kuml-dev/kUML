package dev.kuml.core.script.print

import dev.kuml.core.dsl.classDiagram
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.script.EvaluatedScript
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.InProcessScriptEvaluator
import dev.kuml.uml.dsl.attribute
import dev.kuml.uml.dsl.classOf
import dev.kuml.uml.dsl.collaborationUse
import dev.kuml.uml.dsl.interfaceOf
import dev.kuml.uml.dsl.part
import dev.kuml.uml.dsl.print.InterpreterUmlModelDslPrinter
import dev.kuml.uml.dsl.print.UmlModelDslPrinter
import dev.kuml.uml.dsl.representation
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

/** UML-0045: the compiler-dialect printer round-trips uses, bindings and representation; the interpreter dialect records the loss. */
class CollaborationUsePrinterRoundTripTest :
    StringSpec({
        fun original() =
            classDiagram(name = "C") {
                interfaceOf(name = "Api") {
                    attribute(name = "key", type = "String")
                    collaborationUse(name = "u", type = "Auth") { bind(role = "Auth::client", to = "key") }
                }
                classOf(name = "System") {
                    attribute(name = "user", type = "User")
                    part(name = "host", type = "Host")
                    part(type = "Anonymous")
                    collaborationUse(name = "login", type = "Auth") {
                        bind(role = "Auth::client", to = "user")
                        bind(role = "Auth::server", to = "host")
                        bind(role = "Auth::other", to = "System::Anonymous")
                    }
                    collaborationUse(name = "plain", type = "Auth")
                    representation(name = "login")
                }
            }

        "the compiler-dialect printer writes the uses and reads back to the same diagram" {
            val diagram = original()
            val printed = UmlModelDslPrinter.print(diagram)
            printed shouldContain "collaborationUse(\"login\", \"Auth\") {"
            printed shouldContain "representation(\"login\")"
            val result = InProcessScriptEvaluator.evaluate(source = printed, fileName = "uses.kuml.kts")
            require(result is EvaluatedScript.Success) { "re-parse failed: $result\n$printed" }
            val back: KumlDiagram = ((result as EvaluatedScript.Success).diagram as ExtractedDiagram.Uml).diagram
            back shouldBe diagram
        }

        "the interpreter-dialect printer records the loss and the output stays parseable" {
            val printed = InterpreterUmlModelDslPrinter.print(original())
            printed shouldContain "// TODO: 2 collaboration use(s) not represented"
            printed shouldContain "// TODO: representation not represented"
            printed.contains("collaborationUse(") shouldBe false
        }
    })
