package dev.kuml.mcp

import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.ScriptEvaluationException
import dev.kuml.io.svg.ui.UiRenderSelection
import dev.kuml.mcp.tools.McpToolException
import dev.kuml.render.ExtractedDiagramRenderer
import dev.kuml.render.RenderFormat
import dev.kuml.render.RenderOutput
import dev.kuml.render.RenderRequest
import dev.kuml.render.RenderUnsupportedException
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.renderer.theme.core.ThemeRegistry
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** Built-in default theme name — matches the CLI default (see kuml-cli RenderPipeline). */
internal const val DEFAULT_THEME_NAME: String = "kuml"

internal object McpRenderPipeline {
    private val json = Json { prettyPrint = false }

    internal object ErrorCodes {
        const val UNKNOWN_THEME = "KUML-MCP-E-RENDER-UNKNOWN-THEME"
        const val UNKNOWN_FORMAT = "KUML-MCP-E-RENDER-UNKNOWN-FORMAT"
        const val FORMAT_UNSUPPORTED = "KUML-MCP-E-RENDER-FORMAT-UNSUPPORTED"
        const val UNKNOWN_NOTATION = "KUML-MCP-E-RENDER-UNKNOWN-NOTATION"
    }

    /**
     * Resolves a theme name against [ThemeRegistry], mirroring the CLI's layering
     * (explicit argument > built-in default "kuml"). The MCP server has no
     * `kuml.config.kts` layer, so there is no config tier between the two.
     *
     * @throws McpToolException if [themeName] is not a registered theme.
     */
    internal fun resolveTheme(themeName: String? = null): KumlTheme {
        ExtractedDiagramRenderer.ensureRegistries()
        val resolved = themeName?.takeIf { it.isNotBlank() } ?: DEFAULT_THEME_NAME
        return ThemeRegistry.get(resolved)
            ?: throw McpToolException(message = unknownThemeError(resolved))
    }

    private fun unknownThemeError(themeName: String): String =
        structuredError(
            code = ErrorCodes.UNKNOWN_THEME,
            message = "Unknown theme '$themeName'.",
            listName = "validThemes",
            listValues = ThemeRegistry.names().toList(),
        )

    /** `{error:{code,message,<listName>:[…]}}` — the shape every structured render error uses. */
    internal fun structuredError(
        code: String,
        message: String,
        listName: String,
        listValues: List<String>,
    ): String =
        json.encodeToString(
            buildJsonObject {
                putJsonObject("error") {
                    put("code", code)
                    put("message", message)
                    putJsonArray(listName) { listValues.forEach { add(JsonPrimitive(it)) } }
                }
            },
        )

    /** The formats a client may request, in wire spelling. */
    internal val validFormats: List<String> = RenderFormat.entries.map { it.wireName }

    /**
     * Renders an already-extracted diagram of **any** family through the shared in-memory pipeline
     * (`kuml-render-extracted`); script evaluation stays in the sandboxed [McpScriptEvaluator].
     *
     * @throws McpToolException with a structured JSON message for an unknown format/theme/notation, a format the
     *   diagram has no output for, or a diagram the renderer rejects.
     */
    internal fun render(
        extracted: ExtractedDiagram,
        format: String,
        widthPx: Int = 1024,
        themeName: String? = null,
        notation: String? = null,
        ui: UiRenderSelection = UiRenderSelection(),
    ): RenderOutput {
        val renderFormat =
            RenderFormat.parse(value = format)
                ?: throw McpToolException(
                    message =
                        structuredError(
                            code = ErrorCodes.UNKNOWN_FORMAT,
                            message = "Unknown format '${sanitize(format)}'.",
                            listName = "validFormats",
                            listValues = validFormats,
                        ),
                )
        val theme = resolveTheme(themeName = themeName)
        return try {
            ExtractedDiagramRenderer.render(
                extracted = extracted,
                request = RenderRequest(theme = theme, format = renderFormat, widthPx = widthPx, notation = notation, ui = ui),
            )
        } catch (e: RenderUnsupportedException) {
            when (e.code) {
                RenderUnsupportedException.CODE_FORMAT_UNSUPPORTED ->
                    throw McpToolException(
                        message =
                            structuredError(
                                code = ErrorCodes.FORMAT_UNSUPPORTED,
                                message = sanitize(e.message ?: "Format not supported for this diagram"),
                                listName = "validFormats",
                                listValues = e.validFormats,
                            ),
                    )
                RenderUnsupportedException.CODE_UNKNOWN_NOTATION ->
                    throw McpToolException(
                        message =
                            structuredError(
                                code = ErrorCodes.UNKNOWN_NOTATION,
                                message = sanitize(e.message ?: "Unknown notation"),
                                listName = "validNotations",
                                listValues = listOf("martin", "bachman", "chen", "idef1x"),
                            ),
                    )
                // The model itself cannot be rendered (UI validation, structural ERM errors): same contract as before.
                else -> throw ScriptEvaluationException(message = e.message ?: "Rendering failed")
            }
        }
    }

    /** Client-supplied text echoed into an error: single line, bounded, no control characters. */
    private fun sanitize(text: String): String = text.replace(Regex("[\\p{Cntrl}]"), " ").take(MAX_ECHO)

    private const val MAX_ECHO = 200
}
