package dev.kuml.mcp.tools

import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.mcp.McpContent
import dev.kuml.mcp.McpScriptEvaluator
import dev.kuml.mcp.McpToolDescriptor
import dev.kuml.traceability.JsonMatrixRenderer
import dev.kuml.traceability.MarkdownMatrixRenderer
import dev.kuml.traceability.TraceabilityLimitException
import dev.kuml.traceability.TraceabilityMatrixBuilder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** `kuml.matrix` — requirement traceability matrix of a SysML 2 script (MCP twin of `kuml matrix`). */
internal object MatrixTool : McpTool {
    private const val FORMAT_MARKDOWN = "markdown"
    private const val FORMAT_JSON = "json"

    override val descriptor: McpToolDescriptor =
        McpToolDescriptor(
            name = "kuml.matrix",
            description =
                "Requirement traceability matrix of a kUML script: which requirement is satisfied by what, which " +
                    "verification evidence is linked, derivations, and problems such as dangling references. " +
                    "SysML 2 only; reads one model, the one the script returns, which needs at least one diagram. " +
                    "\"Linked\" does not mean verified or tested.",
            inputSchema =
                buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("script") {
                            put("type", "string")
                            put("description", "kUML DSL script with a sysml2Model(...).")
                        }
                        putJsonObject("format") {
                            put("type", "string")
                            putJsonArray("enum") {
                                add(JsonPrimitive(FORMAT_MARKDOWN))
                                add(JsonPrimitive(FORMAT_JSON))
                            }
                            put("description", "Output format, default markdown.")
                        }
                    }
                    putJsonArray("required") { add(JsonPrimitive("script")) }
                },
        )

    override fun call(arguments: JsonObject): List<McpContent> {
        val script =
            stringArgument(arguments = arguments, name = "script")
                ?: throw McpToolException(message = "Missing required argument: script")
        val format = stringArgument(arguments = arguments, name = "format") ?: FORMAT_MARKDOWN
        if (format != FORMAT_MARKDOWN && format != FORMAT_JSON) {
            throw McpToolException(message = "Unknown format; use '$FORMAT_MARKDOWN' or '$FORMAT_JSON'.")
        }

        val extracted = McpScriptEvaluator.extract(script = script, fileName = "matrix.kuml.kts")
        if (extracted !is ExtractedDiagram.Sysml2) {
            throw McpToolException(message = "kuml.matrix needs a SysML 2 model; requirements exist only there.")
        }
        val text =
            try {
                val report =
                    TraceabilityMatrixBuilder.build(
                        model = extracted.model,
                        sha256 = TraceabilityMatrixBuilder.sha256Hex(script.toByteArray(Charsets.UTF_8)),
                        fileName = null,
                    )
                if (format == FORMAT_JSON) JsonMatrixRenderer.render(report) else MarkdownMatrixRenderer.render(report)
            } catch (e: TraceabilityLimitException) {
                throw McpToolException(message = e.message.orEmpty(), cause = e)
            }
        return listOf(McpContent(type = "text", text = text))
    }

    /** The string value of [name], `null` when absent. */
    private fun stringArgument(
        arguments: JsonObject,
        name: String,
    ): String? {
        val value = arguments[name] ?: return null
        return (value as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?: throw McpToolException(message = "Argument '$name' must be a string.")
    }
}
