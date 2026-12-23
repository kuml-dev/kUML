package dev.kuml.core.script

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import java.io.File
import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.script.experimental.api.valueOrNull

/** ADR-0019 wave 1d-2: a `ui(...)` model is extracted as [ExtractedDiagram.Ui]. */
class DiagramExtractorUiTest :
    FunSpec({

        val input = File("ui.kuml.kts")

        fun extract(code: String): ExtractedDiagram {
            val value = KumlScriptHost.eval(code = code, fileName = "ui.kuml.kts").valueOrNull()!!.returnValue
            return DiagramExtractor.extractAny(returnValue = value, input = input)
        }

        val ui =
            """
            ui(name = "Shop", lang = "en") {
                screen(title = "Home") {
                    region(kind = RegionKind.Content) {
                        action(label = "Buy", intent = ActionIntent.Primary)
                    }
                }
            }
            """.trimIndent()

        test("a ui model as the last expression is extracted") {
            val extracted = extract(ui).shouldBeInstanceOf<ExtractedDiagram.Ui>()
            extracted.model.name shouldBe "Shop"
            extracted.model.screens
                .single()
                .title shouldBe "Home"
        }

        test("a ui model bound to a val is extracted") {
            val extracted = extract("val m = $ui\nval unrelated = 1").shouldBeInstanceOf<ExtractedDiagram.Ui>()
            extracted.model.lang shouldBe "en"
        }

        test("a UML diagram wins over a ui model bound in the same script") {
            val extracted =
                extract(
                    """
                    val u = $ui
                    val d = classDiagram(name = "A") { classOf(name = "X") }
                    """.trimIndent(),
                )
            extracted.shouldBeInstanceOf<ExtractedDiagram.Uml>()
        }

        test("a UiBuildException in the script becomes an evaluation error, not a diagram") {
            val result =
                KumlScriptHost.eval(
                    code =
                        """
                        ui(name = "Bad", lang = "en") {
                            screen(title = "Home") { region(kind = RegionKind.Content) { action(label = "Go", id = "Bad Id!") } }
                        }
                        """.trimIndent(),
                    fileName = "ui.kuml.kts",
                )
            val value = (result as ResultWithDiagnostics.Success).value.returnValue
            val e = shouldThrow<ScriptEvaluationException> { DiagramExtractor.extractAny(returnValue = value, input = input) }
            e.message!! shouldContain "UI-ID-005"
        }

        test("a script without any diagram names the ui form in its error") {
            val value = KumlScriptHost.eval(code = "val x = 1\n", fileName = "ui.kuml.kts").valueOrNull()!!.returnValue
            val e = shouldThrow<ScriptEvaluationException> { DiagramExtractor.extractAny(returnValue = value, input = input) }
            e.message!! shouldContain "ui(\"…\", lang = \"…\")"
        }

        test("the shared not-supported wording names the operation and kuml validate") {
            val message = ExtractedDiagram.Ui.notSupportedMessage("kuml render")
            message shouldContain "not yet supported by kuml render"
            message shouldContain "kuml validate"
        }
    })
