package dev.kuml.mcp.tools

import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.ScriptEvaluationException
import dev.kuml.io.png.KumlPngRenderer
import dev.kuml.io.png.PngRenderOptions
import dev.kuml.io.svg.ui.UiRenderException
import dev.kuml.io.svg.ui.UiRenderSelection
import dev.kuml.io.svg.ui.UiRendering
import dev.kuml.mcp.McpContent
import dev.kuml.mcp.McpRenderPipeline
import dev.kuml.mcp.McpScriptEvaluator
import dev.kuml.mcp.McpToolDescriptor
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.util.Base64

internal object RenderTool : McpTool {
    override val descriptor: McpToolDescriptor =
        McpToolDescriptor(
            name = "kuml.render",
            description =
                "Render a kUML DSL script to an SVG or PNG diagram. Returns SVG inline as text or " +
                    "PNG as base64-encoded image. Renders with the kUML house theme by default; pass " +
                    "`theme` for a different registered theme (e.g. 'plain'). UI wireframe scripts " +
                    "(`ui(...) { }`) render one image, the first screen unless `screen` (and `variant`) " +
                    "is given; the theme does not apply to them.",
            inputSchema =
                buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("script") {
                            put("type", "string")
                            put(
                                "description",
                                "kUML DSL script content (*.kuml.kts). Must define a diagram using diagram { } or c4Model { }.",
                            )
                        }
                        putJsonObject("format") {
                            put("type", "string")
                            putJsonArray("enum") {
                                add(JsonPrimitive("svg"))
                                add(JsonPrimitive("png"))
                            }
                            put("description", "Output format. Default: svg")
                        }
                        putJsonObject("width") {
                            put("type", "integer")
                            put("description", "Width in pixels (PNG only). Default: 1024")
                        }
                        putJsonObject("theme") {
                            put("type", "string")
                            put(
                                "description",
                                "Optional theme name (analogous to the CLI's --theme flag). Default: 'kuml' " +
                                    "(the kUML house theme — navy/gold/off-white brand colours). Any other " +
                                    "registered theme can be requested, e.g. 'plain' for the minimal " +
                                    "black-and-white look, 'elegant', 'playful'. An unknown name returns an " +
                                    "error listing the registered themes.",
                            )
                        }
                        putJsonObject("screen") {
                            put("type", "string")
                            put("description", "UI wireframes only: id of the screen to render (default: the first screen).")
                        }
                        putJsonObject("variant") {
                            put("type", "string")
                            put("description", "UI wireframes only: name of a variant of `screen` to render.")
                        }
                        putJsonObject("textScale") {
                            put("type", "integer")
                            put("description", "UI wireframes only: text scale in percent, 50..400. Default: 100")
                        }
                    }
                    putJsonArray("required") { add(JsonPrimitive("script")) }
                },
        )

    override fun call(arguments: JsonObject): List<McpContent> {
        val script =
            arguments["script"]?.jsonPrimitive?.content
                ?: throw IllegalArgumentException("Missing required argument: script")
        val format = arguments["format"]?.jsonPrimitive?.content ?: "svg"
        val width = (arguments["width"]?.jsonPrimitive?.int ?: 1024).coerceIn(16, 8192)
        val theme = arguments["theme"]?.jsonPrimitive?.content

        // V0.23.3 — evaluation runs through the sandboxed evaluator (guard is
        // enforced inside it as layer 1). Render is UML-only, matching the
        // historical `extract()` contract.
        val extracted = McpScriptEvaluator.extract(script = script, fileName = "render.kuml.kts")
        val screen = arguments["screen"]?.jsonPrimitive?.content
        val variant = arguments["variant"]?.jsonPrimitive?.content
        val textScale = arguments["textScale"]?.jsonPrimitive?.int
        if (extracted is ExtractedDiagram.Ui) {
            return renderUi(
                extracted = extracted,
                format = format,
                width = width,
                selection = UiRenderSelection(screenId = screen, variantName = variant, textScalePercent = textScale ?: 100),
            )
        }
        if (screen != null || variant != null || textScale != null) {
            throw ScriptEvaluationException(message = "The arguments screen, variant and textScale apply to UI wireframe scripts only.")
        }
        val diagram =
            (extracted as? ExtractedDiagram.Uml)?.diagram
                ?: throw ScriptEvaluationException(
                    message =
                        "kuml.render currently supports UML diagrams. " +
                            "End the script with a `classDiagram { … }` / `diagram { … }` expression.",
                )

        return when (
            val result =
                McpRenderPipeline.render(
                    diagram = diagram,
                    format = format,
                    widthPx = width,
                    themeName = theme,
                )
        ) {
            is McpRenderPipeline.RenderResult.Svg ->
                listOf(
                    McpContent(type = "text", text = result.content),
                )
            is McpRenderPipeline.RenderResult.Png ->
                listOf(
                    McpContent(
                        type = "image",
                        data = Base64.getEncoder().encodeToString(result.bytes),
                        mimeType = "image/png",
                    ),
                )
        }
    }

    /**
     * UI wireframe branch (ADR-0019 wave 1d-3a): validation errors and bad selections become tool errors; the
     * first content item is the image, an optional second text item carries what is not shown and the warnings.
     */
    private fun renderUi(
        extracted: ExtractedDiagram.Ui,
        format: String,
        width: Int,
        selection: UiRenderSelection,
    ): List<McpContent> {
        if (format != "svg" && format != "png") {
            throw IllegalArgumentException("UI diagrams support svg and png, not $format")
        }
        val (svg, out) =
            try {
                UiRendering.requireRenderable(model = extracted.model)
                UiRendering.singleSvg(model = extracted.model, selection = selection)
            } catch (e: UiRenderException) {
                throw ScriptEvaluationException(message = e.message ?: "UI rendering failed")
            }
        val image =
            if (format == "png") {
                McpContent(
                    type = "image",
                    data =
                        Base64.getEncoder().encodeToString(
                            KumlPngRenderer.toPng(svg = svg, options = PngRenderOptions(widthPx = width)),
                        ),
                    mimeType = "image/png",
                )
            } else {
                McpContent(type = "text", text = svg)
            }
        val remarks = out.notes + out.warnings.map { "[${it.code}] ${UiRendering.sanitize(text = it.message)}" }
        return if (remarks.isEmpty()) listOf(image) else listOf(image, McpContent(type = "text", text = remarks.joinToString("\n")))
    }
}
