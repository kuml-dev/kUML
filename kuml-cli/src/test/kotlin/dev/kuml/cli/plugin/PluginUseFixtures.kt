@file:OptIn(ExperimentalKumlPluginApi::class)

package dev.kuml.cli.plugin

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.layout.DiagramKind
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.EdgeRouteStyle
import dev.kuml.layout.GroupLayout
import dev.kuml.layout.KumlLayoutEngine
import dev.kuml.layout.LayoutCapabilities
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutGraph
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.plugin.api.codegen.GeneratedFile
import dev.kuml.plugin.api.codegen.KumlCodegenPlugin
import dev.kuml.plugin.api.codegen.KumlPluginGenerator
import dev.kuml.plugin.api.core.ExperimentalKumlPluginApi
import dev.kuml.plugin.api.core.KumlPlugin
import dev.kuml.plugin.api.core.PluginDescriptor
import dev.kuml.plugin.api.layout.KumlLayoutPlugin
import dev.kuml.plugin.api.renderer.KumlRendererPlugin
import dev.kuml.plugin.api.renderer.RendererCapabilities
import dev.kuml.plugin.api.reverse.KumlPluginReverseEngine
import dev.kuml.plugin.api.reverse.KumlReversePlugin
import dev.kuml.plugin.api.reverse.ReverseInput
import dev.kuml.plugin.api.reverse.ReverseOutput
import dev.kuml.plugin.api.theme.KumlThemePlugin
import dev.kuml.renderer.theme.core.KumlBorders
import dev.kuml.renderer.theme.core.KumlColor
import dev.kuml.renderer.theme.core.KumlColors
import dev.kuml.renderer.theme.core.KumlFont
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.renderer.theme.core.KumlTypography
import dev.kuml.uml.UmlClass

// Plugins for the tests of `render` (themes, layout engines, renderers), `generate` and `reverse`; every constructor counts in canaryRuns().

private fun countRun() {
    System.setProperty("kuml.test.canaryPluginRuns", (canaryRuns() + 1).toString())
}

open class UsePlugin : KumlPlugin {
    init {
        countRun()
    }

    override val descriptor: PluginDescriptor get() = error("not used")
}

private fun themeNamed(name: String): KumlTheme {
    val color = KumlColor(rgb = 0xABCDEF)
    val font = KumlFont(family = "Inter", sizePt = 10f)
    return KumlTheme(
        name = name,
        colors =
            KumlColors(
                background = KumlColor(rgb = 0xFFFFFF),
                foreground = color,
                border = color,
                muted = color,
                accent = color,
                edge = color,
                edgeMuted = color,
            ),
        typography = KumlTypography(title = font, subtitle = font, body = font, small = font, stereotype = font),
        borders = KumlBorders(thinPx = 1f, regularPx = 2f, thickPx = 3f, cornerRadiusPx = 4f),
    )
}

class UseThemePlugin :
    UsePlugin(),
    KumlThemePlugin {
    override fun themes(): List<KumlTheme> = listOf(themeNamed("use-theme"))
}

class UseBuiltInNameThemePlugin :
    UsePlugin(),
    KumlThemePlugin {
    override fun themes(): List<KumlTheme> = listOf(themeNamed("kuml"))
}

/** Places the nodes in a row, starting at x = 1234. */
class UseRowEngine(
    override val id: LayoutEngineId,
    private val routeEdges: Boolean = true,
) : KumlLayoutEngine {
    override val capabilities =
        LayoutCapabilities(
            deterministic = true,
            supportedDiagramKinds = setOf(DiagramKind.UmlClass),
            supportedEdgeStyles = setOf(EdgeRouteStyle.entries.first()),
            respectsGridHints = false,
            respectsRelativeConstraints = false,
            maxRecommendedNodes = 100,
        )

    override fun layout(
        graph: LayoutGraph,
        hints: LayoutHints,
    ): LayoutResult {
        val nodes =
            graph.nodes
                .mapIndexed { i, node ->
                    node.id to NodeLayout(bounds = Rect(origin = Point(x = 1234f + i * 400f, y = 20f), size = node.intrinsicSize))
                }.toMap()
        val canvas = Size(width = 3000f, height = 500f)
        val groups = graph.groups.associate { it.id to GroupLayout(bounds = Rect(origin = Point(x = 0f, y = 0f), size = canvas)) }
        val origins =
            groups.entries.associate { it.key.value to it.value.bounds.origin } +
                nodes.entries.associate { it.key.value to it.value.bounds.origin }
        val edges =
            graph.edges.associate {
                it.id to
                    EdgeRoute.Direct(
                        source = origins.getValue(it.source.nodeId.value),
                        target = origins.getValue(it.target.nodeId.value),
                    )
            }
        return LayoutResult(
            engineId = id,
            seed = null,
            canvas = canvas,
            nodes = nodes,
            edges = if (routeEdges) edges else emptyMap(),
            groups = groups,
        )
    }
}

class UseLayoutPlugin :
    UsePlugin(),
    KumlLayoutPlugin {
    override fun engines(): List<KumlLayoutEngine> = listOf(UseRowEngine(id = LayoutEngineId("use.row")))
}

