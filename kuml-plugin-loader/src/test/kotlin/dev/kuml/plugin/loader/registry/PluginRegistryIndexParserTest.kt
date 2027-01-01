package dev.kuml.plugin.loader.registry

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

private const val SHA = "0000000000000000000000000000000000000000000000000000000000000000"

private fun release(
    version: String,
    size: String = "1",
    extra: String = "",
): String =
    """{"version":"$version","pluginApiVersion":"1.0","url":"https://x.dev/p.jar","sha256":"$SHA",""" +
        """"size":$size,"permissions":[]$extra}"""

private fun entry(
    id: String,
    releases: String = "[]",
    extra: String = "",
): String = """{"id":"$id","category":"theme","name":"N","version":"1.0.0","manifest":"m","downloads":"d","releases":$releases$extra}"""

private fun index(vararg entries: String): String = """{"schemaVersion":1,"plugins":[${entries.joinToString(",")}]}"""

class PluginRegistryIndexParserTest :
    FunSpec({
        fun parse(text: String) = PluginRegistryIndexParser.parse(text)

        test("a defective release is skipped and its neighbours stay") {
            val defects =
                listOf(
                    """{"version":"2.0.0","pluginApiVersion":"1.0","url":"u","sha256":"$SHA","permissions":[]}""",
                    release(version = "2.0.0", size = "null"),
                    release(version = "2.0.0", size = "\"qqzz\""),
                    "null",
                    "17",
                )
            defects.forEach { defect ->
                withClue(defect) {
                    val result =
                        parse(index(entry(id = "a.b", releases = "[${release(version = "1.0.0")},$defect,${release(version = "3.0.0")}]")))

                    result.plugins
                        .single()
                        .releases
                        .map { it.version } shouldBe listOf("1.0.0", "3.0.0")
                    result.warnings shouldHaveSize 1
                    result.warnings.single() shouldContain "Registry entry 'a.b': release"
                    result.warnings.single() shouldContain "(position 2) was skipped: "
                    result.warnings.single() shouldNotContain "JSON input"
                    result.warnings.single() shouldNotContain "https://x.dev"
                }
            }
        }

        test("a defective entry is skipped and its neighbours stay") {
            val defects =
                listOf(
                    """{"id":"bad","name":"N"}""",
                    entry(id = "bad", releases = "{}"),
                    entry(id = "bad", releases = "null"),
                    entry(id = "bad", extra = ""","signingKeys":[{"publicKey":"k","keyId":"i","validFrom":"2020-01-01","status":"NEW"}]"""),
                    entry(id = "bad", extra = ""","signingKeys":[{"keyId":"i"}]"""),
                    "null",
                    "\"text\"",
                )
            defects.forEach { defect ->
                withClue(defect) {
                    val result = parse(index(entry(id = "a"), defect, entry(id = "c")))

                    result.plugins.map { it.id } shouldBe listOf("a", "c")
                    result.warnings.single() shouldContain "Registry entry 2 ("
                    result.warnings.single() shouldContain "was skipped: "
                }
            }
        }

        test("the legacy signing key still works") {
            val result = parse(index(entry(id = "a", extra = ""","signaturePublicKey":"k"""")))

            result.plugins
                .single()
                .signingKeys
                .single()
                .keyId shouldBe "legacy"
        }

        test("a document that is not an index is an exception without its content") {
            listOf("[]", "\"qqzz\"", "qqzz", "", "{\"plugins\":{\"qqzz\":1}}", "{\"plugins\":null}").forEach { text ->
                withClue(text) {
                    val error = shouldThrow<PluginRegistryException> { parse(text) }
                    error.message shouldContain "Failed to parse registry index"
                    error.message shouldNotContain "qqzz"
                }
            }
        }

        test("foreign text in warnings is sanitised, long reasons are cut") {
            val hostile = "x\\u001b[2J\\u202ey" + "a".repeat(500)
            val result = parse(index("""{"id":"$hostile"}""", entry(id = hostile, releases = "[{\"version\":\"$hostile\"}]")))

            result.warnings shouldHaveSize 2
            result.warnings.forEach { warning ->
                warning.none { it == 0x1b.toChar() || it == 0x202e.toChar() || it == '\n' } shouldBe true
                (warning.length < 500) shouldBe true
            }
        }

        test("at most 20 warnings, then their number") {
            val result = parse(index(*Array(25) { "null" }))

            result.warnings shouldHaveSize 21
            result.warnings.last() shouldBe "… and 5 more"
        }

        test("deep nesting is a registry exception") {
            val depth = 200_000
            listOf(
                "{\"plugins\":[" + "[".repeat(depth) + "]".repeat(depth) + "]}",
                "{\"plugins\":[" + "{\"a\":".repeat(depth) + "1" + "}".repeat(depth) + "]}",
                "{\"other\":" + "[".repeat(depth) + "]".repeat(depth) + "}",
            ).forEach { text ->
                val outcome = runCatching { parse(text) }
                outcome.exceptionOrNull()?.let { (it is PluginRegistryException) shouldBe true }
            }
        }

        test("warnings are not part of the serialised index") {
            val json =
                kotlinx.serialization.json.Json.encodeToString(
                    PluginRegistryIndex.serializer(),
                    PluginRegistryIndex(warnings = listOf("qqzz")),
                )
            json shouldNotContain "qqzz"
        }

        test("what was skipped is kept by raw id and counted beyond the warning cap") {
            val longId = "a." + "b".repeat(100)
            val broken = """{"id":"$longId","category":"theme"}"""
            val result = parse(index(*Array(25) { broken }, "17", """{"id":""}""", """{"id":5}"""))

            result.skips.entriesById shouldBe mapOf(longId to 25)
            result.skips.entriesWithoutId shouldBe 3
            result.skippedCount shouldBe 28
            result.warnings shouldHaveSize 21
        }

        test("skipped releases are counted only for an entry that stays") {
            val kept = entry(id = "a.b", releases = "[null,${release(version = "1.0.0")},17]")
            val dropped = """{"id":"c.d","releases":[null]}"""
            val result = parse(index(kept, dropped))

            result.skips.releaseIds shouldBe setOf("a.b")
            result.skips.entriesById shouldBe mapOf("c.d" to 1)
            result.skippedCount shouldBe 3
        }

        test("the skipped count is not part of the serialised index") {
            val serialised =
                kotlinx.serialization.json.Json
                    .encodeToString(PluginRegistryIndex.serializer(), parse(index("17")))
            serialised shouldNotContain "skip"
        }
    })
