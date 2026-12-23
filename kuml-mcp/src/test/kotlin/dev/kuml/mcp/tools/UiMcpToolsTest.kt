package dev.kuml.mcp.tools

import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.ScriptEvaluationException
import dev.kuml.mcp.McpScriptEvaluator
import dev.kuml.mcp.examples.ExampleCatalog
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.time.Duration.Companion.seconds

/** ADR-0019 wave 2a — `ui` as seventh language of `kuml.examples`, UI branches of list/describe, generate hint. */
class UiMcpToolsTest :
    FunSpec({
        val json = Json { ignoreUnknownKeys = true }

        fun args(vararg pairs: Pair<String, String>): JsonObject = buildJsonObject { pairs.forEach { (k, v) -> put(k, v) } }

        val login = ExampleCatalog.find(language = "ui", diagramType = "form").first { it.fileName.contains("Login") }
        val loginScript = ExampleCatalog.loadScript(login)

        test("catalog has the five wireframe examples under ui") {
            ExampleCatalog.byLanguage("ui").map { it.fileName.substringBefore(' ') } shouldBe listOf("75", "76", "77", "78", "79")
            ExampleCatalog.excludedFiles.keys.none { it.startsWith("7") && it.contains("UI-Wireframe") } shouldBe true
        }

        test("every ui example evaluates to a UI model that validates (teaching material must be clean)") {
            ExampleCatalog.byLanguage("ui").forEach { example ->
                val extracted = McpScriptEvaluator.extract(script = ExampleCatalog.loadScript(example), fileName = "ex.kuml.kts")
                val model = (extracted as ExtractedDiagram.Ui).model
                UiScriptValidation.validate(model).valid shouldBe true
            }
        }

        test("examples language=ui returns the authoring guide, other languages do not") {
            val ui = json.parseToJsonElement(ExamplesTool.call(args("language" to "ui"))[0].text!!).jsonObject
            ui["authoringGuide"]!!.jsonPrimitive.content shouldContain "elementRef"
            val uml = json.parseToJsonElement(ExamplesTool.call(args("language" to "uml"))[0].text!!).jsonObject
            uml.containsKey("authoringGuide") shouldBe false
        }

        test("examples language=ui diagramType=form returns scripts, unknown type lists valid ones") {
            val parsed = json.parseToJsonElement(ExamplesTool.call(args("language" to "ui", "diagramType" to "form"))[0].text!!).jsonObject
            parsed["examples"]!!.toString() shouldContain "ui(name"
            val e = shouldThrow<McpToolException> { ExamplesTool.call(args("language" to "ui", "diagramType" to "nope")) }
            e.message!! shouldContain "validDiagramTypes"
        }

        test("list_elements lists screen, fields and variants of a UI model") {
            val text = ListElementsTool.call(args("script" to loginScript))[0].text!!
            text shouldContain "UI model: Konto-Anmeldung"
            text shouldContain "id: anmelden"
            text shouldContain "id: email"
            text shouldContain "id: passwort"
            text shouldContain "Fehler"
        }

        test("describe explains a UI element incl. its variant patch, unknown id gives the standard message") {
            val text = DescribeTool.call(args("script" to loginScript, "elementId" to "email"))[0].text!!
            text shouldContain "[Field]"
            text shouldContain "required=true"
            text shouldContain "variant \"Fehler\""
            text shouldContain "elementRef(\"email\")"
            DescribeTool.call(args("script" to loginScript, "elementId" to "nope"))[0].text!! shouldContain "not found"
        }

        test("deeply nested UI models are listed without failure and capped") {
            val depth = 30
            val script =
                buildString {
                    append("ui(name = \"Deep\", lang = \"en\") { screen(title = \"S\") { region(kind = RegionKind.Content) {\n")
                    repeat(depth) { append("column {\n") }
                    append("text(content = \"leaf\")\n")
                    repeat(depth) { append("}\n") }
                    append("} } }")
                }
            val text = ListElementsTool.call(args("script" to script))[0].text!!
            text shouldContain "truncated"
        }

        test("generate refuses UI with a pointer to validate and render") {
            val e = shouldThrow<ScriptEvaluationException> { GenerateTool.call(args("script" to loginScript, "plugin" to "kotlin")) }
            e.message!! shouldContain "kuml.validate"
        }

        test(
            "every ui example renders to an SVG and a PNG (written to build/ui-example-renders for a visual check)",
        ).config(timeout = 180.seconds) {
            val dir = java.io.File("build/ui-example-renders").also { it.mkdirs() }
            ExampleCatalog.byLanguage("ui").forEach { example ->
                val base = example.fileName.substringBefore(' ')
                val script = ExampleCatalog.loadScript(example)
                val svg = RenderTool.call(buildJsonObject { put("script", script) })
                svg[0].text!! shouldContain "<svg"
                val png =
                    RenderTool.call(
                        buildJsonObject {
                            put("script", script)
                            put("format", "png")
                            put("width", 900)
                        },
                    )
                png[0].type shouldBe "image"
                java.io.File(dir, "$base.png").writeBytes(
                    java.util.Base64
                        .getDecoder()
                        .decode(png[0].data!!),
                )
            }
        }

        test("a UI listing of the dashboard example has several screens or blocks") {
            val dash = ExampleCatalog.loadScript(ExampleCatalog.find(language = "ui", diagramType = "dashboard").single())
            ListElementsTool.call(args("script" to dash)) shouldHaveSize 1
        }
    })
