package dev.kuml.mcp.tools

import dev.kuml.mcp.examples.ExampleCatalog
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.time.Duration.Companion.seconds

/**
 * Wave B2 — the matrix: every curated bundled example (all seven families) goes through `kuml.render`. Each must
 * produce an SVG; the only tolerated alternative is a structured error, and the old "currently supports UML" failure
 * is never acceptable. Every family needs at least one successful SVG.
 */
class RenderToolAllExamplesTest :
    FunSpec({
        val json = Json { ignoreUnknownKeys = true }

        // Entries that may legitimately not render, with the reason. Empty on purpose: add only with a justification.
        val notRenderable: Map<String, String> = emptyMap()

        fun args(script: String): JsonObject = buildJsonObject { put("script", JsonPrimitive(script)) }

        val rendered = mutableMapOf<String, Int>()

        ExampleCatalog.entries.forEach { example ->
            test("renders ${example.fileName}").config(timeout = 120.seconds) {
                val script = ExampleCatalog.loadScript(example = example)
                try {
                    val out = RenderTool.call(args(script))
                    out[0].text!! shouldNotContain "currently supports UML"
                    out[0].text!!.contains("<svg") shouldBe true
                    synchronized(rendered) { rendered.merge(example.language, 1, Int::plus) }
                } catch (e: McpToolException) {
                    // A structured error is acceptable only for an explicitly listed entry.
                    val error = json.parseToJsonElement(e.message!!).jsonObject["error"]!!.jsonObject
                    error["code"]!!.jsonPrimitive.content.startsWith("KUML-MCP-E-") shouldBe true
                    (example.fileName in notRenderable) shouldBe true
                }
            }
        }

        test("every family rendered at least one SVG") {
            ExampleCatalog.languages().forEach { language ->
                ((rendered[language] ?: 0) > 0) shouldBe true
            }
        }
    })
