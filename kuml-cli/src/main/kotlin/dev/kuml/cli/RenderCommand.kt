package dev.kuml.cli

import com.github.ajalt.clikt.completion.CompletionCandidates
import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.choice
import com.github.ajalt.clikt.parameters.types.double
import com.github.ajalt.clikt.parameters.types.file
import com.github.ajalt.clikt.parameters.types.int
import com.github.ajalt.clikt.parameters.types.path
import dev.kuml.cli.plugin.InstalledPlugins
import dev.kuml.core.config.KumlConfig
import dev.kuml.io.anim.AnimEncoderException
import dev.kuml.io.svg.ui.UiRenderSelection
import dev.kuml.plugin.loader.renderer.PluginRenderer
import java.io.IOException

/**
 * The `render` subcommand.
 *
 * Evaluates a `*.kuml.kts` script, runs the layout engine, and writes the
 * rendered diagram to a file in one of the built-in formats. With `--format` naming the format of an installed
 * renderer plugin, the plugin renders the (UML) diagram instead; it gets neither layout nor theme.
 *
 * Usage:
 * ```
 * kuml render [OPTIONS] INPUT
 * ```
 */
internal class RenderCommand : CliktCommand(name = "render") {
    private val input by argument(help = "Path to *.kuml.kts script")
        .file(mustExist = true, canBeDir = false)

    private val output by option("-o", "--output", help = "Output file path")
        .path()

    // A free value, not a choice: the format of an installed renderer plugin is accepted too.
    private val format by option(
        "-f",
        "--format",
        metavar = FormatResolver.BUILT_IN_FORMATS.joinToString("|"),
        help =
            "Output format, or the format of an installed renderer plugin (UML diagrams only). " +
                "Only this option selects a plugin, never the suffix of -o",
        completionCandidates = CompletionCandidates.Fixed(FormatResolver.BUILT_IN_FORMATS),
    )

    private val width by option("-w", "--width", help = "Width in pixels (PNG only)")
        .int()
        .default(1024)

    private val themeName by option(
        "--theme",
        help = "Theme name (e.g. kuml, plain, or one of an installed plugin); default is 'kuml'. Overrides config file",
    )

    private val layoutEngine by
        option(
            "--layout",
            help =
                "Layout engine override: 'auto' (default), 'elk' (elk.layered), 'grid' (kuml.grid, experimental). " +
                    "Default is 'auto', which uses ELK for all diagram types. " +
                    "Use '--layout=grid' to opt in to the grid layout engine. UML and ERM diagrams also accept " +
                    "the engine id of an installed plugin.",
        ).default("auto")

    private val configFile by option("--config", help = "Path to kuml.config.kts")
        .file(mustExist = true, canBeDir = false)

    private val animated by option(
        "--animated",
        help =
            "Animate the diagram (--format svg, apng, webp or mp4). Works with STATE (state machine) " +
                "and ACTIVITY diagrams (UML and SysML 2), UML SEQUENCE diagrams and BPMN processes. " +
                "Supply --trace for trace-driven animation; without it STATE and ACTIVITY play a demo " +
                "sequence, SEQUENCE and BPMN stay static.",
    ).flag()

    private val traceFile by option(
        "--trace",
        help = "Path to a kuml.trace.v1 JSON file for trace-driven animation (requires --animated).",
    ).file(mustExist = true, canBeDir = false)

    private val speed by option(
        "--speed",
        help = "Playback speed multiplier for animation (default 1.0). Must be > 0. Requires --animated.",
    ).double()
        .default(1.0)

    private val latexStandalone by option(
        "--latex-standalone",
        help =
            "Emit a complete LaTeX document (\\documentclass{standalone} + preamble) " +
                "instead of a bare tikzpicture snippet. Only valid with --format=latex.",
    ).flag()

