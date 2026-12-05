package dev.kuml.cli

import com.github.ajalt.clikt.testing.test
import dev.kuml.core.script.ScriptEvaluationException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import java.nio.file.Files

/** UML-0021 (`KUML-LAYOUT-W015`) and UML-0022 (a throwing script reports its cause) at the command line. */
class ElementLayoutHintCliTest :
    FunSpec({
        val dir = Files.createTempDirectory("kuml-w015").toFile()
        afterSpec { dir.deleteRecursively() }

        fun script(
            name: String,
            code: String,
        ): File = File(dir, "$name.kuml.kts").apply { writeText(code) }

        fun classScript(
            name: String,
            engine: String?,
            hinted: Boolean,
        ): File {
            val hintA = if (hinted) "layout { col = 0; row = 0 }" else ""
            val hintB = if (hinted) "layout { col = 1; row = 0 }" else ""
            val engineLine = engine?.let { "layoutEngine = \"$it\"" } ?: ""
            return script(
                name = name,
                code =
                    """
                    import dev.kuml.core.dsl.layout.layout
                    classDiagram(name = "Hints") {
                        $engineLine
                        val a = classOf(name = "A") { $hintA }
                        val b = classOf(name = "B") { $hintB }
                        association(source = a, target = b)
                    }
                    """.trimIndent(),
            )
        }

        fun render(
            input: File,
            output: String,
            layout: String? = null,
        ): Pair<RenderOutcome, String> {
            val out = File(dir, output)
            val outcome =
                RenderPipeline.run(
                    input = input,
                    output = out.toPath(),
                    format = "svg",
                    width = 800,
                    themeName = "kuml",
                    layoutEngineOverride = layout,
                )
            return outcome to out.readText()
        }

        test("validate warns in text and json and stays successful") {
            val input = classScript(name = "elk", engine = null, hinted = true)
            for (format in listOf("text", "json")) {
                val result = KumlCli().test(listOf("validate", input.absolutePath, "--output", format, "--no-check-style"))
                result.statusCode shouldBe 0
                result.output shouldContain "KUML-LAYOUT-W015"
                result.output shouldContain "elk.layered"
            }
        }

        test("validate is silent when the diagram selects kuml.grid") {
            val input = classScript(name = "grid", engine = "kuml.grid", hinted = true)
            val result = KumlCli().test(listOf("validate", input.absolutePath, "--no-check-style"))
            result.statusCode shouldBe 0
            result.output shouldNotContain "KUML-LAYOUT-W015"
        }

        test("render reports the warning, --layout grid does not, and the ELK image is unchanged") {
            val hinted = classScript(name = "render-hinted", engine = null, hinted = true)
            val plain = classScript(name = "render-plain", engine = null, hinted = false)
            val (elk, elkSvg) = render(input = hinted, output = "hinted.svg")
            elk.layoutFindings.map { it.code } shouldBe listOf("KUML-LAYOUT-W015")
            val (_, plainSvg) = render(input = plain, output = "plain.svg")
            elkSvg shouldBe plainSvg
            val (grid, _) = render(input = hinted, output = "grid.svg", layout = "grid")
            grid.layoutFindings.filter { it.code == "KUML-LAYOUT-W015" }.shouldBeEmpty()
        }

        test("a C4 diagram warns about element hints") {
            val input =
                script(
                    name = "c4",
                    code =
                        """
                        import dev.kuml.core.dsl.layout.layout
                        c4Model(name = "M") {
                            val a = softwareSystem(name = "A") { layout { col = 0; row = 0 } }
                            systemLandscapeDiagram(name = "L") { include(a) }
                        }
                        """.trimIndent(),
                )
            val (outcome, _) = render(input = input, output = "c4.svg")
            outcome.layoutFindings.map { it.code } shouldBe listOf("KUML-LAYOUT-W015")
            val result = KumlCli().test(listOf("validate", input.absolutePath, "--no-check-style"))
            result.output shouldContain "KUML-LAYOUT-W015"
        }

        test("classOf in an object diagram: validate and render fail with the cause, without a path") {
            val input =
                script(
                    name = "object",
                    code =
                        """
                        objectDiagram(name = "O") {
                            val item = classOf(name = "Item")
                            instanceOf(classifier = item, name = "a")
                        }
                        """.trimIndent(),
                )
            val validate = KumlCli().test(listOf("validate", input.absolutePath, "--no-check-style"))
            validate.statusCode shouldBe ExitCodes.SCRIPT_ERROR
            validate.output shouldContain "instances, not classifiers"
            validate.output shouldNotContain dir.absolutePath

            // `render` prints through System.err, so the message is checked on the pipeline exception.
            val out = File(dir, "o.svg")
            KumlCli().test(listOf("render", input.absolutePath, "-o", out.absolutePath)).statusCode shouldBe ExitCodes.SCRIPT_ERROR
            val failure = shouldThrow<ScriptEvaluationException> { render(input = input, output = "o.svg") }
            failure.message!! shouldContain "instances, not classifiers"
            failure.message!! shouldNotContain dir.absolutePath
        }
    })
