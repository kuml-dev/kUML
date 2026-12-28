package dev.kuml.mcp.tools

import dev.kuml.mcp.McpServer
import dev.kuml.traceability.TraceabilityMatrixBuilder
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

// Requirements only reach the second diagram: proves that the sandbox transfers the whole model.
private val MODEL =
    """
    sysml2Model(name = "Car") {
        val speed = requirementDef(name = "Speed", reqId = "R-1", text = "Fast.")
        val car = partDef(name = "Vehicle")
        bdd(name = "Parts") { include(car) }
        reqDiagram(name = "Req") {
            include(speed)
            satisfy(source = car, requirement = speed)
        }
    }
    """.trimIndent()

private fun call(arguments: JsonObject): Pair<Boolean, String> {
    val request =
        buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", 1)
            put("method", "tools/call")
            putJsonObject("params") {
                put("name", "kuml.matrix")
                put("arguments", arguments)
            }
        }
    val result = McpServer.handleLine(request.toString())!!.result!!.jsonObject
    val text =
        result["content"]!!
            .jsonArray
            .first()
            .jsonObject["text"]!!
            .jsonPrimitive.content
    return (result["isError"]?.jsonPrimitive?.boolean ?: false) to text
}

private fun arguments(
    script: String,
    format: String? = null,
): JsonObject =
    buildJsonObject {
        put("script", script)
        if (format != null) put("format", format)
    }

class MatrixToolTest :
    FunSpec({
        test("Markdown is the default and includes relations of a later diagram") {
            val (isError, text) = call(arguments(script = MODEL))
            isError shouldBe false
            text shouldContain "# Traceability matrix: Car"
            text shouldContain "linked: PartDefinition Vehicle"
        }

        test("JSON has the script hash and no file name") {
            val (isError, text) = call(arguments(script = MODEL, format = "json"))
            isError shouldBe false
            val json = Json.parseToJsonElement(text).jsonObject
            val input = json["input"]!!.jsonObject
            input["sha256"]!!.jsonPrimitive.content shouldBe TraceabilityMatrixBuilder.sha256Hex(MODEL.toByteArray())
            input["fileName"].toString() shouldBe "null"
            json["requirements"]!!
                .jsonArray
                .single()
                .jsonObject["elementId"]!!
                .jsonPrimitive.content shouldBe "Speed"
        }

        test("bad input is an isError result") {
            val cases =
                listOf(
                    arguments(script = "classDiagram(name = \"x\") { classOf(name = \"A\") }"),
                    arguments(script = MODEL, format = "html"),
                    buildJsonObject { },
                    buildJsonObject { put("script", 5) },
                    arguments(script = "java.lang.Runtime.getRuntime().exec(\"true\")\n$MODEL"),
                    arguments(script = "// " + "x".repeat(300 * 1024) + "\n$MODEL"),
                )
            cases.forEach { call(it).first shouldBe true }
        }

        test("tools/list advertises kuml.matrix with its schema") {
            val response = McpServer.handleLine("""{"jsonrpc":"2.0","id":1,"method":"tools/list"}""")!!
            val tool =
                response.result!!
                    .jsonObject["tools"]!!
                    .jsonArray
                    .map { it.jsonObject }
                    .single { it["name"]!!.jsonPrimitive.content == "kuml.matrix" }
            val schema = tool["inputSchema"].toString()
            schema shouldContain "\"script\""
            schema shouldContain "\"markdown\""
        }
    })
