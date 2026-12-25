package dev.kuml.mcp.tools

import dev.kuml.mcp.examples.BundledExamples
import dev.kuml.mcp.examples.ExampleCatalog
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.util.Base64
import kotlin.time.Duration.Companion.seconds

/**
 * Wave B2 — `kuml.render` renders every diagram family, in SVG and PNG, through the real (sandboxed evaluator +
 * shared in-memory pipeline) path. One representative bundled example per (language, diagramType) pair.
 */
class RenderToolFamiliesTest :
    FunSpec({
        fun args(vararg pairs: Pair<String, String>): JsonObject = buildJsonObject { pairs.forEach { (k, v) -> put(k, JsonPrimitive(v)) } }

        val pngMagic = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)

        val representatives =
            ExampleCatalog.entries
                .groupBy { it.language to it.diagramType }
                .map { (_, group) -> group.first() }

        test("the catalog covers all seven families") {
            representatives.map { it.language }.distinct().toSet() shouldBe setOf("uml", "c4", "sysml2", "bpmn", "blueprint", "erm", "ui")
        }

        representatives.forEach { example ->
            val label = "${example.language}/${example.diagramType}"
            test("renders $label as SVG and PNG").config(timeout = 120.seconds) {
                val script = ExampleCatalog.loadScript(example = example)
                val svg = RenderTool.call(args("script" to script))
                svg[0].type shouldBe "text"
                svg[0].text!! shouldContain "<svg"

                val png = RenderTool.call(args("script" to script, "format" to "png"))
                png[0].type shouldBe "image"
                png[0].mimeType shouldBe "image/png"
                Base64
                    .getDecoder()
                    .decode(png[0].data!!)
                    .take(4)
                    .toByteArray()
                    .toList() shouldBe pngMagic.toList()
            }
        }

        test("no bundled example fails with the old UML-only message") {
            BundledExamples.listNames() shouldContain "01 UML Klasse – Order Domain.md"
            val c4 = ExampleCatalog.entries.first { it.language == "c4" }
            val result = RenderTool.call(args("script" to ExampleCatalog.loadScript(example = c4)))
            result[0].text!! shouldNotContain "currently supports UML"
        }
    })
