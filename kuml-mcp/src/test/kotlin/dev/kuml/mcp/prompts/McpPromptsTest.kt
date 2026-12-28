package dev.kuml.mcp.prompts

import dev.kuml.mcp.McpServer
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.string.shouldStartWith
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.security.MessageDigest

private data class ExpectedPrompt(
    val name: String,
    /** SHA-256 of the primer text as the benchmark sent it. Changing a primer changes the measured text. */
    val sha256: String,
    val codeStart: String,
)

/** Wire-level tests of `prompts/list` and `prompts/get` of the stdio server. */
class McpPromptsTest :
    FunSpec({
        val expected =
            listOf(
                ExpectedPrompt(
                    name = "uml-class-diagram",
                    sha256 = "0f70fd27afc1ac6be72a34f4ad8525e44ec908df46b1ea822a45f894fc7cd9c2",
                    codeStart = "classDiagram(",
                ),
                ExpectedPrompt(
                    name = "uml-sequence-diagram",
                    sha256 = "254dfb7d38db206eeca41a877f9ecbf68c7684c4817a517b6360bceffcfaa630",
                    codeStart = "sequenceDiagram(",
                ),
                ExpectedPrompt(
                    name = "c4-container-diagram",
                    sha256 = "55991b16d525a1226ce9fc44343ccfd227ef59b5edb8af5356af6402611e37b1",
                    codeStart = "c4Model(",
                ),
                ExpectedPrompt(
                    name = "sysml2-bdd",
                    sha256 = "c0352ace4e19fba4d95f7b8fa8e28ac8b29d04177be6f9c8c008c436c20085e3",
                    codeStart = "import dev.kuml.sysml2.dsl.sysml2Model",
                ),
            )

        fun wire(request: String): JsonObject {
            val response = McpServer.handleLine(request) ?: error("Expected a response")
            return Json.parseToJsonElement(McpServer.json.encodeToString(response)).jsonObject
        }

        fun request(
            method: String,
            params: JsonObject? = null,
        ): JsonObject =
            wire(
                buildJsonObject {
                    put("jsonrpc", "2.0")
                    put("id", 1)
                    put("method", method)
                    if (params != null) put("params", params)
                }.toString(),
            )

        fun get(
            name: String,
            arguments: JsonObject? = null,
        ): JsonObject =
            request(
                method = "prompts/get",
                params =
                    buildJsonObject {
                        put("name", name)
                        if (arguments != null) put("arguments", arguments)
                    },
            )

        fun promptText(response: JsonObject): String =
            response["result"]!!
                .jsonObject["messages"]!!
                .jsonArray[0]
                .jsonObject["content"]!!
                .jsonObject["text"]!!
                .jsonPrimitive.content

        fun task(value: String): JsonObject = buildJsonObject { put("task", value) }

        fun sha256(text: String): String =
            MessageDigest
                .getInstance("SHA-256")
                .digest(text.toByteArray(Charsets.UTF_8))
                .joinToString(separator = "") { "%02x".format(it) }

        fun callTool(
            tool: String,
            script: String,
            format: String? = null,
        ): JsonObject =
            request(
                method = "tools/call",
                params =
                    buildJsonObject {
                        put("name", tool)
                        putJsonObject("arguments") {
                            put("script", script)
                            if (format != null) put("format", format)
                        }
                    },
            )["result"]!!.jsonObject

        fun firstText(result: JsonObject): String =
            result["content"]!!
                .jsonArray[0]
                .jsonObject["text"]!!
                .jsonPrimitive.content

        test("initialize announces prompts next to tools and resources") {
            val capabilities =
                request(method = "initialize", params = buildJsonObject {})["result"]!!.jsonObject["capabilities"]!!.jsonObject
            capabilities.keys shouldBe setOf("tools", "resources", "prompts")
        }

        test("prompts/list returns the four prompts in order, each with one optional task argument") {
            val prompts = request(method = "prompts/list")["result"]!!.jsonObject["prompts"]!!.jsonArray.map { it.jsonObject }
            prompts.map { it["name"]!!.jsonPrimitive.content } shouldBe expected.map { it.name }
            prompts.forEach { prompt ->
                prompt.keys shouldBe setOf("name", "description", "arguments")
                val arguments = prompt["arguments"]!!.jsonArray.map { it.jsonObject }
                arguments.map { it["name"]!!.jsonPrimitive.content } shouldBe listOf("task")
                arguments[0]["required"] shouldBe JsonPrimitive(false)
            }
        }

        expected.forEach { prompt ->
            test("prompts/get ${prompt.name} returns one user text message without unused keys") {
                val response = get(name = prompt.name)
                response.keys shouldBe setOf("jsonrpc", "id", "result")
                val result = response["result"]!!.jsonObject
                result.keys shouldBe setOf("description", "messages")
                val messages = result["messages"]!!.jsonArray
                messages.size shouldBe 1
                val message = messages[0].jsonObject
                message.keys shouldBe setOf("role", "content")
                message["role"]!!.jsonPrimitive.content shouldBe "user"
                val content = message["content"]!!.jsonObject
                content.keys shouldBe setOf("type", "text")
                content["type"]!!.jsonPrimitive.content shouldBe "text"
            }

            // A failure here means the shipped text differs from the one the benchmark measured.
            test("prompts/get ${prompt.name} serves exactly the benchmarked primer text") {
                sha256(promptText(get(name = prompt.name))) shouldBe prompt.sha256
            }

            test("prompts/get ${prompt.name} appends the task, and serves the bare primer without one") {
                val primer = promptText(get(name = prompt.name))
                val value = "A library with books — and \"members\".\nSecond line."
                promptText(get(name = prompt.name, arguments = task(value))) shouldBe primer + "\n\nTask:\n" + value
                promptText(get(name = prompt.name, arguments = buildJsonObject {})) shouldBe primer
                val nullArguments =
                    request(
                        method = "prompts/get",
                        params =
                            buildJsonObject {
                                put("name", prompt.name)
                                put("arguments", JsonNull)
                            },
                    )
                promptText(nullArguments) shouldBe primer
            }

            test("the code example of ${prompt.name} validates and renders") {
                val primer = promptText(get(name = prompt.name))
                val marker = "Use exactly this shape:\n\n"
                primer shouldContain marker
                val rest = primer.substringAfter(marker)
                val end = rest.lastIndexOf("\n}\n")
                (end > 0) shouldBe true
                val code = rest.substring(0, end + "\n}\n".length)
                code shouldStartWith prompt.codeStart

                val validation = callTool(tool = "kuml.validate", script = code)
                withClue(firstText(validation)) {
                    validation["isError"] shouldBe JsonPrimitive(false)
                    val report = Json.parseToJsonElement(firstText(validation)).jsonObject
                    report["valid"] shouldBe JsonPrimitive(true)
                    // STYLE_CHECK_UNAVAILABLE depends on machine load and says nothing about the script.
                    report["styleViolations"]!!
                        .jsonArray
                        .filter { it.jsonObject["id"]!!.jsonPrimitive.content != "STYLE_CHECK_UNAVAILABLE" }
                        .shouldBeEmpty()
                }

                // C4 validates trivially, and the benchmark checked its results by rendering them.
                val rendering = callTool(tool = "kuml.render", script = code, format = "svg")
                withClue(firstText(rendering)) {
                    rendering["isError"] shouldBe JsonPrimitive(false)
                    firstText(rendering) shouldContain "<svg"
                }
            }
        }

        fun shouldBeInvalidParams(response: JsonObject): String {
            withClue(response.toString()) {
                response.containsKey("result") shouldBe false
                response["error"]!!.jsonObject["code"] shouldBe JsonPrimitive(-32602)
            }
            return response["error"]!!.jsonObject["message"]!!.jsonPrimitive.content
        }

        fun rawGet(params: String?): JsonObject {
            val suffix = if (params == null) "" else ""","params":$params"""
            return wire("""{"jsonrpc":"2.0","id":1,"method":"prompts/get"$suffix}""")
        }

        test("an unknown prompt name lists the valid names and shortens the echoed name") {
            val message = shouldBeInvalidParams(get(name = "x".repeat(5_000)))
            expected.forEach { message shouldContain it.name }
            message shouldNotContain "x".repeat(101)
        }

        mapOf(
            "missing params" to null,
            "params that are an array" to "[]",
            "a missing name" to "{}",
            "a numeric name" to """{"name":5}""",
            "a null name" to """{"name":null}""",
            "arguments as an array" to """{"name":"uml-class-diagram","arguments":[]}""",
            "arguments as a string" to """{"name":"uml-class-diagram","arguments":"task"}""",
            "an unknown argument" to """{"name":"uml-class-diagram","arguments":{"topic":"x"}}""",
            "a numeric task" to """{"name":"uml-class-diagram","arguments":{"task":5}}""",
            "a boolean task" to """{"name":"uml-class-diagram","arguments":{"task":true}}""",
            "a null task" to """{"name":"uml-class-diagram","arguments":{"task":null}}""",
            "an object task" to """{"name":"uml-class-diagram","arguments":{"task":{}}}""",
            "an empty task" to """{"name":"uml-class-diagram","arguments":{"task":""}}""",
            "a blank task" to """{"name":"uml-class-diagram","arguments":{"task":"  \n "}}""",
        ).forEach { (case, params) ->
            test("prompts/get rejects $case with -32602") {
                shouldBeInvalidParams(rawGet(params))
            }
        }

        test("a task of 4000 characters is accepted, one of 4001 is rejected and not echoed") {
            promptText(get(name = "uml-class-diagram", arguments = task("a".repeat(4_000)))) shouldContain "a".repeat(4_000)
            val message = shouldBeInvalidParams(get(name = "uml-class-diagram", arguments = task("z".repeat(4_001))))
            message shouldNotContain "zz"
        }
    })
