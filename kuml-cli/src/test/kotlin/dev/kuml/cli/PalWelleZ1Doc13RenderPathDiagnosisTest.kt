@file:Suppress("RequireNamedArguments")

package dev.kuml.cli

import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.SvgRenderOptions
import dev.kuml.layout.LayoutEngineRegistry
import dev.kuml.layout.bridge.LayoutSpecRunner
import dev.kuml.layout.bridge.SpecDiagramKind
import dev.kuml.layout.bridge.Sysml2LayoutBridge
import dev.kuml.layout.bridge.layoutHintsFor
import dev.kuml.renderer.theme.core.ThemeRegistry
import dev.kuml.sysml2.ReqDiagram
import io.kotest.core.annotation.EnabledCondition
import io.kotest.core.annotation.EnabledIf
import io.kotest.core.spec.Spec
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import java.io.File
import java.nio.file.Files
import kotlin.reflect.KClass

private val doc13 =
    File(
        "/Users/irakli/Documents/kUML/Workspaces/personalschleuse-pal-bereich-mixing-asp-81/models/" +
            "13-anforderungen-stoerung-schnittstellen-req.md",
    )

class Doc13Present : EnabledCondition {
    override fun evaluate(kclass: KClass<out Spec>): Boolean = System.getenv("CI") == null && doc13.isFile
}

/**
 * PAL wave Z1, diagnosis only: which render parameter (theme, padding) changes the satisfy route to the interface
 * requirement and the position of note a12-13 in doc 13. Reads the document, never writes it. Ids and numbers only.
 */
@EnabledIf(Doc13Present::class)
class PalWelleZ1Doc13RenderPathDiagnosisTest :
    FunSpec({
        timeout = 600_000L

        test("theme x padding on doc 13") {
            // the CLI initialises the layout engines and themes
            val script = Regex("```kuml\\s*\\n(.*?)\\n```", RegexOption.DOT_MATCHES_ALL).find(doc13.readText())!!.groupValues[1]
            val dir = Files.createTempDirectory("kuml-z1-diag").toFile()
            var extracted: ExtractedDiagram? = null
            try {
                val input = File(dir, "d.kuml.kts").apply { writeText(script) }
                RenderPipeline.run(
                    input = input,
                    output = File(dir, "o.svg").toPath(),
                    format = "svg",
                    width = 1200,
                    themeName = null,
                    extractedSink = { extracted = it },
                )
            } finally {
                dir.deleteRecursively()
            }
            val sysml = extracted as ExtractedDiagram.Sysml2
            val diagram = sysml.diagram as ReqDiagram
            val engine = LayoutEngineRegistry.get("elk.layered").shouldNotBeNull()
            val layout =
                LayoutSpecRunner
                    .layout(
                        engine = engine,
                        graph = Sysml2LayoutBridge.toLayoutGraph(model = sysml.model, diagram = diagram),
                        hints = Sysml2LayoutBridge.layoutHintsFor(model = sysml.model, diagram = diagram),
                        spec = diagram.layout,
                        kind = SpecDiagramKind.SYSML2_REQ,
                    ).result

            fun group(
                svg: String,
                id: String,
            ): String = svg.substringAfter("<g id=\"$id\"", "").substringBefore("</g>")
            for (themeName in listOf("kuml", "elegant")) {
                for (padding in listOf(64f, 16f)) {
                    val svg =
                        KumlSvgRenderer.toSvg(
                            model = sysml.model,
                            diagram = diagram,
                            layoutResult = layout,
                            theme = ThemeRegistry.get(themeName).shouldNotBeNull(),
                            options = SvgRenderOptions(paddingPx = padding),
                        )
                    val route = group(svg, "satisfy:Partikelsensor::Sensorschnittstellen").substringAfter("d=\"").substringBefore("\"")
                    val nodes =
                        listOf("Partikelsensor", "Sensorschnittstellen", "a12-13").joinToString(" ") { id ->
                            val g = group(svg, id)
                            val pos = g.substringAfter("translate(").substringBefore(")")
                            // first rect of a node box, outline path of a note
                            val size =
                                if (id.startsWith("a12")) {
                                    g.substringAfter("<path d=\"").substringBefore("\"")
                                } else {
                                    Regex("width=\"([0-9.]+)\" height=\"([0-9.]+)\"")
                                        .find(g)
                                        ?.groupValues
                                        ?.drop(1)
                                        ?.joinToString("x")
                                }
                            "$id@($pos)[$size]"
                        }
                    val head =
                        svg
                            .substringAfter("<svg")
                            .substringBefore(">")
                            .substringAfter("viewBox=\"")
                            .substringBefore("\"")
                    println("[welle-z1-diag] theme=$themeName padding=$padding viewBox=$head $nodes")
                    println("[welle-z1-diag]   route=$route")
                }
            }
        }
    })
