package dev.kuml.mcp.tools

import dev.kuml.core.script.ScriptEvaluationException
import dev.kuml.mcp.examples.ExampleCatalog
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.time.Duration.Companion.seconds

/** Wave B2 — `kuml.render` reports every user error as structured JSON, never as a raw exception. */
class RenderToolFormatErrorTest :
    FunSpec({
        val json = Json { ignoreUnknownKeys = true }

        fun args(vararg pairs: Pair<String, String>): JsonObject = buildJsonObject { pairs.forEach { (k, v) -> put(k, JsonPrimitive(v)) } }

        fun script(language: String): String = ExampleCatalog.loadScript(example = ExampleCatalog.entries.first { it.language == language })

        fun errorOf(block: () -> Unit): JsonObject {
            val e = shouldThrow<McpToolException> { block() }
            return json.parseToJsonElement(e.message!!).jsonObject["error"]!!.jsonObject
        }

        val uml = script("uml")

        test("an unknown format yields UNKNOWN-FORMAT with the valid formats").config(timeout = 60.seconds) {
            val error = errorOf { RenderTool.call(args("script" to uml, "format" to "gif")) }
            error["code"]!!.jsonPrimitive.content shouldBe "KUML-MCP-E-RENDER-UNKNOWN-FORMAT"
            error["validFormats"]!!.jsonArray.map { it.jsonPrimitive.content } shouldBe listOf("svg", "png", "latex")
        }

        test("an unknown format on a non-UML family is structured too").config(timeout = 60.seconds) {
            val error = errorOf { RenderTool.call(args("script" to script("c4"), "format" to "pdf")) }
            error["code"]!!.jsonPrimitive.content shouldBe "KUML-MCP-E-RENDER-UNKNOWN-FORMAT"
        }

        test("latex for UI wireframes yields FORMAT-UNSUPPORTED listing svg and png only").config(timeout = 60.seconds) {
            val error = errorOf { RenderTool.call(args("script" to script("ui"), "format" to "latex")) }
            error["code"]!!.jsonPrimitive.content shouldBe "KUML-MCP-E-RENDER-FORMAT-UNSUPPORTED"
            val valid = error["validFormats"]!!.jsonArray.map { it.jsonPrimitive.content }
            valid shouldContain "svg"
            valid shouldNotContain "latex"
        }

        test("latex for UML and C4 returns TikZ text").config(timeout = 60.seconds) {
            listOf("uml", "c4").forEach { language ->
                val out = RenderTool.call(args("script" to script(language), "format" to "latex"))
                out[0].type shouldBe "text"
                out[0].text!! shouldContain "tikz"
                out[0].text!! shouldNotContain "<svg"
            }
        }

        test("an unknown theme keeps its own error code").config(timeout = 60.seconds) {
            val error = errorOf { RenderTool.call(args("script" to uml, "theme" to "navy-blue")) }
            error["code"]!!.jsonPrimitive.content shouldBe "KUML-MCP-E-RENDER-UNKNOWN-THEME"
        }

        test("an unknown ERM notation is a structured error").config(timeout = 60.seconds) {
            val error = errorOf { RenderTool.call(args("script" to script("erm"), "notation" to "foo")) }
            error["code"]!!.jsonPrimitive.content shouldBe "KUML-MCP-E-RENDER-UNKNOWN-NOTATION"
        }

        test("the ERM notation override changes the picture").config(timeout = 120.seconds) {
            val erm = script("erm")
            val martin = RenderTool.call(args("script" to erm, "notation" to "martin"))[0].text!!
            val chen = RenderTool.call(args("script" to erm, "notation" to "chen"))[0].text!!
            chen shouldContain "<svg"
            (martin == chen) shouldBe false
        }

        test("notation on a non-ERM diagram and UI-only arguments on a non-UI diagram are rejected").config(timeout = 60.seconds) {
            shouldThrow<ScriptEvaluationException> { RenderTool.call(args("script" to uml, "notation" to "chen")) }
            shouldThrow<ScriptEvaluationException> { RenderTool.call(args("script" to uml, "screen" to "home")) }
        }

        test("the echoed format is sanitised and bounded").config(timeout = 60.seconds) {
            val hostile = "x\u0007\n" + "A".repeat(5000)
            val e = shouldThrow<McpToolException> { RenderTool.call(args("script" to uml, "format" to hostile)) }
            (e.message!!.length < 1000) shouldBe true
            e.message!! shouldNotContain "\u0007"
        }
    })
