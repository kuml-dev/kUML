package dev.kuml.cli.plugin

import dev.kuml.core.model.KumlDiagram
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
import dev.kuml.plugin.api.core.KumlPlugin
import dev.kuml.plugin.api.core.PluginDescriptor
import dev.kuml.plugin.api.layout.KumlLayoutPlugin
import dev.kuml.plugin.api.theme.KumlThemePlugin
import dev.kuml.renderer.theme.core.KumlBorders
import dev.kuml.renderer.theme.core.KumlColor
import dev.kuml.renderer.theme.core.KumlColors
import dev.kuml.renderer.theme.core.KumlFont
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.renderer.theme.core.KumlTypography

// Plugins for the tests of `render` and `generate`; every constructor counts in canaryRuns().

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
