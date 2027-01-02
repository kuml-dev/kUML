package dev.kuml.vaultexamples

import dev.kuml.asciidoc.AsciidocBlockExtractor
import dev.kuml.asciidoc.AsciidocOutputMode
import dev.kuml.asciidoc.AsciidocProcessor
import dev.kuml.core.script.DiagramExtractor
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.KumlScriptHost
import dev.kuml.io.svg.ui.UiRendering
import dev.kuml.ui.UiModel
import dev.kuml.ui.validate.DiagnosticLevel
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import java.io.File
import kotlin.script.experimental.api.EvaluationResult
import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.time.Duration.Companion.minutes

/**
 * The five UI wireframe reference examples (75 to 79) and the handbook page `reference/ui-dsl.adoc` that shows them:
 * the examples validate without any finding, give the expected views, and the page does not drift from them.
 *
 * The page is a declared input of the test task (see `build.gradle.kts`).
 */
class UiReferenceExamplesTest :
    StringSpec({
        val examples =
            VaultExampleLoader
                .loadFromClasspath()
                .filter { Regex("""7[5-9] UI-Wireframe.*""").matches(it.fileName) }

        fun uiModel(script: String): UiModel {
            val result = KumlScriptHost.eval(code = script)
            val success = result.shouldBeInstanceOf<ResultWithDiagnostics.Success<EvaluationResult>>()
            val extracted =
                DiagramExtractor.extractAny(
                    returnValue = success.value.returnValue,
                    input = File("inline.kuml.kts"),
                )
            return extracted.shouldBeInstanceOf<ExtractedDiagram.Ui>().model
        }

        fun handbookPage(): String {
            val relative = "docs/handbook/modules/reference/pages/ui-dsl.adoc"
            val page =
                generateSequence(File("").absoluteFile) { it.parentFile }
                    .map { File(it, relative) }
                    .firstOrNull { it.isFile }
            return page.shouldNotBeNull().readText()
        }

        "the five reference examples are present" {
            examples shouldHaveSize 5
        }

        "every reference example validates without any finding".config(timeout = 5.minutes) {
            for (example in examples) {
                UiRendering.validate(model = uiModel(script = example.kumlScript)).shouldBeEmpty()
            }
        }

        "every reference example gives the expected views".config(timeout = 5.minutes) {
            val expected =
                listOf(
                    listOf("anmelden", "anmelden+fehler"),
                    listOf("mitglied", "mitglieder"),
                    listOf(null),
                    listOf(null),
                    listOf(null),
                )
            val actual =
                examples.map { example ->
                    UiRendering.render(model = uiModel(script = example.kumlScript)).artefacts.map { it.suffix }
                }
            actual shouldBe expected
        }

        "the handbook page shows exactly the sources of the reference examples" {
            val blocks = AsciidocBlockExtractor.extract(asciidoc = handbookPage())
            blocks shouldHaveSize 6
            blocks.map { it.source.trim() }.toSet() shouldBe examples.map { it.kumlScript.trim() }.toSet()
        }

        "the handbook page renders all six images".config(timeout = 5.minutes) {
            val result =
                AsciidocProcessor().process(input = handbookPage(), mode = AsciidocOutputMode.InlineSvg, baseName = "ui-dsl")
            // One passthrough block per image; a UI wireframe SVG itself contains nested <svg> elements.
            val passthroughs =
                Regex("""^\+\+\+\+\n(.*?)\n\+\+\+\+$""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.MULTILINE))
                    .findAll(result.output)
                    .map { it.groupValues[1] }
                    .toList()
            passthroughs shouldHaveSize 6
            passthroughs.count { it.contains("<svg") } shouldBe 6
        }

        "the dialog example of the handbook page validates without errors".config(timeout = 5.minutes) {
            val scripts =
                Regex("""\[source,kotlin,role=ui-checked]\n----\n(.*?)\n----""", RegexOption.DOT_MATCHES_ALL)
                    .findAll(handbookPage())
                    .map { it.groupValues[1] }
                    .toList()
            scripts shouldHaveSize 1
            UiRendering
                .validate(model = uiModel(script = scripts.single()))
                .filter { it.level == DiagnosticLevel.Error }
                .shouldBeEmpty()
        }
    })