    private val latexFrame by option(
        "--latex-frame",
        help =
            "Draw the diagram frame with its name tab (\"class: Name\") around the TikZ picture, as the SVG output " +
                "does. Only valid with --format=latex; applies to UML class and object diagrams, other diagrams are " +
                "left unchanged.",
    ).flag()

    private val notation by option(
        "--notation",
        help =
            "ERM notation override (ERM diagrams only): martin (default), bachman, chen, idef1x. " +
                "Overrides the `notation = …` set in the diagram's DSL script. Ignored for non-ERM " +
                "diagrams. martin, bachman, chen, and idef1x are all implemented as of V3.4.5.",
    ).choice("martin", "bachman", "chen", "idef1x")

    private val watermark by option(
        "--watermark",
        help =
            "Render a small, theme-consistent 'Powered by kUML' label in the bottom-right corner " +
                "(SVG and PNG output). Off by default. Independent of the always-on " +
                "'Generated by kUML' XML comment embedded in every SVG.",
    ).flag()

    private val screen by option(
        "--screen",
        help = "UI diagrams only: render this screen (its device comes from the model); one image, written to -o",
    )

    private val variant by option("--variant", help = "UI diagrams only: render this variant of --screen")

    private val textScale by option(
        "--text-scale",
        help = "UI diagrams only: text scale in percent, 50..400 (default 100)",
    ).int()

    override fun help(context: Context): String =
        "Render a kUML script (UML, C4, SysML 2, BPMN, Service Blueprint, ERM or UI wireframe) to SVG, PNG, " +
            "LaTeX/TikZ source or an animation. " +
            "UML diagrams can also be rendered by an installed renderer plugin (-f <format>)."

    /** The options set by the user that only a built-in renderer honours. */
    private fun drawingOptions(): List<String> =
        buildList {
            if (layoutEngine != "auto") add("--layout")
            if (notation != null) add("--notation")
            if (watermark) add("--watermark")
            if (animated) add("--animated")
            if (traceFile != null) add("--trace")
            if (speed != 1.0) add("--speed")
            if (latexStandalone) add("--latex-standalone")
            if (latexFrame) add("--latex-frame")
        }

    /** A renderer plugin gets the model only: an option without effect is refused, not ignored. */
    private fun rejectOptionsFor(renderer: PluginRenderer) {
        val rejected =
            drawingOptions() +
                buildList {
                    if (themeName != null) add("--theme")
                    if (screen != null) add("--screen")
                    if (variant != null) add("--variant")
                    if (textScale != null) add("--text-scale")
                }
        if (rejected.isEmpty()) return
        val verb = if (rejected.size == 1) "does" else "do"
        throw UsageError("${rejected.joinToString(", ")} $verb not apply to the plugin format '${renderer.format}'")
    }

