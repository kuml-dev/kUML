package dev.kuml.mcp.tools

import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.ScriptEvaluationException
import dev.kuml.io.svg.ui.UiRenderSelection
import dev.kuml.mcp.McpContent
import dev.kuml.mcp.McpRenderPipeline
import dev.kuml.mcp.McpScriptEvaluator
import dev.kuml.mcp.McpToolDescriptor
import dev.kuml.render.RenderOutput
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
                "Render a kUML DSL script to SVG, PNG or LaTeX/TikZ. Supports every diagram family: UML " +
                    "(`classDiagram { }` / `diagram { }`), C4 (`c4Model { }`), SysML 2 (`sysml2Model { }`: BDD, IBD, " +
                    "use case, requirement, state machine, activity, sequence, parametric, package), BPMN " +
                    "(`bpmnModel { }`: process, collaboration, conversation, choreography), Service Blueprint / " +
                    "User Journey (`blueprintDiagram { }` / `journeyDiagram { }`), ERM (`ermModel { }`) and UI " +
                    "wireframes (`ui(...) { }`). SVG and LaTeX come back inline as text, PNG as a base64-encoded " +
                    "image; a second text item lists hints that are not part of the picture. Renders with the kUML " +
                    "house theme by default; pass `theme` for another registered theme (e.g. 'plain'). The theme " +
                    "does not apply to Blueprint and UI wireframes. LaTeX is not available for UI wireframes, " +
                    "some SysML 2 diagram kinds, some BPMN kinds and the Chen/IDEF1X ERM notations. UI wireframes " +
                    "render one image, the first screen unless `screen` (and `variant`) is given. Errors are JSON " +
                    "`{error:{code,message,validFormats|validThemes|validNotations}}`.",
            inputSchema =
                buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("script") {
                            put("type", "string")
                            put(
                                "description",
                                "kUML DSL script content (*.kuml.kts). Must end in a diagram expression of any family, " +
                                    "e.g. diagram { }, c4Model { }, sysml2Model { }, bpmnModel { }, ermModel { }, ui(...) { }.",
                            )
                        }
                        putJsonObject("format") {
                            put("type", "string")
                            putJsonArray("enum") {
                                add(JsonPrimitive("svg"))
                                add(JsonPrimitive("png"))
                                add(JsonPrimitive("latex"))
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
                        putJsonObject("notation") {
                            put("type", "string")
                            putJsonArray("enum") {
                                add(JsonPrimitive("martin"))
                                add(JsonPrimitive("bachman"))
                                add(JsonPrimitive("chen"))
                                add(JsonPrimitive("idef1x"))
                            }
                            put("description", "ERM diagrams only: overrides the notation declared in the script.")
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
        val notation = arguments["notation"]?.jsonPrimitive?.content
        val screen = arguments["screen"]?.jsonPrimitive?.content
        val variant = arguments["variant"]?.jsonPrimitive?.content
        val textScale = arguments["textScale"]?.jsonPrimitive?.int

        // Evaluation runs through the sandboxed evaluator (guard is enforced inside it as layer 1).
        val extracted = McpScriptEvaluator.extract(script = script, fileName = "render.kuml.kts")
        if (extracted !is ExtractedDiagram.Ui && (screen != null || variant != null || textScale != null)) {
            throw ScriptEvaluationException(message = "The arguments screen, variant and textScale apply to UI wireframe scripts only.")
        }
        if (extracted !is ExtractedDiagram.Erm && notation != null) {
            throw ScriptEvaluationException(message = "The argument notation applies to ERM diagrams only.")
        }
        val output =
            McpRenderPipeline.render(
                extracted = extracted,
                format = format,
                widthPx = width,
                themeName = theme,
                notation = notation,
                ui = UiRenderSelection(screenId = screen, variantName = variant, textScalePercent = textScale ?: 100),
            )
        val main =
            when (output) {
                is RenderOutput.Svg -> McpContent(type = "text", text = output.svg)
                is RenderOutput.Latex -> McpContent(type = "text", text = output.tex)
                is RenderOutput.Png ->
                    McpContent(type = "image", data = Base64.getEncoder().encodeToString(output.bytes), mimeType = "image/png")
            }
        return if (output.notes.isEmpty()) {
            listOf(main)
        } else {
            listOf(main, McpContent(type = "text", text = output.notes.joinToString("\n")))
        }
    }
}
