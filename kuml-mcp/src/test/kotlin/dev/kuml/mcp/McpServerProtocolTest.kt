package dev.kuml.mcp

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * Regression test for a strict-client incompatibility: MCP clients (e.g. Claude Code) validate
 * responses against a JSON-RPC 2.0 union schema that rejects a `result`/`error` pair appearing
 * together — even when the unused member is serialized as `null` rather than omitted. Encoding
 * `error: null` alongside `result` (or vice versa) fails that union validation and the client
 * reports the connection itself as broken, even though every response was otherwise correct.
 */
class McpServerProtocolTest :
    FunSpec({
        test("a result response never serializes an error key") {
            val response = JsonRpcResponse(id = JsonPrimitive(1), result = buildJsonObject {})
            McpServer.json.encodeToString(response) shouldNotContain "\"error\""
        }

        test("an error response never serializes a result key") {
            val response = JsonRpcResponse(id = JsonPrimitive(1), error = JsonRpcError(code = -32601, message = "not found"))
            McpServer.json.encodeToString(response) shouldNotContain "\"result\""
        }

        test("initialize response round-trips to exactly jsonrpc, id, result") {
            val response =
                McpServer.handleLine("""{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}""")
                    ?: error("Expected a response for initialize")
            val raw = McpServer.json.encodeToString(response)
            raw shouldNotContain "\"error\""
        }

        test("tools/call kuml.validate reports traceability findings and honours strictTraceability") {
            val script =
                """
                sysml2Model(name = "R") {
                    val a = requirementDef(name = "A", source = "x")
                    val b = requirementDef(name = "B")
                    val car = partDef(name = "Car")
                    reqDiagram(name = "Req") {
                        include(b)
                        satisfy(source = car, requirement = a)
                    }
                }
                """.trimIndent()

            fun call(strict: Boolean?): JsonObject {
                val request =
                    buildJsonObject {
                        put("jsonrpc", "2.0")
                        put("id", 1)
                        put("method", "tools/call")
                        putJsonObject("params") {
                            put("name", "kuml.validate")
                            putJsonObject("arguments") {
                                put("script", script)
                                put("checkStyle", false)
                                if (strict != null) put("strictTraceability", strict)
                            }
                        }
                    }
                val response = McpServer.handleLine(request.toString()) ?: error("Expected a response")
                val text =
                    response.result!!
                        .jsonObject["content"]!!
                        .jsonArray
                        .single()
                        .jsonObject["text"]!!
                        .jsonPrimitive.content
                return Json.parseToJsonElement(text).jsonObject
            }

            fun JsonObject.findings(): List<Pair<String, String>> =
                getValue("traceabilityFindings").jsonArray.map {
                    it.jsonObject["id"]!!.jsonPrimitive.content to it.jsonObject["elementId"]!!.jsonPrimitive.content
                }

            val lax = call(strict = null)
            lax.findings() shouldBe listOf("TRACE602" to "A", "TRACE601" to "B", "TRACE602" to "B", "TRACE603" to "B")
            lax["valid"]!!.jsonPrimitive.boolean shouldBe true
            call(strict = true)["valid"]!!.jsonPrimitive.boolean shouldBe false
        }

        fun validateResponse(script: String): JsonRpcResponse {
            val request =
                buildJsonObject {
                    put("jsonrpc", "2.0")
                    put("id", 1)
                    put("method", "tools/call")
                    putJsonObject("params") {
                        put("name", "kuml.validate")
                        putJsonObject("arguments") {
                            put("script", script)
                            put("checkStyle", false)
                        }
                    }
                }
            return McpServer.handleLine(request.toString()) ?: error("Expected a response")
        }

        test("tools/call kuml.validate compiles property<String> with a profile object") {
            val response =
                validateResponse(
                    """
                    import dev.kuml.profile.UmlMetaclass
                    import dev.kuml.profile.builder.profile

                    val mine = profile(name = "Mine") {
                        namespace = "com.x.mine"
                        stereotype(name = "Service") {
                            extends(metaclass = UmlMetaclass.Class)
                            property<String>(name = "owner")
                        }
                    }
                    diagram(name = "D", type = DiagramType.CLASS) {
                        applyProfile(profile = mine)
                        classOf(name = "Orders")
                    }
                    """.trimIndent(),
                )
            val result = response.result!!.jsonObject
            result["isError"]?.jsonPrimitive?.boolean shouldNotBe true
            val text =
                result["content"]!!
                    .jsonArray
                    .single()
                    .jsonObject["text"]!!
                    .jsonPrimitive.content
            Json
                .parseToJsonElement(text)
                .jsonObject["valid"]!!
                .jsonPrimitive.boolean shouldBe true
        }

        test("tools/call kuml.validate explains that installed profiles are not looked up by namespace") {
            val response =
                validateResponse(
                    """
                    diagram(name = "D", type = DiagramType.CLASS) {
                        applyProfile(namespace = "dev.kuml.profiles.javaee")
                    }
                    """.trimIndent(),
                )
            val raw = McpServer.json.encodeToString(response)
            raw shouldContain "no profile registered with this namespace"
            raw shouldContain "sandboxed MCP runs do not look up installed profiles"
        }
    })
