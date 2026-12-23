package dev.kuml.asciidoc

import dev.kuml.core.script.ScriptEvaluationException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain

/** ADR-0019 wave 1d-2: the `[kuml]` macro raises a clear error for a UI model instead of a blank image. */
class AsciidocProcessorUiTest :
    FunSpec({
        test("a ui block fails with the shared not-supported message") {
            val input =
                """
                [source,kuml]
                ----
                ui(name = "Shop", lang = "en") {
                    screen(title = "Home") {
                        region(kind = RegionKind.Content) {
                            action(label = "Buy", intent = ActionIntent.Primary)
                        }
                    }
                }
                ----
                """.trimIndent()
            val e =
                shouldThrow<ScriptEvaluationException> { AsciidocProcessor().process(input = input, mode = AsciidocOutputMode.InlineSvg) }
            e.message shouldContain "not yet supported"
            e.message shouldContain "kuml validate"
        }
    })