/** Leaves every edge without a route. */
class UseNoEdgesLayoutPlugin :
    UsePlugin(),
    KumlLayoutPlugin {
    override fun engines(): List<KumlLayoutEngine> = listOf(UseRowEngine(id = LayoutEngineId("use.noedges"), routeEdges = false))
}

class UseBuiltInNameLayoutPlugin :
    UsePlugin(),
    KumlLayoutPlugin {
    override fun engines(): List<KumlLayoutEngine> = listOf(UseRowEngine(id = LayoutEngineId("elk.layered")))
}

private class UseGenerator(
    override val id: String,
    private val path: String = "use/out.txt",
) : KumlPluginGenerator {
    override val displayName = "Use"

    override fun generate(
        diagram: KumlDiagram,
        options: Map<String, String>,
    ): List<GeneratedFile> = listOf(GeneratedFile(path = path, content = "from plugin"))
}

class UseCodegenPlugin :
    UsePlugin(),
    KumlCodegenPlugin {
    override fun generators(): List<KumlPluginGenerator> = listOf(UseGenerator(id = "use-gen"))
}

class UseBuiltInNameCodegenPlugin :
    UsePlugin(),
    KumlCodegenPlugin {
    override fun generators(): List<KumlPluginGenerator> = listOf(UseGenerator(id = "kotlin"))
}

/** A name that would become code if a script were not escaped. */
const val USE_EVIL_NAME = "x\")\n    println(\"pwned\")\n//\u001b[2J\${1}"

private class UseReverseEngine(
    override val id: String,
    private val body: (ReverseInput) -> KumlElement,
) : KumlPluginReverseEngine {
    override val description = "Use"
    override val includeGlobs = listOf("*.foo")

    override fun analyze(input: ReverseInput): ReverseOutput =
        ReverseOutput(
            model =
                KumlModel(
                    root = body(input),
                    language = ModelingLanguage.UML,
                    level = ModelLevel.PIM,
                    name = input.modelName,
                ),
        )
}

private fun classesOfFiles(input: ReverseInput): KumlDiagram =
    KumlDiagram(
        name = input.modelName,
        elements =
            input.files.map {
                val name = it.path.substringAfterLast('/').substringBeforeLast('.')
                UmlClass(id = name, name = name)
            },
    )

/** A list that fails as soon as it is read. */
private class UseBrokenList : AbstractList<KumlElement>() {
    override val size: Int get() = 1

    override fun get(index: Int): KumlElement = error("secret-text")
}

class UseReversePlugin :
    UsePlugin(),
    KumlReversePlugin {
    override fun engines(): List<KumlPluginReverseEngine> =
        listOf(
            UseReverseEngine(id = "use-rev") { classesOfFiles(it) },
            UseReverseEngine(id = "use-throw") { error("secret-text") },
            UseReverseEngine(id = "use-hang") {
                Thread.sleep(60_000)
                classesOfFiles(it)
            },
            UseReverseEngine(id = "use-nodiagram") { UmlClass(id = "c", name = "c") },
            UseReverseEngine(id = "use-sequence") { KumlDiagram(name = "s", type = DiagramType.SEQUENCE) },
            UseReverseEngine(id = "use-broken-list") { KumlDiagram(name = "b", elements = UseBrokenList()) },
            UseReverseEngine(id = "use-evil") {
                KumlDiagram(name = USE_EVIL_NAME, elements = listOf(UmlClass(id = USE_EVIL_NAME, name = USE_EVIL_NAME)))
            },
        )
}

class UseBuiltInNameReversePlugin :
    UsePlugin(),
    KumlReversePlugin {
    override fun engines(): List<KumlPluginReverseEngine> = listOf(UseReverseEngine(id = "kotlin") { classesOfFiles(it) })
}

/** Writes "plugin <model name>" for `use-txt` and `kts`, fails for `use-throw`, returns nothing for `use-empty`. */
class UseRendererPlugin :
    UsePlugin(),
    KumlRendererPlugin {
    override val renderCapabilities =
        RendererCapabilities(
            supportedFormats = setOf("use-txt", "use-throw", "use-empty", "kts"),
            supportedDiagramTypes = setOf("uml-class"),
        )

    override fun render(
        model: KumlModel,
        format: String,
        options: Map<String, String>,
    ): ByteArray =
        when (format) {
            "use-throw" -> throw IllegalArgumentException("\u001b[2Jsecret-text")
            "use-empty" -> ByteArray(0)
            else -> "plugin ${model.name}".toByteArray()
        }
}

class UseBuiltInFormatsRendererPlugin :
    UsePlugin(),
    KumlRendererPlugin {
    override val renderCapabilities =
        RendererCapabilities(
            supportedFormats = setOf("svg", "png", "latex", "tex", "apng", "webp", "mp4"),
            supportedDiagramTypes = setOf("*"),
        )

    override fun render(
        model: KumlModel,
        format: String,
        options: Map<String, String>,
    ): ByteArray = "plugin".toByteArray()
}