    override fun run() {
        try {
            val resolvedFormat = FormatResolver.resolve(format = format, output = output, input = input)
            val plugins = InstalledPlugins()
            // Look the plugin up first: for a mistyped format, "--theme does not apply" would mislead.
            val pluginRenderer =
                if (resolvedFormat in FormatResolver.BUILT_IN_FORMATS) {
                    null
                } else {
                    plugins.renderer(format = resolvedFormat, builtInFormats = FormatResolver.BUILT_IN_FORMATS)
                }
            if (pluginRenderer != null) rejectOptionsFor(pluginRenderer)
            // --animated is required for apng/webp/mp4, and only valid for svg/apng/webp/mp4
            val animFormats = setOf("svg", "apng", "webp", "mp4")
            if (animated && resolvedFormat !in animFormats) {
                throw UsageError("--animated is only valid with --format=svg|apng|webp|mp4 (current format: $resolvedFormat)")
            }
            if (resolvedFormat in setOf("apng", "webp", "mp4") && !animated) {
                throw UsageError("--format=$resolvedFormat requires --animated")
            }
            // Warn when webp and no encoder binary available
            if (resolvedFormat == "webp") {
                val binAvailable =
                    try {
                        dev.kuml.io.anim.EncoderBinaryLocator
                            .isWebpAvailable()
                    } catch (_: Exception) {
                        false
                    }
                if (!binAvailable) {
                    System.err.println(
                        "[kuml] WARNING: --format=webp selected but no WebP encoder found on PATH. " +
                            "Install libwebp (provides img2webp) via 'brew install webp' on macOS, " +
                            "'apt-get install webp' on Debian/Ubuntu, or ensure ffmpeg is on PATH. " +
                            "The export will fail unless an encoder is installed.",
                    )
                }
            }
            // Warn when mp4 and ffmpeg is not available (the only supported MP4 backend)
            if (resolvedFormat == "mp4") {
                val ffmpegAvailable =
                    try {
                        dev.kuml.io.anim.EncoderBinaryLocator
                            .isFfmpegAvailable()
                    } catch (_: Exception) {
                        false
                    }
                if (!ffmpegAvailable) {
                    System.err.println(
                        "[kuml] WARNING: --format=mp4 selected but ffmpeg was not found on PATH. " +
                            "Install ffmpeg via 'brew install ffmpeg' on macOS or 'apt-get install ffmpeg' " +
                            "on Debian/Ubuntu. The export will fail unless ffmpeg is installed.",
                    )
                }
            }
            // --speed must be positive
            if (speed <= 0.0) {
                throw UsageError("--speed must be greater than 0, got: $speed")
            }
            // --latex-standalone is only meaningful for latex output
            if (latexStandalone && resolvedFormat != "latex" && resolvedFormat != "tex") {
                throw UsageError("--latex-standalone is only valid with --format=latex (current format: $resolvedFormat)")
            }
            if (latexFrame && resolvedFormat != "latex" && resolvedFormat != "tex") {
                throw UsageError("--latex-frame is only valid with --format=latex (current format: $resolvedFormat)")
            }
            val resolvedOutput = output ?: FormatResolver.defaultOutput(input = input, format = resolvedFormat)
            val config: KumlConfig = ConfigLoader.load(configFile)
            val layoutOverride = layoutEngine.takeUnless { it == "auto" }
            val rejected = drawingOptions()
            val outcome =
                RenderPipeline.run(
                    input = input,
                    output = resolvedOutput,
                    format = resolvedFormat,
                    width = width,
                    themeName = themeName,
                    config = config,
                    layoutEngineOverride = layoutOverride,
                    latexStandalone = latexStandalone,
                    latexFrame = latexFrame,
                    animated = animated,
                    traceFile = traceFile,
                    speed = speed,
                    notation = notation,
                    watermark = watermark,
                    plugins = plugins,
                    pluginRenderer = pluginRenderer,
                    uiRequest =
                        UiRenderRequest(
                            selection =
                                UiRenderSelection(
                                    screenId = screen,
                                    variantName = variant,
                                    textScalePercent = textScale ?: 100,
                                ),
                            selectionGiven = screen != null || variant != null || textScale != null,
                            rejectedForUi = rejected,
                            themeExplicit = themeName,
                        ),
                )
            if (outcome.writtenFiles.isEmpty()) {
                echo("Wrote $resolvedOutput")
            } else {
                outcome.writtenFiles.forEach { echo("Wrote $it") }
            }
        } catch (e: ScriptEvaluationException) {
            System.err.println("Script error: ${e.message}")
            throw ProgramResult(ExitCodes.SCRIPT_ERROR)
        } catch (e: TraceInputException) {
            System.err.println("Trace error: ${e.message}")
            throw ProgramResult(ExitCodes.IO_ERROR)
        } catch (e: AnimEncoderException) {
            System.err.println("Animated export error: ${e.message}")
            throw ProgramResult(ExitCodes.IO_ERROR)
        } catch (e: IOException) {
            System.err.println("I/O error: ${e.message}")
            throw ProgramResult(ExitCodes.IO_ERROR)
        }
    }
}
